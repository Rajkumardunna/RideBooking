package com.ridebokking.appconfig;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Splash branding text and animation settings: defaults, Super Admin overrides with audit, validation, access. */
class BrandingConfigIT extends IntegrationTestBase {

    private void set(String key, String value) throws Exception {
        putJson("/api/admin/settings/" + key, login(TestAccounts.SUPER_ADMIN), Map.of("value", value, "reason", "branding test"))
                .andExpect(status().isOk());
    }

    @AfterEach
    void reset() throws Exception {
        set("branding.tagline.te", "-");
        set("branding.journey_tagline", "-");
        set("splash.animation.vehicles", "CAR,BUS,BIKE,AUTO");
        set("splash.text.morning.line", "-");
        set("splash.text.night.greeting", "-");
        set("splash.text.blessings", "-");
    }

    @Test
    void splashWordsPerTimeOfDayAndBlessingsComeFromSuperAdmin() throws Exception {
        get("/api/public/app-config", null).andExpect(jsonPath("$.splash.text").isEmpty());
        set("splash.text.morning.line", "Every journey has a purpose.");
        set("splash.text.night.greeting", "Good night!");
        set("splash.text.blessings", " Travel safe |  | God bless your journey ");
        get("/api/public/app-config", null)
                .andExpect(jsonPath("$.splash.text.morning.line").value("Every journey has a purpose."))
                .andExpect(jsonPath("$.splash.text.morning.greeting").doesNotExist())
                .andExpect(jsonPath("$.splash.text.night.greeting").value("Good night!"))
                .andExpect(jsonPath("$.splash.text.afternoon").doesNotExist())
                .andExpect(jsonPath("$.splash.text.blessings.length()").value(2))
                .andExpect(jsonPath("$.splash.text.blessings[1]").value("God bless your journey"));
        String t = login(TestAccounts.SUPER_ADMIN);
        putJson("/api/admin/settings/splash.text.evening.line", t, Map.of("value", "<b>x</b>", "reason", "x")).andExpect(status().isBadRequest());
        putJson("/api/admin/settings/splash.text.blessings", t, Map.of("value", " | ", "reason", "x")).andExpect(status().isBadRequest());
        putJson("/api/admin/settings/splash.text.blessings", t, Map.of("value", "a | " + "x".repeat(121), "reason", "x")).andExpect(status().isBadRequest());
        putJson("/api/admin/settings/splash.text.morning.greeting", login(TestAccounts.CITY_ADMIN_HYD), Map.of("value", "Hi", "reason", "x"))
                .andExpect(status().isForbidden());
    }

    @Test
    void defaultsLeaveTextToTheAppsTranslations() throws Exception {
        get("/api/public/app-config", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.appName").value("RideBooking"))
                .andExpect(jsonPath("$.branding.services[0].name").value("BookTheBus"))
                .andExpect(jsonPath("$.branding.services[1].name").value("FriendlyRide"))
                .andExpect(jsonPath("$.branding.services[2].name").value("LocalRide"))
                .andExpect(jsonPath("$.branding.text").isEmpty())
                .andExpect(jsonPath("$.branding.showDevotional").value(true))
                .andExpect(jsonPath("$.splash.enabled").value(true))
                .andExpect(jsonPath("$.splash.durationMs").value(2600))
                .andExpect(jsonPath("$.splash.vehicles[0]").value("CAR"))
                .andExpect(jsonPath("$.splash.vehicles[3]").value("AUTO"))
                .andExpect(jsonPath("$.splash.routeStyle").value("DASHED"))
                .andExpect(jsonPath("$.splash.reducedMotion").value("STATIC"));
    }

    @Test
    void superAdminOverridesAreSentPerLanguage() throws Exception {
        set("branding.tagline.te", "ప్రతి ప్రయాణానికి ఒక ఉద్దేశం ఉంది.");
        set("branding.journey_tagline", "YOUR JOURNEY. OUR CARE.");
        set("splash.animation.vehicles", "BUS,AUTO");
        get("/api/public/app-config", null)
                .andExpect(jsonPath("$.branding.text.tagline.te").value("ప్రతి ప్రయాణానికి ఒక ఉద్దేశం ఉంది."))
                .andExpect(jsonPath("$.branding.text.journeyTagline['*']").value("YOUR JOURNEY. OUR CARE."))
                .andExpect(jsonPath("$.splash.vehicles.length()").value(2));
        get("/api/admin/audit-logs?entityType=SETTING&entityId=branding.tagline.te", login(TestAccounts.SUPER_ADMIN))
                .andExpect(jsonPath("$.content[0].action").value("SETTING_UPDATED"));
    }

    @Test
    void badValuesAreRefused() throws Exception {
        String t = login(TestAccounts.SUPER_ADMIN);
        putJson("/api/admin/settings/splash.animation.vehicles", t, Map.of("value", "CAR,PLANE", "reason", "x")).andExpect(status().isBadRequest());
        putJson("/api/admin/settings/splash.animation.duration_ms", t, Map.of("value", "60000", "reason", "x")).andExpect(status().isBadRequest());
        putJson("/api/admin/settings/branding.tagline", t, Map.of("value", "<script>x</script>", "reason", "x"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_BRANDING_TEXT"));
        putJson("/api/admin/settings/branding.app_name", t, Map.of("value", "-", "reason", "x")).andExpect(status().isBadRequest());
    }

    @Test
    void onlySuperAdminChangesBranding() throws Exception {
        putJson("/api/admin/settings/branding.tagline", login(TestAccounts.CITY_ADMIN_HYD), Map.of("value", "Hello", "reason", "x"))
                .andExpect(status().isForbidden());
        putJson("/api/admin/settings/branding.tagline", login(TestAccounts.SUPPORT_ADMIN), Map.of("value", "Hello", "reason", "x"))
                .andExpect(status().isForbidden());
        putJson("/api/admin/settings/branding.tagline", login(TestAccounts.CUSTOMER_MALE), Map.of("value", "Hello", "reason", "x"))
                .andExpect(status().isForbidden());
    }
}
