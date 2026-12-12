package com.ridebokking.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuthFlowIT extends IntegrationTestBase {

    @Test
    void registerWithOtpThenLoginRefreshAndLogout() throws Exception {
        String phone = "9876500001";
        var otp = postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "REGISTER")).andExpect(status().isOk());
        String code = read(otp, "$.testOtp");
        assertThat(code).hasSize(6);

        // wrong OTP is rejected
        postJson("/api/auth/register", null, Map.of("phone", phone, "otp", "000000".equals(code) ? "111111" : "000000",
                "fullName", "New Tester", "password", "Secret@123")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_INVALID"));

        var reg = postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "New Tester",
                "password", "Secret@123", "gender", "FEMALE",
                "device", Map.of("deviceId", "d1", "deviceName", "Pixel test", "platform", "ANDROID")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.roles[0]").value("CUSTOMER"));
        String access = read(reg, "$.accessToken");
        String refresh = read(reg, "$.refreshToken");

        // OTP can not be used twice
        postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "Second Try", "password", "Secret@123"))
                .andExpect(status().isConflict());

        get("/api/me", access).andExpect(status().isOk()).andExpect(jsonPath("$.phone").value(phone));
        get("/api/me/sessions", access).andExpect(status().isOk()).andExpect(jsonPath("$[0].deviceName").value("Pixel test"));

        var ref = postJson("/api/auth/refresh", null, Map.of("refreshToken", refresh)).andExpect(status().isOk());
        String access2 = read(ref, "$.accessToken");
        // old refresh token is rotated and no longer works
        postJson("/api/auth/refresh", null, Map.of("refreshToken", refresh)).andExpect(status().isUnauthorized());

        postJson("/api/auth/logout", access2, null).andExpect(status().isOk());
        get("/api/me", access2).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordAndUnknownUserAreRejected() throws Exception {
        postJson("/api/auth/login", null, Map.of("phone", TestAccounts.CUSTOMER_MALE, "password", "wrong-pass"))
                .andExpect(status().isUnauthorized());
        postJson("/api/auth/login", null, Map.of("phone", "9123456789", "password", "whatever1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void passwordResetWithOtpLogsOutOtherDevices() throws Exception {
        String phone = "9876500002";
        String code = read(postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "REGISTER")), "$.testOtp");
        String access = read(postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "Reset Tester",
                "password", "Secret@123")), "$.accessToken");

        String resetCode = read(postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "RESET_PASSWORD")), "$.testOtp");
        postJson("/api/auth/password/reset", null, Map.of("phone", phone, "otp", resetCode, "newPassword", "NewSecret@456"))
                .andExpect(status().isOk());
        get("/api/me", access).andExpect(status().isUnauthorized());
        postJson("/api/auth/login", null, Map.of("phone", phone, "password", "NewSecret@456")).andExpect(status().isOk());
    }

    @Test
    void testAccountsAcceptFixedTestingOtp() throws Exception {
        postJson("/api/auth/login/otp", null, Map.of("phone", TestAccounts.CUSTOMER_3, "otp", "123456")).andExpect(status().isOk());
    }

    @Test
    void suspendedUserIsBlockedImmediately() throws Exception {
        String phone = "9876500003";
        String code = read(postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "REGISTER")), "$.testOtp");
        var reg = postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "Suspend Me", "password", "Secret@123"));
        String userToken = read(reg, "$.accessToken");
        long userId = readLong(reg, "$.user.id");

        String admin = login(TestAccounts.SUPER_ADMIN);
        postJson("/api/admin/users/" + userId + "/suspend", admin, Map.of("reason", "Test suspension")).andExpect(status().isOk());

        get("/api/me", userToken).andExpect(status().isUnauthorized());
        postJson("/api/auth/login", null, Map.of("phone", phone, "password", "Secret@123")).andExpect(status().isForbidden());
        get("/api/admin/audit-logs?entityType=USER&entityId=" + userId, admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].action").value("USER_SUSPENDED"))
                .andExpect(jsonPath("$.content[0].reason").value("Test suspension"));
    }

    @Test
    void accountDeletionAnonymisesData() throws Exception {
        String phone = "9876500004";
        String code = read(postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "REGISTER")), "$.testOtp");
        String token = read(postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "Delete Me",
                "password", "Secret@123", "email", "deleteme@example.com")), "$.accessToken");
        deleteJson("/api/me", token, Map.of("password", "Secret@123", "reason", "testing")).andExpect(status().isOk());
        postJson("/api/auth/login", null, Map.of("phone", phone, "password", "Secret@123")).andExpect(status().isUnauthorized());
        // the phone number is free again
        postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "REGISTER")).andExpect(status().isOk());
    }
}
