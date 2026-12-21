package com.ridebokking.ads;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.common.storage.ObjectStore;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * Video ads. An ad (banner or advertiser ad) keeps its photo and can also have a video:
 * <ul>
 *   <li>an uploaded MP4 file, stored like ad photos (database by default) and served at /api/public/ad-videos/name.mp4;
 *   size and length limits come from Super Admin settings (ads.video_max_mb, ads.video_max_seconds);</li>
 *   <li>or a YouTube link (YouTube serves the video, so it costs no server data). Saved as https://www.youtube.com/watch?v=ID.</li>
 * </ul>
 * Switches: ads.video_enabled (all videos), ads.video_upload_enabled, ads.video_youtube_enabled. When a switch is off the
 * apps get no video for those ads and show the photo, so Super Admin can stop video data use at once.
 */
@Component
public class AdVideos {

    static final String FOLDER = "ad-videos";
    /** Hard upper limit whatever the setting says (the upload limit in application.yml is a little above this). */
    static final int HARD_MAX_MB = 20;
    static final Pattern UPLOADED = Pattern.compile("^/api/public/ad-videos/([a-f0-9]{32}\\.mp4)$");
    private static final String NAME = "[a-f0-9]{32}\\.mp4";
    private static final Pattern YOUTUBE = Pattern.compile(
            "^https?://(?:www\\.|m\\.|music\\.)?(?:youtube\\.com/(?:watch\\?(?:[^\\s#]*&)?v=|shorts/|embed/|live/)|youtube-nocookie\\.com/embed/|youtu\\.be/)([A-Za-z0-9_-]{11})(?:[?&#/][^\\s]*)?$",
            Pattern.CASE_INSENSITIVE);

    private static final Logger log = LoggerFactory.getLogger(AdVideos.class);

    private final ObjectStore store;
    private final SettingsService settings;

    public AdVideos(ObjectStore store, SettingsService settings) {
        this.store = store;
        this.settings = settings;
    }

    // ------------------------------------------------------------------ settings

    boolean enabled() { return settings.getBool("ads.video_enabled", true); }

    boolean uploadEnabled() { return enabled() && settings.getBool("ads.video_upload_enabled", true); }

    boolean youtubeEnabled() { return enabled() && settings.getBool("ads.video_youtube_enabled", true); }

    int maxMb() { return Math.max(1, Math.min(HARD_MAX_MB, settings.getInt("ads.video_max_mb", 2))); }

    int maxSeconds() { return Math.max(3, Math.min(120, settings.getInt("ads.video_max_seconds", 15))); }

