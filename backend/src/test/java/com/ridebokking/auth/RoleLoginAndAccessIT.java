package com.ridebokking.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.geo.GeoRepositories.CityRepository;
import com.ridebokking.testdata.TestAccounts;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** All six roles: sign-in, landing roles, staff account creation, OTP and password protections, and access limits. */
class RoleLoginAndAccessIT extends IntegrationTestBase {

    @Autowired CityRepository cities;

    private static final Map<String, Object> WEB = Map.of("deviceId", "it", "deviceName", "IT", "platform", "WEB");

    private org.springframework.test.web.servlet.ResultActions passwordLogin(String phone, String password) throws Exception {
        return postJson("/api/auth/login", null, Map.of("phone", phone, "password", password, "device", WEB));
    }

    @Test
    void allSixRolesSignInWithTheirOwnRoles() throws Exception {
        Map<String, String> expected = Map.of(
                TestAccounts.SUPER_ADMIN, "SUPER_ADMIN", TestAccounts.CITY_ADMIN_HYD, "CITY_ADMIN", TestAccounts.SUPPORT_ADMIN, "SUPPORT_ADMIN",
                TestAccounts.OPERATOR_OWNER, "OPERATOR", TestAccounts.DRIVER_BIKE, "DRIVER", TestAccounts.CUSTOMER_MALE, "CUSTOMER");
        for (var e : expected.entrySet()) {
            var r = passwordLogin(e.getKey(), TestAccounts.PASSWORD).andExpect(status().isOk())
                    .andExpect(jsonPath("$.accessToken").isNotEmpty()).andExpect(jsonPath("$.refreshToken").isNotEmpty());
            List<String> roles = read(r, "$.user.roles");
            assertThat(roles).as(e.getKey()).contains(e.getValue());
        }
        List<String> customer = read(passwordLogin(TestAccounts.CUSTOMER_MALE, TestAccounts.PASSWORD), "$.user.roles");
        assertThat(customer).containsExactly("CUSTOMER");
        // Each role reaches its own dashboard API.
        get("/api/admin/dashboard/summary", login(TestAccounts.SUPER_ADMIN)).andExpect(status().isOk());
        get("/api/admin/dashboard/summary", login(TestAccounts.CITY_ADMIN_HYD)).andExpect(status().isOk());
        get("/api/admin/support/tickets", login(TestAccounts.SUPPORT_ADMIN)).andExpect(status().isOk());
        get("/api/operator/me", login(TestAccounts.OPERATOR_OWNER)).andExpect(status().isOk());
        get("/api/driver/profile", login(TestAccounts.DRIVER_BIKE)).andExpect(status().isOk());
        get("/api/me", login(TestAccounts.CUSTOMER_MALE)).andExpect(status().isOk());
    }

    @Test
    void wrongRoleAndNoTokenAreRefused() throws Exception {
        String customer = login(TestAccounts.CUSTOMER_MALE), driver = login(TestAccounts.DRIVER_BIKE), operator = login(TestAccounts.OPERATOR_OWNER);
        String support = login(TestAccounts.SUPPORT_ADMIN), city = login(TestAccounts.CITY_ADMIN_HYD);
        Object[][] refused = {
                {customer, "/api/admin/dashboard/summary"}, {customer, "/api/operator/me"}, {customer, "/api/admin/users"},
                {driver, "/api/admin/dashboard/summary"}, {driver, "/api/operator/bookings"}, {driver, "/api/admin/drivers"},
                {operator, "/api/admin/dashboard/summary"}, {operator, "/api/admin/users"}, {operator, "/api/admin/settings"},
                {support, "/api/operator/me"}, {support, "/api/operator/bookings"},
                {city, "/api/admin/audit-logs"}, {city, "/api/admin/payments"}, {city, "/api/admin/users/stats"}, {city, "/api/operator/me"},
        };
        for (Object[] r : refused) {
            int code = get((String) r[1], (String) r[0]).andReturn().getResponse().getStatus();
            assertThat(code).as("GET " + r[1]).isEqualTo(403);
        }
        get("/api/admin/dashboard/summary", null).andExpect(status().isUnauthorized());
        get("/api/me", "not-a-real-token").andExpect(status().isUnauthorized());
        get("/api/driver/profile", null).andExpect(status().isUnauthorized());
        // Writes the role may not do.
        putJson("/api/admin/settings/app.default_theme", support, Map.of("value", "SYSTEM", "reason", "it")).andExpect(status().isForbidden());
        putJson("/api/admin/localride/fares", support, Map.of("cityId", 1, "vehicleType", "BIKE", "baseFare", 20, "perKm", 8, "perMinute", 1, "minimumFare", 30, "reason", "it")).andExpect(status().isForbidden());
        postJson("/api/admin/users/staff", city, Map.of("phone", "9811100001", "fullName", "Not Allowed", "roles", List.of("SUPPORT_ADMIN"), "reason", "it"))
                .andExpect(status().isForbidden());
    }

