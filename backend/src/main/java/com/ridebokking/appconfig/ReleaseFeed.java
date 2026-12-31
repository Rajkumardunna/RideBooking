package com.ridebokking.appconfig;

import com.ridebokking.common.settings.SettingsService;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the small latest.json file that the APK build publishes next to the APK (GitHub Releases), so the update notice
 * and the download page follow every new build by themselves. Super Admin settings (category APP): app.release_feed.enabled,
 * app.release_feed.url and app.release_feed.minutes. The last good answer is kept while the file cannot be read.
 */
@Component
public class ReleaseFeed {
    private static final Logger log = LoggerFactory.getLogger(ReleaseFeed.class);
    /** latest.json is far below 1 KB; a wrong link (for example the APK itself) is never read into memory. */
    private static final int MAX_BYTES = 16 * 1024;
    private static final int MAX_NOTES = 2000;

    /** notes is null when the build gave none. */
    public record Release(String version, int build, String apkUrl, String sha256, String notes) {}

    private record Fetched(String url, Release release) {}

    private final SettingsService settings;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private volatile Fetched last;
    private String askedUrl;
    private long askedAt;

    public ReleaseFeed(SettingsService settings) { this.settings = settings; }

    /** The newest published build, or empty when the feed is off, not set or not read yet. */
    public Optional<Release> current() {
        String url = url();
        Fetched f = last;
        return url == null || f == null || !f.url().equals(url) ? Optional.empty() : Optional.of(f.release());
    }

    private String url() {
        if (!settings.getBool("app.release_feed.enabled", false)) return null;
        String url = settings.getString("app.release_feed.url", "-").trim();
        return url.startsWith("https://") ? url : null;
    }

    /** Looks every few seconds if it is time to ask again; asking itself runs outside the scheduler thread. */
    @Scheduled(fixedDelay = 15_000, initialDelay = 5_000)
    void refreshWhenDue() {
        String url = url();
        if (url == null) {
            askedUrl = null; // switched on again = ask at once
            return;
        }
        long now = System.nanoTime();
        long every = Duration.ofMinutes(Math.max(1, settings.getInt("app.release_feed.minutes", 5))).toNanos();
        if (url.equals(askedUrl) && now - askedAt < every) return;
        askedUrl = url;
        askedAt = now;
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                .header("User-Agent", "app-release-check/1.0").header("Accept", "application/json").GET().build();
        http.sendAsync(req, HttpResponse.BodyHandlers.ofInputStream()).thenAccept(res -> {
            try (InputStream in = res.body()) {
                accept(url, res.statusCode(), in.readNBytes(MAX_BYTES + 1));
            } catch (java.io.IOException e) {
                log.warn("App release feed could not be read: {}", e.toString());
            }
        }).exceptionally(e -> {
            log.warn("App release feed could not be read: {}", e.toString());
            return null;
        });
    }

    void accept(String url, int status, byte[] body) {
        Release r = status == 200 && body.length <= MAX_BYTES ? parse(body) : null;
        if (r == null) {
            log.warn("App release feed gave no usable release (HTTP {})", status);
            return;
        }
        last = new Fetched(url, r);
    }

    /** Null when any value is missing or unsafe, so apps never get a broken link or checksum. */
    private Release parse(byte[] body) {
        try {
            JsonNode n = json.readTree(body);
            String version = n.path("version").asString("");
            int build = n.path("build").asInt(0);
            String apkUrl = n.path("apkUrl").asString("");
            String sha = n.path("sha256").asString("");
            String notes = n.path("releaseNotes").asString("").trim();
            if (!version.matches("\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}") || build < 1
                    || !apkUrl.matches("https://[^\\s]{3,490}") || !sha.matches("[0-9a-fA-F]{64}")) return null;
            if (notes.length() > MAX_NOTES) notes = notes.substring(0, MAX_NOTES);
            return new Release(version, build, apkUrl, sha.toLowerCase(), notes.isEmpty() ? null : notes);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
