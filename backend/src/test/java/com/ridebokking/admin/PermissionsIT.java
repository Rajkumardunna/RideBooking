package com.ridebokking.admin;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PermissionsIT extends IntegrationTestBase {

    @Test
    void anonymousAndCustomerCannotUseAdminApis() throws Exception {
        get("/api/admin/users", null).andExpect(status().isUnauthorized());
        String customer = login(TestAccounts.CUSTOMER_MALE);
        get("/api/admin/users", customer).andExpect(status().isForbidden());
        get("/api/admin/settings", customer).andExpect(status().isForbidden());
    }

    @Test
    void onlySuperAdminChangesSettingsWithReasonAndAudit() throws Exception {
        String support = login(TestAccounts.SUPPORT_ADMIN);
        putJson("/api/admin/settings/payment.timeout.minutes", support, Map.of("value", "20", "reason", "x"))
                .andExpect(status().isForbidden());

        String admin = login(TestAccounts.SUPER_ADMIN);
        putJson("/api/admin/settings/payment.timeout.minutes", admin, Map.of("value", "abc", "reason", "bad type"))
                .andExpect(status().isBadRequest());
        putJson("/api/admin/settings/payment.timeout.minutes", admin, Map.of("value", "20", "reason", "Longer bank delays"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.value").value("20"));
        get("/api/admin/audit-logs?entityType=SETTING&entityId=payment.timeout.minutes", admin)
                .andExpect(jsonPath("$.content[0].oldValue").value("15"))
                .andExpect(jsonPath("$.content[0].newValue").value("20"))
                .andExpect(jsonPath("$.content[0].reason").value("Longer bank delays"));
        putJson("/api/admin/settings/payment.timeout.minutes", admin, Map.of("value", "15", "reason", "restore")).andExpect(status().isOk());
    }

    @Test
    void cityAdminSeesOnlyAssignedCity() throws Exception {
        String cityAdmin = login(TestAccounts.CITY_ADMIN_HYD);
        get("/api/admin/cities", cityAdmin).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].code").value("HYD"));
        // Cannot read another city's service areas
        String admin = login(TestAccounts.SUPER_ADMIN);
        var all = get("/api/admin/cities", admin).andExpect(status().isOk());
        java.util.List<Map<String, Object>> cities = read(all, "$");
        Number vja = (Number) cities.stream().filter(c -> "VJA".equals(c.get("code"))).findFirst().orElseThrow().get("id");
        get("/api/admin/service-areas?cityId=" + vja, cityAdmin).andExpect(status().isForbidden());
    }

    @Test
    void driverAndOperatorRolesCannotBeGivenDirectly() throws Exception {
        String admin = login(TestAccounts.SUPER_ADMIN);
        var u = get("/api/admin/users?q=" + TestAccounts.CUSTOMER_3, admin).andExpect(status().isOk());
        long id = readLong(u, "$.content[0].user.id");
        putJson("/api/admin/users/" + id + "/roles", admin, Map.of("roles", java.util.List.of("CUSTOMER", "DRIVER"), "reason", "x"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ROLE_NEEDS_APPROVAL_FLOW"));
    }
}
