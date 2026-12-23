package com.ridebokking.localride;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.common.storage.ObjectStore;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * How a new ride request rings on the driver phone (settings localride.ring.*), and the ringtones Super Admin uploads.
 * Built-in sounds are inside the app, so only their name is sent. An uploaded one is sent as an address; the app
 * downloads it once and keeps it, and rings with the built-in bell until it has it.
 */
@Service
public class RideRingtones {

    public static final String TONE_KEY = "localride.ring.tone";
    static final String DEFAULT_TONE = "OLD_PHONE_BELL";
    static final String CUSTOM = "CUSTOM_";
    /** Tones without an uploaded file. Keep in step with RideRing.kt in the app. */
    static final Map<String, String> BUILT_IN = builtIn();
    public static final String TONE_PATTERN = "OLD_PHONE_BELL|DIGITAL_RING|PHONE|CUSTOM_[0-9]{1,18}";
    private static final String FOLDER = "ringtones";
    private static final String FILE = "[a-f0-9]{32}\\.(mp3|ogg|wav|m4a)";

    private final JdbcTemplate jdbc;
    private final SettingsService settings;
    private final ObjectStore store;
    private final AuditService audit;

    public RideRingtones(JdbcTemplate jdbc, SettingsService settings, ObjectStore store, AuditService audit) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.store = store;
        this.audit = audit;
    }

    private static Map<String, String> builtIn() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(DEFAULT_TONE, "Old Phone Bell");
        m.put("DIGITAL_RING", "Digital Ring");
        m.put("PHONE", "The phone's own ringtone");
        return m;
    }

    private record Uploaded(long id, String name, String fileName, int size, java.time.Instant createdAt) {
        String tone() { return CUSTOM + id; }
        String url() { return "/api/public/ringtones/" + fileName; }
    }

    private List<Uploaded> uploaded() {
        return jdbc.query("SELECT id, name, file_name, size_bytes, created_at FROM ride_ringtones ORDER BY id",
                (rs, i) -> new Uploaded(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getTimestamp(5).toInstant()));
    }

    private Uploaded find(String tone) {
        return uploaded().stream().filter(u -> u.tone().equals(tone)).findFirst().orElse(null);
    }

    // ------------------------------------------------------------------ driver app

    /** What the app needs to ring: tone, volume, vibrate, fullScreen and, for an uploaded ringtone, its url. */
    public Map<String, Object> current() {
        String tone = settings.getString(TONE_KEY, DEFAULT_TONE);
        Uploaded own = tone.startsWith(CUSTOM) ? find(tone) : null;
        if (own == null && !BUILT_IN.containsKey(tone)) tone = DEFAULT_TONE;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tone", tone);
        if (own != null) m.put("url", own.url());
        m.put("volume", volume());
        m.put("vibrate", settings.getBool("localride.ring.vibrate", true));
        m.put("fullScreen", settings.getBool("localride.ring.full_screen", true));
        return m;
    }

    private String volume() { return "RING".equals(settings.getString("localride.ring.volume", "ALARM")) ? "RING" : "ALARM"; }

    /**
     * Notification channel of the app for this ring (used by push only). Android never changes the sound of an existing
     * channel, so each sound and volume has its own; the app creates the one in use. The closed app cannot ring with an
     * uploaded file, so a push then uses the built-in bell.
     */
    public String channel() {
        String tone = settings.getString(TONE_KEY, DEFAULT_TONE);
        return "ride_offers_" + (BUILT_IN.containsKey(tone) ? tone : DEFAULT_TONE).toLowerCase() + "_" + volume().toLowerCase();
    }

    public byte[] file(String name) {
        if (name == null || !name.matches(FILE)) throw ApiException.notFound("Ringtone");
        return store.get(FOLDER + "/" + name).orElseThrow(() -> ApiException.notFound("Ringtone"));
    }

    static String contentType(String name) {
        return switch (name.substring(name.lastIndexOf('.') + 1)) {
            case "mp3" -> "audio/mpeg";
            case "ogg" -> "audio/ogg";
            case "wav" -> "audio/wav";
            default -> "audio/mp4";
        };
    }

    // ------------------------------------------------------------------ Super Admin

    public Map<String, Object> list() {
        List<Map<String, Object>> items = new ArrayList<>();
        BUILT_IN.forEach((tone, name) -> items.add(new LinkedHashMap<>(Map.of("tone", tone, "name", name, "builtIn", true))));
        for (Uploaded u : uploaded()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tone", u.tone());
            m.put("name", u.name());
            m.put("builtIn", false);
            m.put("id", u.id());
            m.put("url", u.url());
            m.put("sizeBytes", u.size());
            m.put("createdAt", u.createdAt());
            items.add(m);
        }
        return Map.of("current", current().get("tone"), "maxMb", maxMb(), "items", items);
    }

    private int maxMb() { return Math.max(1, Math.min(10, settings.getInt("localride.ring.upload_max_mb", 2))); }

    @Transactional
    public Map<String, Object> upload(String name, MultipartFile file, Long adminId) {
        String n = name == null ? "" : name.strip();
        if (n.isEmpty() || n.length() > 60) throw ApiException.badRequest("VALIDATION_FAILED", "Ringtone name must be 1 to 60 letters");
        if (file == null || file.isEmpty()) throw ApiException.badRequest("FILE_REQUIRED", "Please choose a sound file");
        int max = maxMb() * 1024 * 1024;
        byte[] data;
        try (InputStream in = file.getInputStream()) {
            data = in.readNBytes(max + 1);
        } catch (IOException e) {
            throw ApiException.badRequest("FILE_UNREADABLE", "The sound file could not be read");
        }
        if (data.length > max) throw ApiException.badRequest("FILE_TOO_LARGE", "Sound file is too large (max " + maxMb() + " MB)");
        String ext = detect(data);
        if (ext == null) throw ApiException.badRequest("FILE_TYPE_NOT_ALLOWED", "Only MP3, M4A, OGG or WAV sound files are allowed");
        String fileName = UUID.randomUUID().toString().replace("-", "") + ext;
        store.put(FOLDER + "/" + fileName, data, contentType(fileName));
        Long id = jdbc.queryForObject("INSERT INTO ride_ringtones (name, file_name, size_bytes, created_by) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class, n, fileName, data.length, adminId);
        audit.record(adminId, "RINGTONE_UPLOADED", "RINGTONE", String.valueOf(id), null, n, "Driver ringtone upload");
        return list();
    }

    /** Chooses the ringtone every driver gets (from the next ride request on). */
    @Transactional
    public Map<String, Object> choose(String tone, String reason, Long adminId) {
        if (tone == null || !(BUILT_IN.containsKey(tone) || find(tone) != null)) throw ApiException.notFound("Ringtone");
        settings.update(TONE_KEY, tone, adminId, reason);
        return list();
    }

    @Transactional
    public Map<String, Object> delete(long id, Long adminId) {
        Uploaded u = find(CUSTOM + id);
        if (u == null) throw ApiException.notFound("Ringtone");
        if (u.tone().equals(settings.getString(TONE_KEY, DEFAULT_TONE))) {
            throw ApiException.conflict("RINGTONE_IN_USE", "Drivers are using this ringtone. Choose another one first.");
        }
        jdbc.update("DELETE FROM ride_ringtones WHERE id = ?", id);
        store.delete(FOLDER + "/" + u.fileName());
        audit.record(adminId, "RINGTONE_DELETED", "RINGTONE", String.valueOf(id), u.name(), null, "Driver ringtone deleted");
        return list();
    }

    /** File type by its first bytes (the name can be wrong): MP3, OGG, WAV, M4A (phone voice recorders). */
    static String detect(byte[] b) {
        if (b.length < 12) return null;
        String head = new String(b, 0, 12, StandardCharsets.ISO_8859_1);
        if (head.startsWith("ID3") || ((b[0] & 0xFF) == 0xFF && (b[1] & 0xE6) == 0xE2)) return ".mp3";
        if (head.startsWith("OggS")) return ".ogg";
        if (head.startsWith("RIFF") && head.startsWith("WAVE", 8)) return ".wav";
        if (head.startsWith("ftyp", 4)) return ".m4a";
        return null;
    }
}
