package com.ridebokking.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.ads.AdUploads;
import com.ridebokking.testdata.TestAccounts;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** Security fixes of 22-Dec-2026 (V36): admin codes, admin 2-step sign-in, sign-out on password change, upload limits, city rule. */
class SecurityHardeningIT extends IntegrationTestBase {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};

    @Autowired AdUploads uploads;
    @Autowired JdbcTemplate jdbc;

    private ResultActions set(String token, String key, String value) throws Exception {
        return putJson("/api/admin/settings/" + key, token, Map.of("value", value, "reason", "IT"));
    }

    private String upload(String token) throws Exception {
        return read(tryUpload(token).andExpect(status().isOk()), "$.url");
    }

    private ResultActions tryUpload(String token) throws Exception {
        return mvc.perform(multipart("/api/ads/images").file(new MockMultipartFile("file", "a.png", "image/png", PNG))
                .header("Authorization", "Bearer " + token));
    }

    @Test
    void adminCodesAreNeverShownOnScreenUnlessSuperAdminAllowsIt() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        for (String purpose : List.of("LOGIN", "RESET_PASSWORD")) {
            postJson("/api/auth/otp/send", null, Map.of("phone", TestAccounts.SUPER_ADMIN, "purpose", purpose))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.testOtp").doesNotExist());
            assertThat(devCode(TestAccounts.SUPER_ADMIN, purpose)).matches("[0-9]{6}");
        }
        // Testers' customer accounts keep the code on screen.
        postJson("/api/auth/otp/send", null, Map.of("phone", TestAccounts.DRIVER_CAB, "purpose", "LOGIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.testOtp").exists());
        try {
            set(sa, "otp.show_admin_code_on_screen", "true").andExpect(status().isOk());
            postJson("/api/auth/otp/send", null, Map.of("phone", TestAccounts.CITY_ADMIN_HYD, "purpose", "LOGIN"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.testOtp").exists());
        } finally {
            set(sa, "otp.show_admin_code_on_screen", "false").andExpect(status().isOk());
        }
    }

    @Test
    void adminTwoStepNeedsPasswordAndCode() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN), phone = TestAccounts.SUPPORT_ADMIN;
        Map<String, Object> pw = Map.of("phone", phone, "password", TestAccounts.PASSWORD);
        try {
            set(sa, "auth.admin_two_step_enabled", "true").andExpect(status().isOk());
            set(sa, "otp.mode", "DISABLED").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TURN_TWO_STEP_OFF_FIRST"));
            // A wrong password never sends a code.
            postJson("/api/auth/login", null, Map.of("phone", phone, "password", "Wrong@1234")).andExpect(status().isUnauthorized());
            postJson("/api/auth/login", null, pw).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("OTP_REQUIRED")).andExpect(jsonPath("$.accessToken").doesNotExist());
            // Asking again at once keeps the same code usable.
            postJson("/api/auth/login", null, pw).andExpect(jsonPath("$.code").value("OTP_REQUIRED"));
            String code = devCode(phone, "ADMIN_LOGIN"), wrong = code.equals("000000") ? "111111" : "000000";
            postJson("/api/auth/login", null, Map.of("phone", phone, "password", TestAccounts.PASSWORD, "otp", wrong))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OTP_INVALID"));
            assertThat(jdbc.queryForObject("select attempts from otp_codes where phone = ? and purpose = 'ADMIN_LOGIN' order by id desc limit 1",
                    Integer.class, phone)).isEqualTo(1);
            // The code alone, without the right password, is not enough.
            postJson("/api/auth/login", null, Map.of("phone", phone, "password", "Wrong@1234", "otp", code)).andExpect(status().isUnauthorized());
            postJson("/api/auth/login/otp", null, Map.of("phone", phone, "otp", "123456")).andExpect(status().isForbidden());
            postJson("/api/auth/login", null, Map.of("phone", phone, "password", TestAccounts.PASSWORD, "otp", code)).andExpect(status().isOk());
            // Nobody can ask for this kind of code without the password.
            postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "ADMIN_LOGIN")).andExpect(status().isBadRequest());
            // Customers are not affected.
            login(TestAccounts.CUSTOMER_MALE);
        } finally {
            set(sa, "auth.admin_two_step_enabled", "false").andExpect(status().isOk());
        }
        login(phone);
        // Codes cannot reach admins in LOG mode: the switch refuses, so nobody is locked out.
        try {
            set(sa, "otp.mode", "LOG").andExpect(status().isOk());
            set(sa, "auth.admin_two_step_enabled", "true").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("ADMIN_CODES_NOT_DELIVERABLE"));
        } finally {
            set(sa, "otp.mode", "ENV").andExpect(status().isOk());
        }
    }

    @Test
    void passwordChangeSignsOutOtherDevicesOnly() throws Exception {
        String phone = TestAccounts.DRIVER_PENDING, here = login(phone), other = login(phone);
        putJson("/api/me/password", here, Map.of("currentPassword", TestAccounts.PASSWORD, "newPassword", "Changed@2026")).andExpect(status().isOk());
        try {
            get("/api/me", here).andExpect(status().isOk());
            get("/api/me", other).andExpect(status().isUnauthorized());
        } finally {
            putJson("/api/me/password", here, Map.of("currentPassword", "Changed@2026", "newPassword", TestAccounts.PASSWORD)).andExpect(status().isOk());
        }
    }

    @Test
    void uploadsAreLimitedPerPersonAndUnusedFilesAreRemoved() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN), user = login(TestAccounts.DRIVER_AUTO);
        jdbc.update("delete from ad_uploads where user_id = (select id from users where phone = ?)", TestAccounts.DRIVER_AUTO);
        String unused, used;
        try {
            set(sa, "ads.upload_daily_limit", "0").andExpect(status().isBadRequest());
            set(sa, "ads.upload_daily_limit", "2").andExpect(status().isOk());
            unused = upload(user);
            used = upload(user);
            tryUpload(user).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("UPLOAD_LIMIT"));
            for (int i = 0; i < 3; i++) upload(sa); // Super Admin has no limit
        } finally {
            set(sa, "ads.upload_daily_limit", "20").andExpect(status().isOk());
        }
        String before = jdbc.queryForObject("select value from system_settings where setting_key = 'ads.example_image'", String.class);
        try {
            set(sa, "ads.example_image", used).andExpect(status().isOk());
            uploads.removeUnused(Instant.now().plus(Duration.ofDays(2))); // younger than 3 days: kept
            get(unused, null).andExpect(status().isOk());
            set(sa, "ads.unused_upload_days", "0").andExpect(status().isOk());
            assertThat(uploads.removeUnused(Instant.now().plus(Duration.ofDays(4)))).isZero(); // 0 = never
            set(sa, "ads.unused_upload_days", "3").andExpect(status().isOk());
            assertThat(uploads.removeUnused(Instant.now().plus(Duration.ofDays(4)))).isPositive();
            get(unused, null).andExpect(status().isNotFound());
            get(used, null).andExpect(status().isOk());
        } finally {
            set(sa, "ads.example_image", before).andExpect(status().isOk());
        }
    }

    @Test
    void cityAdminSeesOnlyMoneyAndResaleOfTheirCities() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN), city = login(TestAccounts.CITY_ADMIN_HYD);
        List<Integer> all = read(get("/api/admin/bus/analytics", sa).andExpect(status().isOk()), "$[*].operatorId");
        assertThat(all).isNotEmpty();
        List<Integer> allowed = read(get("/api/admin/bus/operators", city).andExpect(status().isOk()), "$[*].id");
        List<Integer> seen = read(get("/api/admin/bus/analytics", city).andExpect(status().isOk()), "$[*].operatorId");
        assertThat(allowed).containsAll(seen);

        long op = all.get(0);
        Long base = jdbc.queryForObject("select base_city_id from bus_operators where id = ?", Long.class, op);
        Long mine = jdbc.queryForObject("select s.city_id from admin_city_scopes s join users u on u.id = s.user_id where u.phone = ? limit 1",
                Long.class, TestAccounts.CITY_ADMIN_HYD);
        Long foreign = jdbc.queryForObject("select id from cities where id not in (select city_id from admin_city_scopes) limit 1", Long.class);
        postJson("/api/admin/bus/settlements", sa, Map.of("operatorId", op, "from", "2020-02-05", "to", "2020-02-05")).andExpect(status().isOk());
        try {
            jdbc.update("update bus_operators set base_city_id = ? where id = ?", foreign, op);
            get("/api/admin/bus/settlements?operatorId=" + op, city).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
            get("/api/admin/bus/settlements?operatorId=" + op, sa).andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThan(0)));
            jdbc.update("update bus_operators set base_city_id = ? where id = ?", mine, op);
            get("/api/admin/bus/settlements?operatorId=" + op, city).andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThan(0)));
            List<Integer> now = read(get("/api/admin/bus/analytics", city), "$[*].operatorId");
            assertThat(now).contains((int) op);
        } finally {
            jdbc.update("update bus_operators set base_city_id = ? where id = ?", base, op);
        }
        get("/api/admin/bus/resale", city).andExpect(status().isOk());
        get("/api/admin/bus/resale?status=ACTIVE", city).andExpect(status().isOk());
        get("/api/admin/bus/corporate/1/invoice", city).andExpect(status().isForbidden());
    }
}
