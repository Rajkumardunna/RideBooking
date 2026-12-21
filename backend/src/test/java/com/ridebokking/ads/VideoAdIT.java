package com.ridebokking.ads;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** Video ads: MP4 upload limits from Admin settings, YouTube links, on/off switches, plan rule, Range requests. */
class VideoAdIT extends IntegrationTestBase {

    private void setting(String sa, String key, String value) throws Exception {
        putJson("/api/admin/settings/" + key, sa, Map.of("value", value, "reason", "IT")).andExpect(status().isOk());
    }

    @AfterEach
    void reset() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        setting(sa, "ads.video_enabled", "true");
        setting(sa, "ads.video_upload_enabled", "true");
        setting(sa, "ads.video_youtube_enabled", "true");
        setting(sa, "ads.video_max_mb", "2");
        setting(sa, "ads.video_max_seconds", "15");
        setting(sa, "ads.upi_id", "-");
    }

    private ResultActions upload(String token, byte[] data) throws Exception {
        var b = multipart("/api/ads/videos").file(new MockMultipartFile("file", "ad.mp4", "video/mp4", data));
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mvc.perform(b);
    }

    private Map<String, Object> banner(String title, String video) {
        Instant now = Instant.now();
        Map<String, Object> m = new HashMap<>();
        m.put("title", title);
        m.put("imageUrl", "https://cdn.example.com/v.jpg");
        m.put("videoUrl", video);
        m.put("service", "ALL");
        m.put("validFrom", now.minus(1, ChronoUnit.HOURS).toString());
        m.put("validTo", now.plus(1, ChronoUnit.DAYS).toString());
        m.put("active", true);
        m.put("reason", "IT");
        return m;
    }

    @Test
    void uploadLimitsComeFromAdminSettingsAndVideoIsServedInParts() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        String cust = login(TestAccounts.CUSTOMER_3);
        get("/api/public/ad-plans", null).andExpect(jsonPath("$.video.enabled").value(true))
                .andExpect(jsonPath("$.video.maxMb").value(2)).andExpect(jsonPath("$.video.maxSeconds").value(15))
                .andExpect(jsonPath("$.plans[?(@.name=='Weekly')].videoAllowed", Matchers.contains(true)));

        byte[] ok = AdVideosTest.mp4(10, 4000, false);
        String url = read(upload(cust, ok).andExpect(status().isOk()), "$.url");
        assertThat(url).matches("/api/public/ad-videos/[a-f0-9]{32}\\.mp4");
        get(url, null).andExpect(status().isOk()).andExpect(content().contentType("video/mp4"))
                .andExpect(header().string("Cache-Control", Matchers.containsString("max-age=604800")));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).header("Range", "bytes=0-99"))
                .andExpect(status().isPartialContent()).andExpect(header().string("Content-Range", "bytes 0-99/" + ok.length));

        upload(cust, AdVideosTest.mp4(20, 0, false)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VIDEO_TOO_LONG"));
        upload(cust, "not a video at all".getBytes()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE_TYPE_NOT_ALLOWED"));
        upload(null, ok).andExpect(status().isUnauthorized());
        // Super Admin changes the limits: 1 MB, 5 seconds
        setting(sa, "ads.video_max_mb", "1");
        setting(sa, "ads.video_max_seconds", "5");
        putJson("/api/admin/settings/ads.video_max_mb", sa, Map.of("value", "50", "reason", "IT")).andExpect(status().isBadRequest());
        putJson("/api/admin/settings/ads.video_max_seconds", sa, Map.of("value", "1", "reason", "IT")).andExpect(status().isBadRequest());
        upload(cust, AdVideosTest.mp4(4, 1_100_000, false)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
        upload(cust, ok).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VIDEO_TOO_LONG"));
        upload(cust, AdVideosTest.mp4(4, 0, false)).andExpect(status().isOk());
        setting(sa, "ads.video_upload_enabled", "false");
        upload(cust, AdVideosTest.mp4(4, 0, false)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VIDEO_UPLOAD_OFF"));
    }

    @Test
    void bannerVideoShowsOnHomeAndSwitchesHideIt() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        String file = read(upload(sa, AdVideosTest.mp4(8, 0, false)).andExpect(status().isOk()), "$.url");
        postJson("/api/admin/banners", sa, banner("IT Video file", file)).andExpect(status().isOk()).andExpect(jsonPath("$.videoUrl").value(file));
        postJson("/api/admin/banners", sa, banner("IT Video yt", "https://youtu.be/dQw4w9WgXcQ?si=x")).andExpect(status().isOk())
                .andExpect(jsonPath("$.videoUrl").value("https://www.youtube.com/watch?v=dQw4w9WgXcQ"));
        postJson("/api/admin/banners", sa, banner("IT Video bad", "https://vimeo.com/123")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_VIDEO"));

        get("/api/public/banners", null)
                .andExpect(jsonPath("$[?(@.title=='IT Video file')].videoType", Matchers.contains("FILE")))
                .andExpect(jsonPath("$[?(@.title=='IT Video file')].videoUrl", Matchers.contains(file)))
                .andExpect(jsonPath("$[?(@.title=='IT Video yt')].videoType", Matchers.contains("YOUTUBE")))
                .andExpect(jsonPath("$[?(@.title=='IT Video yt')].youtubeId", Matchers.contains("dQw4w9WgXcQ")));

        // Upload switch off: uploaded videos stop playing (photo only), YouTube still plays
        setting(sa, "ads.video_upload_enabled", "false");
        get("/api/public/banners", null)
                .andExpect(jsonPath("$[?(@.title=='IT Video file')].videoUrl").isEmpty())
                .andExpect(jsonPath("$[?(@.title=='IT Video yt')].youtubeId", Matchers.contains("dQw4w9WgXcQ")));
        // All video off
        setting(sa, "ads.video_enabled", "false");
        get("/api/public/banners", null).andExpect(jsonPath("$[?(@.title=='IT Video yt')].videoType").isEmpty())
                .andExpect(jsonPath("$[?(@.title=='IT Video yt')].imageUrl", Matchers.contains("https://cdn.example.com/v.jpg")));

        // Removing the video
        long id = readLong(postJson("/api/admin/banners", sa, banner("IT Video remove", "https://youtu.be/dQw4w9WgXcQ")), "$.id");
        Map<String, Object> clear = banner("IT Video remove", "");
        putJson("/api/admin/banners/" + id, sa, clear).andExpect(status().isOk()).andExpect(jsonPath("$.videoUrl").doesNotExist());
    }

    @Test
    void advertiserVideoFollowsPlanRuleAndGoesOnTheBanner() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        String cust = login(TestAccounts.CUSTOMER_FEMALE);
        setting(sa, "ads.upi_id", "owner@ybl");
        long photoOnly = readLong(postJson("/api/admin/ad-plans", sa, Map.of("name", "IT Photo only", "days", 7, "price", 99, "active", true, "videoAllowed", false, "reason", "IT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.videoAllowed").value(false)), "$.id");
        long withVideo = readLong(postJson("/api/admin/ad-plans", sa, Map.of("name", "IT With video", "days", 7, "price", 199, "active", true, "reason", "IT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.videoAllowed").value(true)), "$.id");

        Map<String, Object> ad = new HashMap<>();
        ad.put("businessName", "IT Video Shop");
        ad.put("contactPhone", "9876543210");
        ad.put("title", "IT Video Shop ad");
        ad.put("imageUrl", "https://cdn.example.com/shop.jpg");
        ad.put("linkType", "CALL");
        ad.put("linkValue", "9876543210");
        ad.put("startDate", LocalDate.now(ZoneId.of("Asia/Kolkata")).toString());
        ad.put("videoUrl", "https://youtu.be/dQw4w9WgXcQ");
        ad.put("planId", photoOnly);
        postJson("/api/ads", cust, ad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VIDEO_NOT_IN_PLAN"));
        ad.put("planId", withVideo);
        setting(sa, "ads.video_youtube_enabled", "false");
        postJson("/api/ads", cust, ad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VIDEO_YOUTUBE_OFF"));
        setting(sa, "ads.video_youtube_enabled", "true");
        long id = readLong(postJson("/api/ads", cust, ad).andExpect(status().isOk())
                .andExpect(jsonPath("$.videoType").value("YOUTUBE")), "$.id");

        postJson("/api/ads/" + id + "/paid", cust, null).andExpect(status().isOk());
        postJson("/api/admin/ad-requests/" + id + "/confirm-payment", sa, null).andExpect(status().isOk());
        postJson("/api/admin/ad-requests/" + id + "/approve", sa, null).andExpect(status().isOk());
        get("/api/public/banners", null).andExpect(jsonPath("$[?(@.title=='IT Video Shop ad')].youtubeId", Matchers.contains("dQw4w9WgXcQ")));

        // First edit after approval goes live at once: video removed
        Map<String, Object> edit = new HashMap<>(ad);
        edit.put("videoUrl", "");
        putJson("/api/ads/" + id, cust, edit).andExpect(status().isOk()).andExpect(jsonPath("$.videoUrl").doesNotExist());
        get("/api/public/banners", null).andExpect(jsonPath("$[?(@.title=='IT Video Shop ad')].videoType").isEmpty());
        // Second edit waits for Admin: the new video is in the waiting version
        edit.put("videoUrl", "https://www.youtube.com/shorts/dQw4w9WgXcQ");
        putJson("/api/ads/" + id, cust, edit).andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingEdit.videoUrl").value("https://www.youtube.com/watch?v=dQw4w9WgXcQ"));
        postJson("/api/admin/ad-requests/" + id + "/approve-edit", sa, null).andExpect(status().isOk());
        get("/api/public/banners", null).andExpect(jsonPath("$[?(@.title=='IT Video Shop ad')].videoType", Matchers.contains("YOUTUBE")));
    }
}
