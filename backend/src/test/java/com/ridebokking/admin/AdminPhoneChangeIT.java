package com.ridebokking.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Changing an account's sign-in mobile number: only Super Admin, OTP to the new number, reason required and audited,
 * the number must be free, the old number stops working and every session of that account is signed out.
 */
class AdminPhoneChangeIT extends IntegrationTestBase {

    private static final Map<String, String> WEB = Map.of("deviceId", "it-phone-change", "deviceName", "IT", "platform", "WEB");

    private ResultActions passwordLogin(String phone, String password) throws Exception {
        return postJson("/api/auth/login", null, Map.of("phone", phone, "password", password, "device", WEB));
    }

    private String setPasswordAndSignIn(String phone, String password) throws Exception {
        postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "RESET_PASSWORD")).andExpect(status().isOk());
        String code = devCode(phone, "RESET_PASSWORD");
        postJson("/api/auth/password/reset", null, Map.of("phone", phone, "otp", code, "newPassword", password)).andExpect(status().isOk());
        return read(passwordLogin(phone, password).andExpect(status().isOk()), "$.accessToken");
    }

    private long create(String superAdmin, String phone, String role) throws Exception {
        return readLong(postJson("/api/admin/users/staff", superAdmin, Map.of("phone", phone, "fullName", "Phone IT " + role,
                "roles", List.of(role), "cityIds", List.of(1), "reason", "IT")).andExpect(status().isOk()), "$.user.id");
    }

    private String sendCode(String token, long id, String newPhone) throws Exception {
        return read(postJson("/api/admin/users/" + id + "/phone/send-otp", token, Map.of("newPhone", newPhone)).andExpect(status().isOk()), "$.testOtp");
    }

    @Test
    void superAdminChangesAnAdminsNumberWithOtp() throws Exception {
        String superAdmin = login(TestAccounts.SUPER_ADMIN);
        long id = create(superAdmin, "9833300001", "CITY_ADMIN");
        String cityToken = setPasswordAndSignIn("9833300001", "PhoneIt@2026");

        // The new number must be free, valid and different.
        postJson("/api/admin/users/" + id + "/phone/send-otp", superAdmin, Map.of("newPhone", TestAccounts.CUSTOMER_3))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PHONE_ALREADY_REGISTERED"));
        postJson("/api/admin/users/" + id + "/phone/send-otp", superAdmin, Map.of("newPhone", "9833300001"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SAME_PHONE"));
        postJson("/api/admin/users/" + id + "/phone/send-otp", superAdmin, Map.of("newPhone", "12345"))
                .andExpect(status().isBadRequest());

        String code = sendCode(superAdmin, id, "9833300002");
        assertThat(code).isNotBlank();
        // Wrong code and missing reason are refused; nothing changes.
        putJson("/api/admin/users/" + id + "/phone", superAdmin, Map.of("newPhone", "9833300002", "otp", "000000x", "reason", "IT"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OTP_INVALID"));
        putJson("/api/admin/users/" + id + "/phone", superAdmin, Map.of("newPhone", "9833300002", "otp", code))
                .andExpect(status().isBadRequest());

        putJson("/api/admin/users/" + id + "/phone", superAdmin, Map.of("newPhone", "9833300002", "otp", code, "reason", "IT: new SIM"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.phone").value("9833300002"));
        assertThat((String) read(get("/api/admin/audit-logs?entityType=USER&entityId=" + id, superAdmin), "$.content[0].action"))
                .isEqualTo("USER_PHONE_CHANGED");

        // The old session is signed out, the old number no longer signs in, the new number does.
        get("/api/me", cityToken).andExpect(status().isUnauthorized());
        passwordLogin("9833300001", "PhoneIt@2026").andExpect(status().isUnauthorized());
        passwordLogin("9833300002", "PhoneIt@2026").andExpect(status().isOk());
        // The used code cannot be used again.
        putJson("/api/admin/users/" + id + "/phone", superAdmin, Map.of("newPhone", "9833300003", "otp", code, "reason", "IT"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlySuperAdminMayChangeNumbers() throws Exception {
        String support = login(TestAccounts.SUPPORT_ADMIN);
        String superAdmin = login(TestAccounts.SUPER_ADMIN);
        long customerId = readLong(get("/api/admin/users?q=" + TestAccounts.CUSTOMER_3, superAdmin), "$.content[0].user.id");
        postJson("/api/admin/users/" + customerId + "/phone/send-otp", support, Map.of("newPhone", "9833300011"))
                .andExpect(status().isForbidden());
        putJson("/api/admin/users/" + customerId + "/phone", support, Map.of("newPhone", "9833300011", "otp", "123456", "reason", "IT"))
                .andExpect(status().isForbidden());
        // A Super Admin may change a customer's number too.
        String code = sendCode(superAdmin, customerId, "9833300012");
        putJson("/api/admin/users/" + customerId + "/phone", superAdmin, Map.of("newPhone", "9833300012", "otp", code, "reason", "IT"))
                .andExpect(status().isOk());
        String back = sendCode(superAdmin, customerId, TestAccounts.CUSTOMER_3);
        putJson("/api/admin/users/" + customerId + "/phone", superAdmin, Map.of("newPhone", TestAccounts.CUSTOMER_3, "otp", back, "reason", "IT: back"))
                .andExpect(status().isOk());
    }

    @Test
    void superAdminChangingOwnNumberConfirmsWithPassword() throws Exception {
        String superAdmin = login(TestAccounts.SUPER_ADMIN);
        long id = create(superAdmin, "9833300021", "SUPER_ADMIN");
        String self = setPasswordAndSignIn("9833300021", "SelfSa@2026");
        String code = sendCode(self, id, "9833300022");
        putJson("/api/admin/users/" + id + "/phone", self, Map.of("newPhone", "9833300022", "otp", code, "reason", "IT"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PASSWORD_WRONG"));
        putJson("/api/admin/users/" + id + "/phone", self, Map.of("newPhone", "9833300022", "otp", code, "reason", "IT", "currentPassword", "nope"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PASSWORD_WRONG"));
        putJson("/api/admin/users/" + id + "/phone", self, Map.of("newPhone", "9833300022", "otp", code, "reason", "IT: own new SIM",
                "currentPassword", "SelfSa@2026")).andExpect(status().isOk());
        get("/api/me", self).andExpect(status().isUnauthorized());
        passwordLogin("9833300022", "SelfSa@2026").andExpect(status().isOk());
    }
}
