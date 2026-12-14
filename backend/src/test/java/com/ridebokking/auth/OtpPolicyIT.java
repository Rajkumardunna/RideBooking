package com.ridebokking.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.testdata.TestAccounts;
import com.ridebokking.user.UserRepository;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Configurable OTP (TEST / SMS / LOG / DISABLED), its limits, the DEV lookup and the durable password lock. */
class OtpPolicyIT extends IntegrationTestBase {

    @Autowired OtpCodeRepository otps;
    @Autowired SettingsService settings;
    @Autowired UserRepository users;

    private String send(String phone, String purpose) throws Exception {
        return read(postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", purpose))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sent").value(false))       // TEST mode delivers nothing, so never "sent"
                .andExpect(jsonPath("$.delivery").value("TEST")), "$.testOtp");
    }

    /** Moves the newest code back in time so a resend is allowed without waiting. */
    private void ageNewest(String phone, String purpose, long seconds) {
        otps.findFirstByPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(phone, purpose).ifPresent(o -> {
            o.setCreatedAt(o.getCreatedAt().minusSeconds(seconds));
            otps.save(o);
        });
    }

    private void setMode(String mode) throws Exception {
        putJson("/api/admin/settings/otp.mode", login(TestAccounts.SUPER_ADMIN), Map.of("value", mode, "reason", "test"))
                .andExpect(status().isOk());
    }

    @Test
    void resendInvalidatesTheOlderCode() throws Exception {
        String phone = "9811200001";
        String first = send(phone, "REGISTER");
        ageNewest(phone, "REGISTER", 120);
        String second = send(phone, "REGISTER");
        if (!first.equals(second)) {
            postJson("/api/auth/register", null, Map.of("phone", phone, "otp", first, "fullName", "Old Code", "password", "Secret123"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OTP_INVALID"));
        }
        postJson("/api/auth/register", null, Map.of("phone", phone, "otp", second, "fullName", "New Code", "password", "Secret123"))
                .andExpect(status().isOk());
    }

    @Test
    void expiredCodeIsRefused() throws Exception {
        String phone = "9811200002";
        String code = send(phone, "REGISTER");
        var o = otps.findFirstByPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(phone, "REGISTER").orElseThrow();
        o.setExpiresAt(Instant.now().minusSeconds(1));
        otps.save(o);
        postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "Late", "password", "Secret123"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OTP_INVALID"));
    }

    @Test
    void tooManyWrongEntriesKillTheCode() throws Exception {
        String phone = "9811200003";
        String code = send(phone, "REGISTER");
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            postJson("/api/auth/register", null, Map.of("phone", phone, "otp", wrong, "fullName", "Guess", "password", "Secret123"))
                    .andExpect(status().isBadRequest());
        }
        postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "Guess", "password", "Secret123"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OTP_INVALID"));
    }

    @Test
    void codesAreStoredOnlyAsHashes() throws Exception {
        String phone = "9811200004";
        String code = send(phone, "REGISTER");
        var o = otps.findFirstByPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(phone, "REGISTER").orElseThrow();
        assertThat(o.getCodeHash()).doesNotContain(code).startsWith("$2");
    }

    @Test
    void devLookupNeedsTheKeyOrAnAdmin() throws Exception {
        String phone = "9811200005";
        String code = send(phone, "REGISTER");
        String url = "/api/dev/otp?phone=" + phone + "&purpose=REGISTER";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url)).andExpect(status().isNotFound());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).header("X-RB-Dev-Key", "wrong-key-wrong-key")).andExpect(status().isNotFound());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).header("Authorization", "Bearer " + login(TestAccounts.CUSTOMER_MALE))).andExpect(status().isNotFound());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).header("X-RB-Dev-Key", "testing-dev-key")).andExpect(status().isOk())
                .andExpect(jsonPath("$.otp").value(code));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).header("Authorization", "Bearer " + login(TestAccounts.SUPPORT_ADMIN))).andExpect(status().isOk())
                .andExpect(jsonPath("$.otp").value(code));
    }

    @Test
    void disabledAndUndeliverableModesSayNoClearly() throws Exception {
        try {
            setMode("DISABLED");
            postJson("/api/auth/otp/send", null, Map.of("phone", "9811200006", "purpose", "REGISTER"))
                    .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("OTP_DISABLED"));
            // SMS mode with only the log-only test sender: refuse instead of pretending it was sent.
            setMode("SMS");
            postJson("/api/auth/otp/send", null, Map.of("phone", "9811200006", "purpose", "REGISTER"))
                    .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("OTP_DELIVERY_UNAVAILABLE"));
            // Password sign-in is unaffected.
            postJson("/api/auth/login", null, Map.of("phone", TestAccounts.CUSTOMER_3, "password", TestAccounts.PASSWORD))
                    .andExpect(status().isOk());
        } finally {
            setMode("ENV");
        }
        get("/api/admin/auth/otp-policy", login(TestAccounts.SUPER_ADMIN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("TEST")).andExpect(jsonPath("$.environment").value("TESTING"));
        get("/api/admin/auth/otp-policy", login(TestAccounts.CITY_ADMIN_HYD)).andExpect(status().isForbidden());
    }

    @Test
    void unknownModeIsRejected() throws Exception {
        putJson("/api/admin/settings/otp.mode", login(TestAccounts.SUPER_ADMIN), Map.of("value", "EMAIL", "reason", "test"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OTP_MODE_NOT_ALLOWED"));
    }

    @Test
    void passwordLockIsKeptInTheDatabase() throws Exception {
        String phone = TestAccounts.DRIVER_PENDING;
        for (int i = 0; i < 5; i++) {
            postJson("/api/auth/login", null, Map.of("phone", phone, "password", "Wrong@" + i + "x")).andExpect(status().isUnauthorized());
        }
        assertThat(users.findByPhone(phone).orElseThrow().getLoginLockedUntil()).isAfter(Instant.now());
        postJson("/api/auth/login", null, Map.of("phone", phone, "password", TestAccounts.PASSWORD))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("LOGIN_LOCKED"));
    }
}
