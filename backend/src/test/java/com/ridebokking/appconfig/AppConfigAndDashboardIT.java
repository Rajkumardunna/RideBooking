package com.ridebokking.appconfig;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AppConfigAndDashboardIT extends IntegrationTestBase {

    @Test
    void appConfigIsPublicAndComplete() throws Exception {
        get("/api/public/app-config", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.appName").value("RideBokking"))
                .andExpect(jsonPath("$.busBrand").value("BookTheBus"))
                .andExpect(jsonPath("$.developerCredit").value("Developed by Rajkumardunna"))
                .andExpect(jsonPath("$.environment").value("TESTING"))
                .andExpect(jsonPath("$.defaultLanguage").value("en"))
                .andExpect(jsonPath("$.languages.length()").value(greaterThanOrEqualTo(3)))
                .andExpect(jsonPath("$.theme.approvedAccents.length()").value(5))
                .andExpect(jsonPath("$.everlastingLoveIntro.enabled").value(true))
                .andExpect(jsonPath("$.everlastingLoveIntro.frequency").value("ONCE_PER_DAY"))
                .andExpect(jsonPath("$.paymentSandbox").value(true))
                .andExpect(jsonPath("$.walletEnabled").value(false))
                .andExpect(jsonPath("$.paymentMethods[?(@ == 'UPI')]").exists())
                .andExpect(jsonPath("$.emergencyNumber").value("112"));
    }

    @Test
    void appConfigFollowsAdminSettings() throws Exception {
        String admin = login(TestAccounts.SUPER_ADMIN);
        putJson("/api/admin/settings/app.intro.everlasting_love.enabled", admin, Map.of("value", "false", "reason", "Festival week"))
                .andExpect(status().isOk());
        get("/api/public/app-config", null).andExpect(jsonPath("$.everlastingLoveIntro.enabled").value(false));
        putJson("/api/admin/settings/app.intro.everlasting_love.enabled", admin, Map.of("value", "true", "reason", "restore"))
                .andExpect(status().isOk());
    }

    @Test
    void dashboardSummaryForSuperAdminAndCityAdmin() throws Exception {
        // make sure at least one ticket exists
        postJson("/api/support/tickets", login(TestAccounts.CUSTOMER_3), Map.of("category", "OTHER", "subject", "Hi", "description", "Question"))
                .andExpect(status().isOk());
        get("/api/admin/dashboard/summary", login(TestAccounts.SUPER_ADMIN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.cityScoped").value(false))
                .andExpect(jsonPath("$.usersTotal").value(greaterThanOrEqualTo(14)))
                .andExpect(jsonPath("$.openTickets").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.revenue.grossAmount").exists())
                .andExpect(jsonPath("$.notAvailable").isArray());
        get("/api/admin/dashboard/summary", login(TestAccounts.CITY_ADMIN_HYD)).andExpect(status().isOk())
                .andExpect(jsonPath("$.cityScoped").value(true))
                // hidden numbers are left out of the JSON (null fields are not sent)
                .andExpect(jsonPath("$.usersTotal").doesNotExist())
                .andExpect(jsonPath("$.revenue").doesNotExist())
                .andExpect(jsonPath("$.openSos").doesNotExist());
        get("/api/admin/dashboard/summary", login(TestAccounts.CUSTOMER_MALE)).andExpect(status().isForbidden());
    }
}
