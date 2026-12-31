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
                .andExpect(jsonPath("$.appName").value("RideBooking"))
                .andExpect(jsonPath("$.busBrand").value("BookTheBus"))
                .andExpect(jsonPath("$.developerCredit").value("Developed by isA617"))
                .andExpect(jsonPath("$.environment").value("TESTING"))
                .andExpect(jsonPath("$.defaultLanguage").value("en"))
                .andExpect(jsonPath("$.languages.length()").value(greaterThanOrEqualTo(3)))
                .andExpect(jsonPath("$.theme.approvedAccents.length()").value(5))
                .andExpect(jsonPath("$.everlastingLoveIntro.enabled").value(true))
                .andExpect(jsonPath("$.everlastingLoveIntro.frequency").value("ONCE_PER_DAY"))
                .andExpect(jsonPath("$.paymentSandbox").value(true))
                .andExpect(jsonPath("$.walletEnabled").value(false))
                .andExpect(jsonPath("$.paymentMethods[?(@ == 'UPI')]").exists())
                .andExpect(jsonPath("$.emergencyNumber").value("112"))
                // no portal addresses configured: no guessed links
                .andExpect(jsonPath("$.portals").doesNotExist());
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
    void developerCreditIsChangedAndHiddenBySuperAdminOnly() throws Exception {
        String admin = login(TestAccounts.SUPER_ADMIN);
        String text = "/api/admin/settings/branding.developer_credit", on = text + ".enabled";
        try {
            putJson(text, admin, Map.of("value", "Made by Nissy, Pothavaram", "reason", "New line")).andExpect(status().isOk());
            get("/api/public/app-config", null).andExpect(jsonPath("$.developerCredit").value("Made by Nissy, Pothavaram"));
            putJson(on, admin, Map.of("value", "false", "reason", "Hide it")).andExpect(status().isOk());
            get("/api/public/app-config", null).andExpect(jsonPath("$.developerCredit").value(""));
            for (String bad : new String[]{"", "-", "<b>x</b>", "x".repeat(121)}) {
                putJson(text, admin, Map.of("value", bad, "reason", "Bad value")).andExpect(status().isBadRequest());
            }
            putJson(text, login(TestAccounts.SUPPORT_ADMIN), Map.of("value", "Other", "reason", "Not allowed")).andExpect(status().isForbidden());
        } finally {
            putJson(text, admin, Map.of("value", "Developed by isA617", "reason", "restore")).andExpect(status().isOk());
            putJson(on, admin, Map.of("value", "true", "reason", "restore")).andExpect(status().isOk());
        }
    }

    @Test
    void websiteCompanyDetailsAndRefundTiersArePublic() throws Exception {
        // nothing set yet: the website shows placeholders; refund days has a default
        get("/api/public/app-config", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.company.legalName").doesNotExist())
                .andExpect(jsonPath("$.company.refundDays").value("5-7"));
        String admin = login(TestAccounts.SUPER_ADMIN);
        putJson("/api/admin/settings/company.legal_name", admin, Map.of("value", "RideBooking Test Pvt Ltd", "reason", "Website pages"))
                .andExpect(status().isOk());
        get("/api/public/app-config", null).andExpect(jsonPath("$.company.legalName").value("RideBooking Test Pvt Ltd"));
        get("/api/public/bus/cancellation-rules", null).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].hoursBeforeMin").value(48))
                .andExpect(jsonPath("$[0].refundPercent").value(90));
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

    @Test
    void updateNoticeFollowsSuperAdminReleaseSettings() throws Exception {
        String admin = login(TestAccounts.SUPER_ADMIN);
        get("/api/public/app-config", null).andExpect(jsonPath("$.latestRelease.version").exists())
                .andExpect(jsonPath("$.latestRelease.channel").value("TESTING"));
        // bad values are refused, so apps never get a broken link or checksum
        putJson("/api/admin/settings/app.apk_url", admin, Map.of("value", "javascript:alert(1)", "reason", "IT"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_URL"));
        putJson("/api/admin/settings/app.apk_sha256", admin, Map.of("value", "abc", "reason", "IT"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_CHECKSUM"));
        putJson("/api/admin/settings/app.latest_version", admin, Map.of("value", "v2", "reason", "IT"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_VERSION"));
        // only Super Admin may publish a release
        putJson("/api/admin/settings/app.latest_version", login(TestAccounts.CITY_ADMIN_HYD), Map.of("value", "0.2.0", "reason", "IT"))
                .andExpect(status().isForbidden());
        putJson("/api/admin/settings/app.min_build", admin, Map.of("value", "-3", "reason", "IT"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_BUILD"));
        get("/api/public/app-config", null).andExpect(jsonPath("$.latestRelease.minBuild").value(0));
        String sha = "a".repeat(64);
        try {
            putJson("/api/admin/settings/app.latest_version", admin, Map.of("value", "0.2.0", "reason", "IT")).andExpect(status().isOk());
            putJson("/api/admin/settings/app.latest_build", admin, Map.of("value", "2", "reason", "IT")).andExpect(status().isOk());
            putJson("/api/admin/settings/app.min_build", admin, Map.of("value", "2", "reason", "IT")).andExpect(status().isOk());
            putJson("/api/admin/settings/app.release_notes", admin, Map.of("value", "Faster search", "reason", "IT")).andExpect(status().isOk());
            putJson("/api/admin/settings/app.apk_url", admin, Map.of("value", "https://example.org/rb.apk", "reason", "IT")).andExpect(status().isOk());
            putJson("/api/admin/settings/app.apk_sha256", admin, Map.of("value", sha, "reason", "IT")).andExpect(status().isOk());
            get("/api/public/app-config", null)
                    .andExpect(jsonPath("$.latestRelease.version").value("0.2.0"))
                    .andExpect(jsonPath("$.latestRelease.build").value(2))
                    .andExpect(jsonPath("$.latestRelease.minBuild").value(2))
                    .andExpect(jsonPath("$.latestRelease.releaseNotes").value("Faster search"))
                    .andExpect(jsonPath("$.latestRelease.apkUrl").value("https://example.org/rb.apk"))
                    .andExpect(jsonPath("$.latestRelease.sha256").value(sha));
        } finally {
            for (var e : Map.of("app.latest_version", "0.1.0", "app.latest_build", "1", "app.min_build", "0", "app.release_notes", "-",
                    "app.apk_url", "-", "app.apk_sha256", "-").entrySet()) {
                putJson("/api/admin/settings/" + e.getKey(), admin, Map.of("value", e.getValue(), "reason", "IT restore")).andExpect(status().isOk());
            }
        }
        get("/api/public/app-config", null).andExpect(jsonPath("$.latestRelease.apkUrl").doesNotExist())
                .andExpect(jsonPath("$.latestRelease.releaseNotes").doesNotExist());
    }

    @org.springframework.beans.factory.annotation.Autowired
    private ReleaseFeed releaseFeed;

    @Test
    void updateNoticeFollowsTheNewestPublishedBuildByItself() throws Exception {
        String admin = login(TestAccounts.SUPER_ADMIN);
        putJson("/api/admin/settings/app.release_feed.url", admin, Map.of("value", "http://example.org/latest.json", "reason", "IT"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_URL"));
        putJson("/api/admin/settings/app.release_feed.minutes", admin, Map.of("value", "0", "reason", "IT")).andExpect(status().isBadRequest());
        // .invalid never resolves, so the background check cannot change the answer given below
        String url = "https://feed.invalid/latest.json", sha = "b".repeat(64);
        try {
            putJson("/api/admin/settings/app.release_feed.url", admin, Map.of("value", url, "reason", "IT")).andExpect(status().isOk());
            releaseFeed.accept(url, 200, ("{\"version\":\"0.3.0\",\"build\":57,\"apkUrl\":\"https://example.org/RideBooking.apk\",\"sha256\":\"" + sha
                    + "\",\"releaseNotes\":\"\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            // off by default: the typed values are used
            get("/api/public/app-config", null).andExpect(jsonPath("$.latestRelease.build").value(1));
            putJson("/api/admin/settings/app.release_feed.enabled", admin, Map.of("value", "true", "reason", "IT")).andExpect(status().isOk());
            get("/api/public/app-config", null)
                    .andExpect(jsonPath("$.latestRelease.version").value("0.3.0"))
                    .andExpect(jsonPath("$.latestRelease.build").value(57))
                    .andExpect(jsonPath("$.latestRelease.minBuild").value(0))
                    .andExpect(jsonPath("$.latestRelease.apkUrl").value("https://example.org/RideBooking.apk"))
                    .andExpect(jsonPath("$.latestRelease.sha256").value(sha));
            // a higher build typed by the Super Admin wins
            putJson("/api/admin/settings/app.latest_build", admin, Map.of("value", "60", "reason", "IT")).andExpect(status().isOk());
            get("/api/public/app-config", null).andExpect(jsonPath("$.latestRelease.build").value(60))
                    .andExpect(jsonPath("$.latestRelease.apkUrl").doesNotExist());
        } finally {
            for (var e : Map.of("app.release_feed.enabled", "false", "app.release_feed.url", "-", "app.latest_build", "1").entrySet()) {
                putJson("/api/admin/settings/" + e.getKey(), admin, Map.of("value", e.getValue(), "reason", "IT restore")).andExpect(status().isOk());
            }
        }
    }
}