    /** Video rules for the forms (customer website, Admin). */
    public Map<String, Object> rules() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", enabled());
        m.put("upload", uploadEnabled());
        m.put("youtube", youtubeEnabled());
        m.put("maxMb", maxMb());
        m.put("maxSeconds", maxSeconds());
        return m;
    }

    // ------------------------------------------------------------------ links

    /** The 11-letter YouTube video id, or null when the link is not a YouTube video link. */
    static String youtubeId(String url) {
        if (url == null) return null;
        Matcher m = YOUTUBE.matcher(url.strip());
        return m.matches() ? m.group(1) : null;
    }

    /** FILE (uploaded MP4), YOUTUBE, or null. */
    static String type(String videoUrl) {
        if (videoUrl == null) return null;
        if (UPLOADED.matcher(videoUrl).matches()) return "FILE";
        return youtubeId(videoUrl) != null ? "YOUTUBE" : null;
    }

    /**
     * Checks a video link from a form. Empty = no video (null). Uploaded videos stay as they are; YouTube links are saved
     * in one standard form. {@code checkSwitches} = advertiser forms (the Admin switches decide what is allowed).
     */
    String normalize(String videoUrl, boolean checkSwitches) {
        String v = videoUrl == null ? "" : videoUrl.strip();
        if (v.isEmpty()) return null;
        if (UPLOADED.matcher(v).matches()) {
            if (checkSwitches && !uploadEnabled()) throw ApiException.badRequest("VIDEO_UPLOAD_OFF", "Video upload is turned off right now. Paste a YouTube link or remove the video.");
            return v;
        }
        String id = youtubeId(v);
        if (id == null) throw ApiException.badRequest("INVALID_VIDEO", "Video must be an uploaded MP4 or a YouTube link (https://youtu.be/...)");
        if (checkSwitches && !youtubeEnabled()) throw ApiException.badRequest("VIDEO_YOUTUBE_OFF", "YouTube videos are turned off right now. Upload a short MP4 or remove the video.");
        return "https://www.youtube.com/watch?v=" + id;
    }

    /** Fields the apps get for an ad's video: videoType (FILE / YOUTUBE), videoUrl and youtubeId; null when not shown now. */
    void putPublic(Map<String, Object> v, String videoUrl) {
        String type = type(videoUrl);
        boolean show = "FILE".equals(type) ? uploadEnabled() : "YOUTUBE".equals(type) && youtubeEnabled();
        v.put("videoType", show ? type : null);
        v.put("videoUrl", show ? videoUrl : null);
        v.put("youtubeId", show && "YOUTUBE".equals(type) ? youtubeId(videoUrl) : null);
    }

    // ------------------------------------------------------------------ upload / read

    /** Saves an uploaded MP4 (size and length checked); returns /api/public/ad-videos/name.mp4. */
    public String save(MultipartFile file) {
        if (!uploadEnabled()) throw ApiException.badRequest("VIDEO_UPLOAD_OFF", "Video upload is turned off right now. Use a YouTube link.");
        if (file == null || file.isEmpty()) throw ApiException.badRequest("FILE_REQUIRED", "Please choose a video");
        long max = (long) maxMb() * 1024 * 1024;
        if (file.getSize() > max) throw tooLarge();
        byte[] data;
        try (InputStream in = file.getInputStream()) {
            data = in.readNBytes((int) max + 1);
        } catch (IOException e) {
            throw ApiException.badRequest("FILE_UNREADABLE", "The video could not be read");
        }
        return "/api/public/ad-videos/" + saveBytes(data);
    }

    String saveBytes(byte[] data) {
        if (data == null || data.length == 0) throw ApiException.badRequest("FILE_REQUIRED", "Please choose a video");
        if (data.length > (long) maxMb() * 1024 * 1024) throw tooLarge();
        if (!isMp4(data)) throw ApiException.badRequest("FILE_TYPE_NOT_ALLOWED", "Only MP4 videos are allowed (most phones record MP4)");
        Double seconds = durationSeconds(data);
        if (seconds == null) throw ApiException.badRequest("VIDEO_UNREADABLE", "The video length could not be read. Please save it again as MP4 and retry.");
        if (seconds > maxSeconds() + 0.5) {
            throw ApiException.badRequest("VIDEO_TOO_LONG", "Video is " + Math.round(seconds) + " seconds. Max " + maxSeconds() + " seconds: please cut it shorter.");
        }
        String name = UUID.randomUUID().toString().replace("-", "") + ".mp4";
        try {
            store.put(FOLDER + "/" + name, data, "video/mp4");
        } catch (ApiException e) {
            throw e; // e.g. STORAGE_FULL
        } catch (RuntimeException e) {
            log.error("Ad video storage ({}) could not save {}: {}", store.provider(), name, e.toString(), e);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE", "The video could not be saved right now. Please try again.");
        }
        return name;
    }

    private ApiException tooLarge() {
        return ApiException.badRequest("FILE_TOO_LARGE", "Video is too large (max " + maxMb() + " MB). Make it shorter or smaller and try again.");
    }

    public byte[] read(String name) {
        if (name == null || !name.matches(NAME)) throw ApiException.notFound("Video");
        return store.get(FOLDER + "/" + name).orElseThrow(() -> ApiException.notFound("Video"));
    }

    // ------------------------------------------------------------------ MP4 checks

    /** An MP4 / MOV-style file starts with an "ftyp" box. */
    static boolean isMp4(byte[] b) {
        return b.length >= 12 && b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p';
    }

    /** Length in seconds from the movie header (moov > mvhd), or null when it cannot be found. */
    static Double durationSeconds(byte[] b) {
        ByteBuffer buf = ByteBuffer.wrap(b);
        int[] moov = findBox(buf, 0, b.length, "moov");
        if (moov == null) return null;
        int[] mvhd = findBox(buf, moov[0], moov[1], "mvhd");
        if (mvhd == null) return null;
        int p = mvhd[0];
        if (p + 4 > mvhd[1]) return null;
        int version = b[p] & 0xFF;
        long timescale, duration;
        if (version == 1) {
            if (p + 4 + 8 + 8 + 4 + 8 > mvhd[1]) return null;
            timescale = Integer.toUnsignedLong(buf.getInt(p + 4 + 16));
            duration = buf.getLong(p + 4 + 20);
        } else {
            if (p + 4 + 4 + 4 + 4 + 4 > mvhd[1]) return null;
            timescale = Integer.toUnsignedLong(buf.getInt(p + 4 + 8));
            duration = Integer.toUnsignedLong(buf.getInt(p + 4 + 12));
        }
        if (timescale == 0 || duration < 0) return null;
        return (double) duration / timescale;
    }

    /** Finds a box by type between start and end; returns {content start, content end} or null. */
    private static int[] findBox(ByteBuffer buf, int start, int end, String type) {
        int p = start;
        while (p + 8 <= end) {
            long size = Integer.toUnsignedLong(buf.getInt(p));
            String t = new String(new byte[] {buf.get(p + 4), buf.get(p + 5), buf.get(p + 6), buf.get(p + 7)}, java.nio.charset.StandardCharsets.ISO_8859_1);
            int header = 8;
            if (size == 1) {
                if (p + 16 > end) return null;
                size = buf.getLong(p + 8);
                header = 16;
            } else if (size == 0) {
                size = end - p;
            }
            if (size < header || p + size > end) return null;
            if (t.equals(type)) return new int[] {p + header, (int) (p + size)};
            p += (int) size;
        }
        return null;
    }
}
