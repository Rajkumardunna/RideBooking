package com.ridebokking.bus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.testdata.TestAccounts;
import com.ridebokking.user.User;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

/** City Admin approves or rejects bus operators based in their own cities; suspend stays with Super Admin. */
class OperatorCityApprovalIT extends BusItSupport {

    @Autowired PasswordEncoder encoder;

    private String newUser(String phone) throws Exception {
        if (users.findByPhone(phone).isEmpty()) {
            User u = new User();
            u.setPhone(phone);
            u.setFullName("Operator Owner " + phone);
            u.setGender("MALE");
            u.setDateOfBirth(LocalDate.of(1990, 1, 1));
            u.setPasswordHash(encoder.encode(TestAccounts.PASSWORD));
            u.setPhoneVerified(true);
            u.setTestAccount(true);
            users.save(u);
        }
        return login(phone);
    }

    private long register(String token, String name, Long cityId) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("name", name, "contactPhone", "9876543210", "supportsTransfer", false));
        if (cityId != null) body.put("baseCityId", cityId);
        return ((Number) read(postJson("/api/bus/operators/register", token, body).andExpect(status().isOk()), "$.id")).longValue();
    }

    private Map<String, Object> st(String s) { return Map.of("status", s, "reason", "IT check"); }

    @Test
    void signUpNeedsBaseCity() throws Exception {
        String u = newUser("9000009901");
        postJson("/api/bus/operators/register", u, Map.of("name", "No City Travels", "contactPhone", "9876543210", "supportsTransfer", false))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CITY_REQUIRED"));
        postJson("/api/bus/operators/register", u, Map.of("name", "Bad City Travels", "contactPhone", "9876543210", "supportsTransfer", false, "baseCityId", 999999))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CITY_NOT_AVAILABLE"));
    }

    @Test
    void cityAdminApprovesOwnCityOperatorsOnly() throws Exception {
        Long hyd = cities.findByCodeIgnoreCase("HYD").orElseThrow().getId();
        Long vja = cities.findByCodeIgnoreCase("VJA").orElseThrow().getId();
        long hydOp = register(newUser("9000009902"), "Hyd Test Travels", hyd);
        long hydOp2 = register(newUser("9000009903"), "Hyd Second Travels", hyd);
        long vjaOp = register(newUser("9000009904"), "Vja Test Travels", vja);
        String ca = login(TestAccounts.CITY_ADMIN_HYD);
        String sa = login(TestAccounts.SUPER_ADMIN);

        // list: City Admin sees only Hyderabad operators; Super Admin sees all
        List<Number> seen = read(get("/api/admin/bus/operators?status=PENDING", ca).andExpect(status().isOk()), "$[*].id");
        assertThat(seen.stream().map(Number::longValue).toList()).contains(hydOp, hydOp2).doesNotContain(vjaOp);
        List<Number> cityIds = read(get("/api/admin/bus/operators", ca), "$[*].baseCityId");
        assertThat(cityIds).allMatch(c -> c != null && c.longValue() == hyd);
        List<Number> all = read(get("/api/admin/bus/operators", sa), "$[*].id");
        assertThat(all.stream().map(Number::longValue).toList()).contains(hydOp, vjaOp);

        // other city's operator: no approve, no staff list
        postJson("/api/admin/bus/operators/" + vjaOp + "/status", ca, st("APPROVED")).andExpect(status().isForbidden());
        get("/api/admin/bus/operators/" + vjaOp + "/staff", ca).andExpect(status().isForbidden());
        get("/api/admin/bus/operators/" + hydOp + "/staff", ca).andExpect(status().isOk());

        // own city: approve and reject
        postJson("/api/admin/bus/operators/" + hydOp + "/status", ca, st("APPROVED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        postJson("/api/admin/bus/operators/" + hydOp2 + "/status", ca, st("REJECTED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        // a rejected operator may be approved again by the City Admin
        postJson("/api/admin/bus/operators/" + hydOp2 + "/status", ca, st("APPROVED")).andExpect(status().isOk());

        // suspend and reinstate stay with Super Admin
        postJson("/api/admin/bus/operators/" + hydOp + "/status", ca, st("SUSPENDED")).andExpect(status().isForbidden());
        postJson("/api/admin/bus/operators/" + hydOp + "/status", sa, st("SUSPENDED")).andExpect(status().isOk());
        postJson("/api/admin/bus/operators/" + hydOp + "/status", ca, st("APPROVED")).andExpect(status().isForbidden());
        postJson("/api/admin/bus/operators/" + hydOp + "/status", sa, st("APPROVED")).andExpect(status().isOk());

        // Support Admin cannot change status; Super Admin rejects unknown statuses
        postJson("/api/admin/bus/operators/" + vjaOp + "/status", login(TestAccounts.SUPPORT_ADMIN), st("APPROVED")).andExpect(status().isForbidden());
        postJson("/api/admin/bus/operators/" + vjaOp + "/status", sa, st("WHATEVER")).andExpect(status().isBadRequest());

        // base city: Super Admin only, with reason; then the City Admin sees it
        putJson("/api/admin/bus/operators/" + vjaOp + "/city", ca, Map.of("cityId", hyd, "reason", "x")).andExpect(status().isForbidden());
        putJson("/api/admin/bus/operators/" + vjaOp + "/city", sa, Map.of("cityId", hyd, "reason", " ")).andExpect(status().isBadRequest());
        putJson("/api/admin/bus/operators/" + vjaOp + "/city", sa, Map.of("cityId", hyd, "reason", "Head office moved"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.baseCityId").value(hyd));
        postJson("/api/admin/bus/operators/" + vjaOp + "/status", ca, st("APPROVED")).andExpect(status().isOk());

        // corporate accounts are not city data: City Admin cannot list them
        get("/api/admin/bus/corporate", ca).andExpect(status().isForbidden());
        get("/api/admin/bus/corporate", sa).andExpect(status().isOk());
    }

    @Test
    void superAdminCanTurnOffCityAdminApproval() throws Exception {
        Long hyd = cities.findByCodeIgnoreCase("HYD").orElseThrow().getId();
        long opId = register(newUser("9000009905"), "Switch Test Travels", hyd);
        String ca = login(TestAccounts.CITY_ADMIN_HYD);
        String sa = login(TestAccounts.SUPER_ADMIN);
        String key = "/api/admin/settings/bus.operator_approval.city_admin";

        get("/api/admin/bus/operators/approval-policy", ca).andExpect(status().isOk()).andExpect(jsonPath("$.cityAdminCanApprove").value(true));
        // only Super Admin may flip it, with a reason
        putJson(key, ca, Map.of("value", "false", "reason", "IT check")).andExpect(status().isForbidden());
        putJson(key, sa, Map.of("value", "false", "reason", "IT check")).andExpect(status().isOk());
        try {
            get("/api/admin/bus/operators/approval-policy", ca).andExpect(jsonPath("$.cityAdminCanApprove").value(false));
            postJson("/api/admin/bus/operators/" + opId + "/status", ca, st("APPROVED")).andExpect(status().isForbidden());
            postJson("/api/admin/bus/operators/" + opId + "/status", ca, st("REJECTED")).andExpect(status().isForbidden());
            get("/api/admin/bus/operators", ca).andExpect(status().isOk()); // the list stays visible
            postJson("/api/admin/bus/operators/" + opId + "/status", sa, st("APPROVED")).andExpect(status().isOk());
        } finally {
            putJson(key, sa, Map.of("value", "true", "reason", "IT reset")).andExpect(status().isOk());
        }
    }
}
