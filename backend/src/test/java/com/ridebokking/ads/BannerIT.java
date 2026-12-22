package com.ridebokking.ads;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Super Admin banner ads: create, schedule, city targeting, public home list, click count. */
class BannerIT extends IntegrationTestBase {

    @Autowired HomeBannerRepository banners;

    private Map<String, Object> banner(String title, Long cityId, Instant from, Instant to) {
        Map<String, Object> m = new HashMap<>();
        m.put("title", title);
        m.put("imageUrl", "https://cdn.example.com/" + title.replace(' ', '-') + ".jpg");
        m.put("linkUrl", "/bus/search");
        m.put("service", "BUS");
        m.put("cityId", cityId);
        m.put("validFrom", from.toString());
        m.put("validTo", to.toString());
        m.put("active", true);
        m.put("reason", "IT");
        return m;
    }

    /** One switch hides every ad at once and brings them back; the banners themselves do not change. */
    @Test
    void masterSwitchHidesAllAdsAndBringsThemBack() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        Instant now = Instant.now();
        long on = readLong(postJson("/api/admin/banners", sa, banner("IT Master on", null, now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.DAYS)))
                .andExpect(status().isOk()), "$.id");
        Map<String, Object> offBanner = banner("IT Master own off", null, now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.DAYS));
        offBanner.put("active", false);
        long off = readLong(postJson("/api/admin/banners", sa, offBanner).andExpect(status().isOk()), "$.id");
        String key = "/api/admin/settings/ads.banners_enabled";

        // Default ON
        get("/api/admin/settings?category=ADS", sa).andExpect(jsonPath("$[?(@.key=='ads.banners_enabled')].value", Matchers.contains("true")));
        get("/api/public/banners", null).andExpect(jsonPath("$[*].title", Matchers.hasItem("IT Master on")));
        long views = banners.findById(on).orElseThrow().getViewCount();

        // Only Super Admin
        putJson(key, login(TestAccounts.CITY_ADMIN_HYD), Map.of("value", "false", "reason", "IT")).andExpect(status().isForbidden());

        try {
            putJson(key, sa, Map.of("value", "false", "reason", "IT ads off")).andExpect(status().isOk());
            get("/api/public/banners", null).andExpect(status().isOk()).andExpect(jsonPath("$", Matchers.hasSize(0)));
            get("/api/public/banners?lat=17.40&lng=78.47", null).andExpect(jsonPath("$", Matchers.hasSize(0)));
            // Own flags unchanged, no views counted while off
            get("/api/admin/banners", sa)
                    .andExpect(jsonPath("$[?(@.id==" + on + ")].active", Matchers.contains(true)))
                    .andExpect(jsonPath("$[?(@.id==" + off + ")].active", Matchers.contains(false)))
                    .andExpect(jsonPath("$[?(@.id==" + on + ")].viewCount", Matchers.contains((int) views)));
        } finally {
            putJson(key, sa, Map.of("value", "true", "reason", "IT ads on")).andExpect(status().isOk());
        }
        get("/api/public/banners", null)
                .andExpect(jsonPath("$[*].title", Matchers.hasItem("IT Master on")))
                .andExpect(jsonPath("$[*].title", Matchers.not(Matchers.hasItem("IT Master own off"))));
    }

    @Test
    void superAdminSchedulesBannersAndHomeShowsLiveOnes() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        Instant now = Instant.now();
        java.util.List<Object> ids = read(get("/api/public/cities", null), "$[?(@.name=='Hyderabad')].id");
        Long hyd = ((Number) ids.get(0)).longValue();

        long live = readLong(postJson("/api/admin/banners", sa, banner("IT Live all", null, now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.DAYS)))
                .andExpect(status().isOk()), "$.id");
        long city = readLong(postJson("/api/admin/banners", sa, banner("IT Live hyd", hyd, now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.DAYS)))
                .andExpect(status().isOk()), "$.id");
        postJson("/api/admin/banners", sa, banner("IT Later", null, now.plus(2, ChronoUnit.DAYS), now.plus(3, ChronoUnit.DAYS))).andExpect(status().isOk());

        // Validation
        Map<String, Object> bad = banner("IT Bad", null, now, now.plus(1, ChronoUnit.DAYS));
        bad.put("imageUrl", "javascript:alert(1)");
        postJson("/api/admin/banners", sa, bad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_IMAGE_URL"));
        Map<String, Object> badDates = banner("IT Dates", null, now, now.minus(1, ChronoUnit.DAYS));
        postJson("/api/admin/banners", sa, badDates).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DATES"));
        Map<String, Object> badLink = banner("IT Link", null, now, now.plus(1, ChronoUnit.DAYS));
        badLink.put("linkUrl", "javascript:alert(1)");
        postJson("/api/admin/banners", sa, badLink).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_LINK"));

        // Only Super Admin
        get("/api/admin/banners", login(TestAccounts.CITY_ADMIN_HYD)).andExpect(status().isForbidden());
        postJson("/api/admin/banners", login(TestAccounts.CUSTOMER_3), banner("IT x", null, now, now.plus(1, ChronoUnit.DAYS))).andExpect(status().isForbidden());

        // Public list: live ones only; near Hyderabad both, far away only the all-cities one
        get("/api/public/banners", null).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", Matchers.hasItems("IT Live all", "IT Live hyd")))
                .andExpect(jsonPath("$[*].title", Matchers.not(Matchers.hasItem("IT Later"))));
        get("/api/public/banners?lat=17.40&lng=78.47", null).andExpect(jsonPath("$[*].title", Matchers.hasItem("IT Live hyd")));
        get("/api/public/banners?lat=28.61&lng=77.20", null)
                .andExpect(jsonPath("$[*].title", Matchers.hasItem("IT Live all")))
                .andExpect(jsonPath("$[*].title", Matchers.not(Matchers.hasItem("IT Live hyd"))));

        // Switch off -> gone from home
        Map<String, Object> off = banner("IT Live hyd", hyd, now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.DAYS));
        off.put("active", false);
        putJson("/api/admin/banners/" + city, sa, off).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        get("/api/public/banners", null).andExpect(jsonPath("$[*].title", Matchers.not(Matchers.hasItem("IT Live hyd"))));

        // Card words, phone-call link and an uploaded photo address are accepted
        Map<String, Object> call = banner("IT Call", null, now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.DAYS));
        call.put("linkUrl", "tel:+919876543210");
        call.put("imageUrl", "/api/public/ad-images/0123456789abcdef0123456789abcdef.jpg");
        call.put("subtitle", "Open 24 hours");
        call.put("buttonLabel", "Call now");
        postJson("/api/admin/banners", sa, call).andExpect(status().isOk());
        get("/api/public/banners", null).andExpect(jsonPath("$[?(@.title=='IT Call')].buttonLabel", Matchers.contains("Call now")))
                .andExpect(jsonPath("$[?(@.title=='IT Call')].subtitle", Matchers.contains("Open 24 hours")));

        // Taps are counted (no sign-in needed)
        postJson("/api/public/banners/" + live + "/click", null, null).andExpect(status().isNoContent());
        postJson("/api/public/banners/" + live + "/click", null, null).andExpect(status().isNoContent());
        get("/api/admin/banners", sa).andExpect(jsonPath("$[?(@.id==" + live + ")].clickCount", Matchers.contains(2)));
    }
}
