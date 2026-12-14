package com.ridebokking.auth;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Every OTP journey the way a DEV tester does it: the code is read from the protected DEV lookup
 * (dev access key), never from the send response. Covers customer registration, OTP login,
 * forgot/reset password and staff onboarding (a new Support Admin sets a first password).
 */
class OtpFlowsIT extends IntegrationTestBase {

    private static final String PW = "Journey2026x";

    private String sendAndRead(String phone, String purpose) throws Exception {
        postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", purpose)).andExpect(status().isOk())
                .andExpect(jsonPath("$.delivery").value("TEST"))
                .andExpect(jsonPath("$.sent").value(false)); // no SMS left the server, so it must not say "sent"
        var r = mvc.perform(MockMvcRequestBuilders.get("/api/dev/otp?phone=" + phone + "&purpose=" + purpose)
                .header("X-RB-Dev-Key", "testing-dev-key")).andExpect(status().isOk());
        return read(r, "$.otp");
    }

    @Test
    void customerRegistersLogsInWithOtpAndResetsThePassword() throws Exception {
        String phone = "9822" + String.format("%06d", System.nanoTime() % 1_000_000);
        String code = sendAndRead(phone, "REGISTER");
        postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "Otp Flow Customer", "password", PW))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.roles[0]").value("CUSTOMER"));

        // A used code cannot be used again.
        postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "Again", "password", PW))
                .andExpect(status().is4xxClientError());

        String loginCode = sendAndRead(phone, "LOGIN");
        postJson("/api/auth/login/otp", null, Map.of("phone", phone, "otp", loginCode)).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        String resetCode = sendAndRead(phone, "RESET_PASSWORD");
        postJson("/api/auth/password/reset", null, Map.of("phone", phone, "otp", "000000", "newPassword", "NewJourney99"))
                .andExpect(status().is4xxClientError());
        postJson("/api/auth/password/reset", null, Map.of("phone", phone, "otp", resetCode, "newPassword", "NewJourney99"))
                .andExpect(status().isOk());
        postJson("/api/auth/login", null, Map.of("phone", phone, "password", "NewJourney99")).andExpect(status().isOk());
        postJson("/api/auth/login", null, Map.of("phone", phone, "password", PW)).andExpect(status().isUnauthorized());
    }

    @Test
    void newStaffMemberSetsAFirstPasswordWithOtp() throws Exception {
        String phone = "9833" + String.format("%06d", System.nanoTime() % 1_000_000);
        postJson("/api/admin/users/staff", login(TestAccounts.SUPER_ADMIN),
                Map.of("phone", phone, "fullName", "New Support Staff", "email", "", "roles", List.of("SUPPORT_ADMIN"), "reason", "onboarding test"))
                .andExpect(status().isOk());
        // Before a password is set, the account cannot sign in with one.
        postJson("/api/auth/login", null, Map.of("phone", phone, "password", PW)).andExpect(status().isUnauthorized());
        String code = sendAndRead(phone, "RESET_PASSWORD");
        postJson("/api/auth/password/reset", null, Map.of("phone", phone, "otp", code, "newPassword", PW)).andExpect(status().isOk());
        var r = postJson("/api/auth/login", null, Map.of("phone", phone, "password", PW)).andExpect(status().isOk())
                .andExpect(jsonPath("$.user.roles", org.hamcrest.Matchers.hasItem("SUPPORT_ADMIN")));
        String token = read(r, "$.accessToken");
        get("/api/admin/support/tickets", token).andExpect(status().isOk());
        get("/api/admin/settings", token).andExpect(status().isForbidden());
    }

    @Test
    void otpCannotBeRequestedForTheWrongSituation() throws Exception {
        // Registering an existing number, or logging in / resetting for an unknown number, is refused.
        postJson("/api/auth/otp/send", null, Map.of("phone", TestAccounts.CUSTOMER_MALE, "purpose", "REGISTER")).andExpect(status().is4xxClientError());
        postJson("/api/auth/otp/send", null, Map.of("phone", "9844000001", "purpose", "LOGIN")).andExpect(status().is4xxClientError());
        postJson("/api/auth/otp/send", null, Map.of("phone", "9844000001", "purpose", "RESET_PASSWORD")).andExpect(status().is4xxClientError());
    }
}
