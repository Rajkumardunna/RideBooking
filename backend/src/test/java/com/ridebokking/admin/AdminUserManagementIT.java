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
        postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "RESET_PASSWORD")).andExpect(status().isOk());
        String code = devCode(phone, "RESET_PASSWORD");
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

        // Edit details can also change the admin role and the City Admin cities in one save (Edit dialog).
        putJson("/api/admin/users/" + supportId + "/details", superAdmin, Map.of("fullName", "Support Desk Lead", "reason", "IT: now city admin",
                "staffRoles", List.of("CITY_ADMIN"), "cityIds", List.of(1, 2)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.adminCityIds.length()").value(2));
        List<String> nowRoles = read(get("/api/admin/users/" + supportId, superAdmin), "$.user.roles");
        assertThat(nowRoles).containsExactlyInAnyOrder("CUSTOMER", "CITY_ADMIN");
        assertThat(lastAuditAction(superAdmin, supportId)).isEqualTo("USER_ROLES_CHANGED");
        putJson("/api/admin/users/" + supportId + "/details", superAdmin, Map.of("fullName", "Support Desk Lead", "reason", "IT",
                "staffRoles", List.of("CITY_ADMIN"), "cityIds", List.of())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CITY_REQUIRED"));
        putJson("/api/admin/users/" + supportId + "/details", superAdmin, Map.of("fullName", "Support Desk Lead", "reason", "IT",
                "staffRoles", List.of("DRIVER"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STAFF_ROLE_REQUIRED"));
        putJson("/api/admin/users/" + supportId + "/details", superAdmin, Map.of("fullName", "Support Desk Lead", "reason", "IT: back",
                "staffRoles", List.of("SUPPORT_ADMIN"), "cityIds", List.of(1)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.adminCityIds.length()").value(1));
        // Support Admin cities are optional: none means all cities.
        putJson("/api/admin/users/" + supportId + "/details", superAdmin, Map.of("fullName", "Support Desk Lead", "reason", "IT: all cities",
                "staffRoles", List.of("SUPPORT_ADMIN"), "cityIds", List.of()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.adminCityIds.length()").value(0));
        // A Super Admin works on all cities: no city list is kept.
        putJson("/api/admin/users/" + supportId + "/roles", superAdmin, Map.of("roles", List.of("SUPER_ADMIN", "SUPPORT_ADMIN"), "cityIds", List.of(1), "reason", "IT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.adminCityIds.length()").value(0));
        putJson("/api/admin/users/" + supportId + "/roles", superAdmin, Map.of("roles", List.of("SUPPORT_ADMIN"), "reason", "IT: back"))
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
    void supportAdminWithCitiesSeesOnlyThoseCities() throws Exception {
        String superAdmin = login(TestAccounts.SUPER_ADMIN);
        long vjaId = create(superAdmin, "9822200061", "VJA Support", "SUPPORT_ADMIN", List.of(2));
        create(superAdmin, "9822200062", "HYD Support", "SUPPORT_ADMIN", List.of(1));
        get("/api/admin/users/" + vjaId, superAdmin).andExpect(jsonPath("$.adminCityIds[0]").value(2));
        String vja = setPasswordAndSignIn("9822200061", "VjaSupport@2026");
        String hyd = setPasswordAndSignIn("9822200062", "HydSupport@2026");
        String allCities = login(TestAccounts.SUPPORT_ADMIN);

        // A Hyderabad driver raises a ticket.
        String driver = login(TestAccounts.DRIVER_BIKE);
        long ticket = readLong(postJson("/api/support/tickets", driver, Map.of("category", "OTHER", "subject", "City scope check",
                "description", "Ticket from a Hyderabad driver")).andExpect(status().isOk()), "$.id");
        long hydDriver = readLong(get("/api/admin/users?q=" + TestAccounts.DRIVER_BIKE, superAdmin), "$.content[0].user.id");

        // Vijayawada Support Admin: not listed, cannot open or act on it, cannot see the driver or platform totals.
        List<Number> vjaTickets = read(get("/api/admin/support/tickets", vja).andExpect(status().isOk()), "$.content[*].id");
        assertThat(vjaTickets.stream().map(Number::longValue).toList()).doesNotContain(ticket);
        get("/api/admin/support/tickets/" + ticket, vja).andExpect(status().isForbidden());
        postJson("/api/admin/support/tickets/" + ticket + "/reply", vja, Map.of("message", "Hi")).andExpect(status().isForbidden());
        get("/api/admin/users?q=" + TestAccounts.DRIVER_BIKE, vja).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        get("/api/admin/users/" + hydDriver, vja).andExpect(status().isForbidden());
        postJson("/api/admin/users/" + hydDriver + "/suspend", vja, Map.of("reason", "IT")).andExpect(status().isForbidden());
        get("/api/admin/users/stats", vja).andExpect(status().isForbidden());
        get("/api/admin/payments/reconciliation", vja).andExpect(status().isForbidden());
        get("/api/admin/sos", vja).andExpect(status().isOk());
        get("/api/admin/payments", vja).andExpect(status().isOk());
        get("/api/admin/payments/refunds", vja).andExpect(status().isOk());
        get("/api/admin/safety/reports", vja).andExpect(status().isOk());

        // Hyderabad Support Admin and an all-cities Support Admin both see and open it.
        for (String token : List.of(hyd, allCities)) {
            List<Number> ids = read(get("/api/admin/support/tickets", token).andExpect(status().isOk()), "$.content[*].id");
            assertThat(ids.stream().map(Number::longValue).toList()).contains(ticket);
            get("/api/admin/support/tickets/" + ticket, token).andExpect(status().isOk());
            get("/api/admin/users/" + hydDriver, token).andExpect(status().isOk());
        }
        get("/api/admin/users/stats", allCities).andExpect(status().isOk());
        get("/api/admin/payments/reconciliation", allCities).andExpect(status().isOk());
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

    @Test
    void superAdminAccountsAreHiddenFromCityAndSupportAdmins() throws Exception {
        String superAdmin = login(TestAccounts.SUPER_ADMIN);
        long superId = readLong(get("/api/admin/users?q=" + TestAccounts.SUPER_ADMIN, superAdmin).andExpect(status().isOk()), "$.content[0].user.id");
        // A person who is both City Admin and Support Admin (like the hosted DEV account) is still not a Super Admin.
        create(superAdmin, "9822200041", "Two Hats", "SUPPORT_ADMIN", List.of());
        putJson("/api/admin/users/" + readLong(get("/api/admin/users?q=9822200041", superAdmin), "$.content[0].user.id") + "/roles", superAdmin,
                Map.of("roles", List.of("CITY_ADMIN", "SUPPORT_ADMIN"), "cityIds", List.of(1), "reason", "IT")).andExpect(status().isOk());
        String twoHats = setPasswordAndSignIn("9822200041", "TwoHats@2026");

        for (String token : List.of(login(TestAccounts.SUPPORT_ADMIN), login(TestAccounts.CITY_ADMIN_HYD), twoHats)) {
            List<String> phones = read(get("/api/admin/users?page=0", token).andExpect(status().isOk()), "$.content[*].user.phone");
            assertThat(phones).doesNotContain(TestAccounts.SUPER_ADMIN);
            get("/api/admin/users?q=" + TestAccounts.SUPER_ADMIN, token).andExpect(jsonPath("$.totalElements").value(0));
            get("/api/admin/users?role=SUPER_ADMIN", token).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
            get("/api/admin/users/" + superId, token).andExpect(status().is4xxClientError());
            postJson("/api/admin/users/" + superId + "/suspend", token, Map.of("reason", "IT")).andExpect(status().is4xxClientError());
            postJson("/api/admin/users/" + superId + "/reactivate", token, Map.of("reason", "IT")).andExpect(status().is4xxClientError());
        }
        // Support Admin still sees customers, and the Super Admin still sees everyone.
        List<String> supportSees = read(get("/api/admin/users?q=" + TestAccounts.CUSTOMER_MALE, login(TestAccounts.SUPPORT_ADMIN)), "$.content[*].user.phone");
        assertThat(supportSees).contains(TestAccounts.CUSTOMER_MALE);
        get("/api/admin/users/" + superId, superAdmin).andExpect(status().isOk());
        get("/api/admin/users?role=SUPER_ADMIN", superAdmin).andExpect(jsonPath("$.totalElements").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
    }
}
