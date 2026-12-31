package com.ridebokking.appconfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ridebokking.common.settings.SettingsService;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReleaseFeedTest {
    private static final String URL = "https://example.org/latest.json";
    private static final String SHA = "A".repeat(64);
    private final Map<String, String> values = new HashMap<>();
    private final ReleaseFeed feed = new ReleaseFeed(new SettingsService(null, null) {
        @Override
        public String getString(String key, String defaultValue) { return values.getOrDefault(key, defaultValue); }
    });

    @BeforeEach
    void on() { use(true, URL); }

    private void use(boolean enabled, String url) {
        values.put("app.release_feed.enabled", String.valueOf(enabled));
        values.put("app.release_feed.url", url);
    }

    private static byte[] body(String version, String build, String apk, String sha, String notes) {
        return ("{\"version\":\"" + version + "\",\"build\":" + build + ",\"apkUrl\":\"" + apk + "\",\"sha256\":\"" + sha
                + "\",\"releaseNotes\":\"" + notes + "\"}").getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void givesTheNewestPublishedBuild() {
        assertTrue(feed.current().isEmpty());
        feed.accept(URL, 200, body("0.3.0", "57", "https://example.org/RideBooking.apk", SHA, ""));
        var r = feed.current().orElseThrow();
        assertEquals("0.3.0", r.version());
        assertEquals(57, r.build());
        assertEquals("https://example.org/RideBooking.apk", r.apkUrl());
        assertEquals("a".repeat(64), r.sha256());
        assertNull(r.notes());
        feed.accept(URL, 200, body("0.3.1", "58", "https://example.org/RideBooking.apk", SHA, "Faster search"));
        assertEquals("Faster search", feed.current().orElseThrow().notes());
    }

    @Test
    void keepsTheLastGoodAnswerWhenTheFileIsBrokenOrUnsafe() {
        feed.accept(URL, 200, body("0.3.0", "57", "https://example.org/a.apk", SHA, ""));
        feed.accept(URL, 404, "Not Found".getBytes(StandardCharsets.UTF_8));
        feed.accept(URL, 200, "<html>".getBytes(StandardCharsets.UTF_8));
        feed.accept(URL, 200, new byte[0]);
        feed.accept(URL, 200, new byte[20 * 1024]);
        feed.accept(URL, 200, body("0.3.0", "58", "javascript:alert(1)", SHA, ""));
        feed.accept(URL, 200, body("0.3.0", "58", "http://example.org/a.apk", SHA, ""));
        feed.accept(URL, 200, body("0.3.0", "58", "https://example.org/a.apk", "abc", ""));
        feed.accept(URL, 200, body("v3", "58", "https://example.org/a.apk", SHA, ""));
        feed.accept(URL, 200, body("0.3.0", "0", "https://example.org/a.apk", SHA, ""));
        assertEquals(57, feed.current().orElseThrow().build());
    }

    @Test
    void isEmptyWhenSwitchedOffOrWhenTheLinkChanged() {
        feed.accept(URL, 200, body("0.3.0", "57", "https://example.org/a.apk", SHA, ""));
        use(false, URL);
        assertTrue(feed.current().isEmpty());
        use(true, "https://example.org/other.json");
        assertTrue(feed.current().isEmpty());
        use(true, "-");
        assertTrue(feed.current().isEmpty());
    }
}