    @Test
    void newOperatorSignsUpRegistersTravelsAndWaitsForApproval() throws Exception {
        String phone = "9811100777";
        String code = read(postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "REGISTER")), "$.testOtp");
        String t = read(postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "New Travels Owner",
                "password", "Travels@123", "device", WEB)).andExpect(status().isOk()), "$.accessToken");
        // The operator portal learns why the account cannot use it yet (not the generic permission answer).
        get("/api/operator/me", t).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You are not staff of any bus operator"));
        postJson("/api/bus/operators/register", t, Map.of("name", "New IT Travels", "contactPhone", phone, "supportsTransfer", false,
                "baseCityId", cities.findByCodeIgnoreCase("HYD").orElseThrow().getId()))
                .andExpect(status().isOk());
        get("/api/operator/me", t).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Your operator account is pending"));
        // Other operator APIs stay closed until Admin approves.
        get("/api/operator/bookings", t).andExpect(status().isForbidden());
    }

    @Test
    void publicSignUpNeverGivesAdminRoles() throws Exception {
        String phone = "9811100002";
        String code = read(postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "REGISTER")), "$.testOtp");
        var r = postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "Sneaky", "password", "Secret@123",
                "roles", List.of("SUPER_ADMIN"), "role", "SUPER_ADMIN")).andExpect(status().isOk());
        List<String> roles = read(r, "$.user.roles");
        assertThat(roles).containsExactly("CUSTOMER");
        get("/api/admin/dashboard/summary", (String) read(r, "$.accessToken")).andExpect(status().isForbidden());
    }

    @Test
    void superAdminCreatesStaffWhoSetTheirOwnPassword() throws Exception {
        String superAdmin = login(TestAccounts.SUPER_ADMIN);
        String phone = "9811100003";
        // Checks before anything is created.
        postJson("/api/admin/users/staff", superAdmin, Map.of("phone", phone, "fullName", "City Lead", "roles", List.of("CITY_ADMIN"), "reason", "it"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CITY_REQUIRED"));
        postJson("/api/admin/users/staff", superAdmin, Map.of("phone", phone, "fullName", "Op", "roles", List.of("OPERATOR"), "reason", "it"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STAFF_ROLE_REQUIRED"));
        postJson("/api/admin/users/staff", superAdmin, Map.of("phone", TestAccounts.CUSTOMER_3, "fullName", "Dup", "roles", List.of("SUPPORT_ADMIN"), "reason", "it"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PHONE_ALREADY_REGISTERED"));
        postJson("/api/admin/users/staff", superAdmin, Map.of("phone", "12345", "fullName", "Bad", "roles", List.of("SUPPORT_ADMIN"), "reason", "it"))
                .andExpect(status().isBadRequest());

        var created = postJson("/api/admin/users/staff", superAdmin, Map.of("phone", phone, "fullName", "Support Lead",
                "email", "support.lead@example.com", "roles", List.of("SUPPORT_ADMIN"), "reason", "New support lead")).andExpect(status().isOk());
        List<String> roles = read(created, "$.user.roles");
        assertThat(roles).containsExactlyInAnyOrder("CUSTOMER", "SUPPORT_ADMIN");
        long id = readLong(created, "$.user.id");
        get("/api/admin/audit-logs?entityType=USER&entityId=" + id, superAdmin).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("STAFF_ACCOUNT_CREATED"));

        // No password exists that anyone knows: sign-in fails until the person sets one with OTP.
        passwordLogin(phone, TestAccounts.PASSWORD).andExpect(status().isUnauthorized());
        postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "RESET_PASSWORD")).andExpect(status().isOk());
        String code = devCode(phone, "RESET_PASSWORD");
        postJson("/api/auth/password/reset", null, Map.of("phone", phone, "otp", code, "newPassword", "MyOwn@2026")).andExpect(status().isOk());
        var signedIn = passwordLogin(phone, "MyOwn@2026").andExpect(status().isOk());
        List<String> signedInRoles = read(signedIn, "$.user.roles");
        assertThat(signedInRoles).contains("SUPPORT_ADMIN");
        String staff = read(signedIn, "$.accessToken");
        get("/api/admin/support/tickets", staff).andExpect(status().isOk());
        putJson("/api/admin/settings/app.default_theme", staff, Map.of("value", "SYSTEM", "reason", "it")).andExpect(status().isForbidden());

        // A City Admin created the same way only gets the chosen city.
        var city = postJson("/api/admin/users/staff", superAdmin, Map.of("phone", "9811100004", "fullName", "VJA Lead",
                "roles", List.of("CITY_ADMIN"), "cityIds", List.of(2), "reason", "New city lead")).andExpect(status().isOk());
        List<Integer> cityIds = read(city, "$.adminCityIds");
        assertThat(cityIds).containsExactly(2);
    }

    @Test
    void cityAdminSeesOnlyPeopleOfTheirCities() throws Exception {
        String city = login(TestAccounts.CITY_ADMIN_HYD), superAdmin = login(TestAccounts.SUPER_ADMIN);
        long supportId = readLong(get("/api/admin/users?q=" + TestAccounts.SUPPORT_ADMIN, superAdmin), "$.content[0].user.id");
        get("/api/admin/users/" + supportId, superAdmin).andExpect(status().isOk());
        get("/api/admin/users/" + supportId, city).andExpect(status().isForbidden());
        get("/api/admin/users?q=" + TestAccounts.SUPPORT_ADMIN, city).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        // Their own city's driver is visible.
        var drivers = get("/api/admin/users?q=" + TestAccounts.DRIVER_BIKE, city).andExpect(status().isOk());
        assertThat(readLong(drivers, "$.totalElements")).isEqualTo(1);
    }

    @Test
    void otpResendWaitsAndCodesExpireOrFail() throws Exception {
        String phone = TestAccounts.CUSTOMER_3;
        var first = postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "LOGIN")).andExpect(status().isOk());
        String code = read(first, "$.testOtp");
        assertThat(code).matches("[0-9]{6}");
        postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "LOGIN"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("OTP_RESEND_WAIT"));
        // Another purpose is independent.
        postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "RESET_PASSWORD")).andExpect(status().isOk());
        String wrong = code.equals("000000") ? "111111" : "000000";
        postJson("/api/auth/login/otp", null, Map.of("phone", phone, "otp", wrong)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_INVALID"));
        postJson("/api/auth/login/otp", null, Map.of("phone", phone, "otp", code, "device", WEB)).andExpect(status().isOk());
        // A used code cannot be used again.
        postJson("/api/auth/login/otp", null, Map.of("phone", phone, "otp", code)).andExpect(status().isBadRequest());
        postJson("/api/auth/otp/send", null, Map.of("phone", "12345", "purpose", "LOGIN")).andExpect(status().isBadRequest());
        postJson("/api/auth/otp/send", null, Map.of("phone", "9811100099", "purpose", "LOGIN")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PHONE_NOT_REGISTERED"));
    }

    @Test
    void repeatedWrongPasswordsPausePasswordSignIn() throws Exception {
        String phone = TestAccounts.CUSTOMER_FEMALE;
        for (int i = 0; i < 5; i++) passwordLogin(phone, "Wrong@" + i + "pass").andExpect(status().isUnauthorized());
        passwordLogin(phone, TestAccounts.PASSWORD).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("LOGIN_LOCKED"));
        // OTP sign-in still works for the owner of the phone, and other accounts are not affected.
        postJson("/api/auth/login/otp", null, Map.of("phone", phone, "otp", "123456", "device", WEB)).andExpect(status().isOk());
        passwordLogin(TestAccounts.CUSTOMER_MALE, TestAccounts.PASSWORD).andExpect(status().isOk());
    }

    @Test
    void newPasswordsNeedALetterAndANumber() throws Exception {
        String phone = "9811100005";
        String code = read(postJson("/api/auth/otp/send", null, Map.of("phone", phone, "purpose", "REGISTER")), "$.testOtp");
        postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "Weak", "password", "onlyletters"))
                .andExpect(status().isBadRequest());
        postJson("/api/auth/register", null, Map.of("phone", phone, "otp", code, "fullName", "Weak", "password", "short1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void logoutEndsTheSessionAtOnce() throws Exception {
        var r = passwordLogin(TestAccounts.OPERATOR_OWNER, TestAccounts.PASSWORD).andExpect(status().isOk());
        String access = read(r, "$.accessToken"), refresh = read(r, "$.refreshToken");
        get("/api/operator/me", access).andExpect(status().isOk());
        postJson("/api/auth/logout", access, Map.of()).andExpect(status().isOk());
        get("/api/operator/me", access).andExpect(status().isUnauthorized());
        postJson("/api/auth/refresh", null, Map.of("refreshToken", refresh)).andExpect(status().isUnauthorized());
    }
}
