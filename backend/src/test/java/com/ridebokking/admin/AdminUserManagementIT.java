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
 * Admin User Management in the one Main Admin Portal: only a Super Admin creates and manages City Admin and Support
 * Admin accounts. Every rule is checked on the server, whatever the web pages show.
 */
class AdminUserManagementIT extends IntegrationTestBase {

    private static final Map<String, String> WEB = Map.of("deviceId", "it-admin-web", "deviceName", "IT", "platform", "WEB");

    private ResultActions passwordLogin(String phone, String password) throws Exception {
        return postJson("/api/auth/login", null, Map.of("phone", phone, "password", password, "device", WEB));
    }

    /** The new admin sets their own password through the existing OTP flow, then signs in. */
    private String setPasswordAndSignIn(String phone, String password) throws Exception {
        String code = read(postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "RESET_PASSWORD")), "$.testOtp");
        postJson("/api/auth/password/reset", null, Map.of("phone", phone, "otp", code, "newPassword", password)).andExpect(status().isOk());
        return read(passwordLogin(phone, password).andExpect(status().isOk()), "$.accessToken");
    }

    private long create(String superAdmin, String phone, String name, String role, List<Integer> cities) throws Exception {
        var r = postJson("/api/admin/users/staff", superAdmin, Map.of("phone", phone, "fullName", name, "roles", List.of(role),
                "cityIds", cities, "reason", "IT: new " + role)).andExpect(status().isOk());
        return readLong(r, "$.user.id");
    }

    private String lastAuditAction(String superAdmin, long userId) throws Exception {
        return read(get("/api/admin/audit-logs?entityType=USER&entityId=" + userId, superAdmin).andExpect(status().isOk()), "$.content[0].action");
    }

    @Test
    void superAdminManagesCityAndSupportAdmins() throws Exception {
        String superAdmin = login(TestAccounts.SUPER_ADMIN);
        long cityId = create(superAdmin, "9822200001", "Vijayawada Lead", "CITY_ADMIN", List.of(2));
        long supportId = create(superAdmin, "9822200002", "Support Desk", "SUPPORT_ADMIN", List.of());
        assertThat(lastAuditAction(superAdmin, cityId)).isEqualTo("STAFF_ACCOUNT_CREATED");

        // The list shows admin accounts only, with role and status filters.
        var all = get("/api/admin/users/admins?page=0", superAdmin).andExpect(status().isOk());
        List<String> phones = read(all, "$.content[*].user.phone");
        assertThat(phones).contains("9822200001", "9822200002", TestAccounts.SUPER_ADMIN, TestAccounts.CITY_ADMIN_HYD, TestAccounts.SUPPORT_ADMIN)
                .doesNotContain(TestAccounts.CUSTOMER_MALE, TestAccounts.DRIVER_BIKE, TestAccounts.OPERATOR_OWNER);
        List<String> cityOnly = read(get("/api/admin/users/admins?role=CITY_ADMIN", superAdmin), "$.content[*].user.phone");
        assertThat(cityOnly).contains("9822200001").doesNotContain("9822200002");
        get("/api/admin/users/admins?role=DRIVER", superAdmin).andExpect(status().isBadRequest());

        // Edit details (name, email), audited.
        putJson("/api/admin/users/" + supportId + "/details", superAdmin, Map.of("fullName", "Support Desk Lead", "email", "desk@example.com", "reason", "IT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.fullName").value("Support Desk Lead"));
        assertThat(lastAuditAction(superAdmin, supportId)).isEqualTo("STAFF_DETAILS_CHANGED");
        long customerId = readLong(get("/api/admin/users?q=" + TestAccounts.CUSTOMER_3, superAdmin), "$.content[0].user.id");
        putJson("/api/admin/users/" + customerId + "/details", superAdmin, Map.of("fullName", "X Y", "reason", "IT"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("NOT_STAFF_ACCOUNT"));

        // Role change with more cities, audited.
        putJson("/api/admin/users/" + cityId + "/roles", superAdmin, Map.of("roles", List.of("CITY_ADMIN"), "cityIds", List.of(1, 2), "reason", "IT: second city"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.adminCityIds.length()").value(2));
        assertThat(lastAuditAction(superAdmin, cityId)).isEqualTo("USER_ROLES_CHANGED");
        putJson("/api/admin/users/" + cityId + "/roles", superAdmin, Map.of("roles", List.of("CITY_ADMIN"), "cityIds", List.of(2), "reason", "IT: back to one city"))
                .andExpect(status().isOk());

        // A Super Admin cannot switch off their own account.
        long selfId = readLong(get("/api/me", superAdmin), "$.id");
        postJson("/api/admin/users/" + selfId + "/deactivate", superAdmin, Map.of("reason", "IT")).andExpect(status().isBadRequest());
    }

    @Test
    void newCityAdminSeesOnlyTheirCity() throws Exception {
        String superAdmin = login(TestAccounts.SUPER_ADMIN);
        create(superAdmin, "9822200011", "VJA City Lead", "CITY_ADMIN", List.of(2));
        String city = setPasswordAndSignIn("9822200011", "CityLead@2026");

        get("/api/admin/dashboard/summary", city).andExpect(status().isOk()).andExpect(jsonPath("$.cityScoped").value(true));
        // The Hyderabad driver belongs to another city: not listed, not readable.
        get("/api/admin/users?q=" + TestAccounts.DRIVER_BIKE, city).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        long hydDriver = readLong(get("/api/admin/users?q=" + TestAccounts.DRIVER_BIKE, superAdmin), "$.content[0].user.id");
        get("/api/admin/users/" + hydDriver, city).andExpect(status().isForbidden());
        // No admin management, no platform settings.
        get("/api/admin/users/admins", city).andExpect(status().isForbidden());
        postJson("/api/admin/users/staff", city, Map.of("phone", "9822200019", "fullName", "Nope", "roles", List.of("SUPPORT_ADMIN"), "reason", "IT"))
                .andExpect(status().isForbidden());
        putJson("/api/admin/settings/app.default_theme", city, Map.of("value", "SYSTEM", "reason", "IT")).andExpect(status().isForbidden());
    }

    @Test
    void newSupportAdminCannotGainSuperAdminPowers() throws Exception {
        String superAdmin = login(TestAccounts.SUPER_ADMIN);
        long supportId = create(superAdmin, "9822200021", "Night Support", "SUPPORT_ADMIN", List.of());
        String support = setPasswordAndSignIn("9822200021", "Support@2026");
        long cityAdminId = readLong(get("/api/admin/users?q=" + TestAccounts.CITY_ADMIN_HYD, superAdmin), "$.content[0].user.id");

        get("/api/admin/support/tickets", support).andExpect(status().isOk());
        get("/api/admin/users/admins", support).andExpect(status().isForbidden());
        postJson("/api/admin/users/staff", support, Map.of("phone", "9822200029", "fullName", "Nope", "roles", List.of("SUPER_ADMIN"), "reason", "IT"))
                .andExpect(status().isForbidden());
        putJson("/api/admin/users/" + supportId + "/roles", support, Map.of("roles", List.of("SUPER_ADMIN", "SUPPORT_ADMIN"), "reason", "IT"))
                .andExpect(status().isForbidden());
        putJson("/api/admin/users/" + supportId + "/details", support, Map.of("fullName", "Me", "reason", "IT")).andExpect(status().isForbidden());
        postJson("/api/admin/users/" + cityAdminId + "/deactivate", support, Map.of("reason", "IT")).andExpect(status().isForbidden());
        postJson("/api/admin/users/" + cityAdminId + "/reset-access", support, Map.of("reason", "IT")).andExpect(status().isForbidden());
        postJson("/api/admin/users/" + cityAdminId + "/suspend", support, Map.of("reason", "IT")).andExpect(status().isForbidden());
        putJson("/api/admin/settings/app.default_theme", support, Map.of("value", "SYSTEM", "reason", "IT")).andExpect(status().isForbidden());
        List<String> roles = read(get("/api/me", support), "$.roles");
        assertThat(roles).containsExactlyInAnyOrder("CUSTOMER", "SUPPORT_ADMIN");
    }

    @Test
    void deactivateActivateSuspendAndResetAccess() throws Exception {
        String superAdmin = login(TestAccounts.SUPER_ADMIN);
        long id = create(superAdmin, "9822200031", "Weekend Support", "SUPPORT_ADMIN", List.of());
        String token = setPasswordAndSignIn("9822200031", "Weekend@2026");

        // Deactivate: signed out at once and cannot sign in.
        postJson("/api/admin/users/" + id + "/deactivate", superAdmin, Map.of("reason", "Left the team"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DEACTIVATED"));
        assertThat(lastAuditAction(superAdmin, id)).isEqualTo("STAFF_DEACTIVATED");
        get("/api/admin/support/tickets", token).andExpect(status().isUnauthorized());
        passwordLogin("9822200031", "Weekend@2026").andExpect(status().isForbidden());

        // Activate again.
        postJson("/api/admin/users/" + id + "/reactivate", superAdmin, Map.of("reason", "Back"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        token = read(passwordLogin("9822200031", "Weekend@2026").andExpect(status().isOk()), "$.accessToken");

        // Suspend and lift it.
        postJson("/api/admin/users/" + id + "/suspend", superAdmin, Map.of("reason", "Review")).andExpect(jsonPath("$.status").value("SUSPENDED"));
        passwordLogin("9822200031", "Weekend@2026").andExpect(status().isForbidden());
        postJson("/api/admin/users/" + id + "/reactivate", superAdmin, Map.of("reason", "Cleared")).andExpect(status().isOk());

        // Reset access: old password and sessions stop working; the person sets a new one with OTP. Nothing is shown.
        token = read(passwordLogin("9822200031", "Weekend@2026").andExpect(status().isOk()), "$.accessToken");
        var reset = postJson("/api/admin/users/" + id + "/reset-access", superAdmin, Map.of("reason", "Lost phone")).andExpect(status().isOk());
        assertThat(reset.andReturn().getResponse().getContentAsString()).doesNotContain("passwordHash").doesNotContain("Weekend@2026");
        assertThat(lastAuditAction(superAdmin, id)).isEqualTo("STAFF_ACCESS_RESET");
        get("/api/admin/support/tickets", token).andExpect(status().isUnauthorized());
        passwordLogin("9822200031", "Weekend@2026").andExpect(status().isUnauthorized());
        setPasswordAndSignIn("9822200031", "NewWeekend@2026");
    }
}
