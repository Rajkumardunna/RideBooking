package com.ridebokking.ride;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import org.junit.jupiter.api.Test;

/** LocalRide / FriendlyRide admin reports: roles, JSON and CSV. */
class RideReportsIT extends IntegrationTestBase {

    @Test
    void reportsAreForSuperAndCityAdminOnly() throws Exception {
        for (String kind : new String[]{"localride", "friendlyride"}) {
            get("/api/admin/reports/" + kind, login(TestAccounts.SUPER_ADMIN)).andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
            get("/api/admin/reports/" + kind, login(TestAccounts.CITY_ADMIN_HYD)).andExpect(status().isOk());
            get("/api/admin/reports/" + kind, login(TestAccounts.SUPPORT_ADMIN)).andExpect(status().isForbidden());
            get("/api/admin/reports/" + kind, login(TestAccounts.CUSTOMER_MALE)).andExpect(status().isForbidden());
        }
    }

    @Test
    void csvDownloadHasHeaderAndRangeIsChecked() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        String body = get("/api/admin/reports/localride?format=csv", sa).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).startsWith("day,vehicle_type,requested,completed,cancelled,no_driver,revenue,cancellation_fees");
        String fr = get("/api/admin/reports/friendlyride?format=csv", sa).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(fr).startsWith("day,trips,completed,cancelled,seats_offered,seats_booked");
        get("/api/admin/reports/localride?from=2026-12-10&to=2026-12-01", sa).andExpect(status().isBadRequest());
        get("/api/admin/reports/localride?from=2024-01-01&to=2026-12-01", sa).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("RANGE_TOO_LONG"));
    }
}
