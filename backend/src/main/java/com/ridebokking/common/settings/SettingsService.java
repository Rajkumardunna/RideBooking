package com.ridebokking.common.settings;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin-controlled business settings stored in the system_settings table.
 * Changing a value takes effect at once. No app rebuild is needed.
 * Values are cached in memory; the cache is cleared on every change.
 * (With more than one backend server, move this cache to Redis.)
 */
@Service
public class SettingsService {

    private final SystemSettingRepository repo;
    private final AuditService audit;
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public SettingsService(SystemSettingRepository repo, AuditService audit) {
        this.repo = repo;
        this.audit = audit;
    }

    public String getString(String key, String defaultValue) {
        String v = cache.computeIfAbsent(key, k -> repo.findById(k).map(SystemSetting::getValue).orElse("\u0000"));
        return "\u0000".equals(v) ? defaultValue : v;
    }

    public int getInt(String key, int defaultValue) {
        String v = getString(key, null);
        try { return v == null ? defaultValue : Integer.parseInt(v.trim()); } catch (NumberFormatException e) { return defaultValue; }
    }

    public BigDecimal getDecimal(String key, BigDecimal defaultValue) {
        String v = getString(key, null);
        try { return v == null ? defaultValue : new BigDecimal(v.trim()); } catch (NumberFormatException e) { return defaultValue; }
    }

    public boolean getBool(String key, boolean defaultValue) {
        String v = getString(key, null);
        return v == null ? defaultValue : Boolean.parseBoolean(v.trim());
    }

    public List<SystemSetting> all() { return repo.findAllByOrderByCategoryAscKeyAsc(); }

    public List<SystemSetting> byCategory(String category) { return repo.findByCategoryOrderByKeyAsc(category); }

    /** Updates a setting. A reason is required, and old/new values go to the audit log. */
    @Transactional
    public SystemSetting update(String key, String value, Long actorId, String reason) {
        if (reason == null || reason.isBlank()) throw ApiException.badRequest("REASON_REQUIRED", "Please give a reason for this change");
        SystemSetting s = repo.findById(key).orElseThrow(() -> ApiException.notFound("Setting " + key));
        validateType(s.getValueType(), value);
        validateKnown(key, value.trim());
        String old = s.getValue();
        s.setValue(value.trim());
        s.setUpdatedBy(actorId);
        s.setUpdatedAt(Instant.now());
        repo.save(s);
        audit.record(actorId, "SETTING_UPDATED", "SETTING", key, old, s.getValue(), reason);
        cache.remove(key);
        return s;
    }

    /** Creates a setting only if it does not exist yet (used by module seeders for defaults). */
    @Transactional
    public void ensureDefault(String key, String value, String type, String category, String description) {
        if (!repo.existsById(key)) {
            SystemSetting s = new SystemSetting();
            s.setKey(key); s.setValue(value); s.setValueType(type); s.setCategory(category); s.setDescription(description);
            repo.save(s);
            cache.remove(key);
        }
    }

    public void clearCache() { cache.clear(); }

    /** A running total kept by the system (e.g. budget used), read from the database and not from the cache. */
    public BigDecimal freshDecimal(String key) { return decimalOrZero(repo.currentValue(key)); }

    /** The same, and other bookings wait until this transaction ends. */
    public BigDecimal lockedDecimal(String key) { return decimalOrZero(repo.lockedValue(key)); }

    /** Adds to a running total in one step, so two bookings at the same moment are both counted. Never below 0. */
    @Transactional
    public void addSystemAmount(String key, BigDecimal delta) {
        repo.add(key, delta);
        cache.remove(key);
    }

    private static BigDecimal decimalOrZero(String v) { return v == null || v.isBlank() ? BigDecimal.ZERO : new BigDecimal(v.trim()); }

    /** Extra checks for settings that apps act on (update notice). "-" always means "not set". */
    static void validateKnown(String key, String v) {
        com.ridebokking.appconfig.BrandingConfig.validate(key, v);
        if (com.ridebokking.launch.LaunchOffers.isText(key) && (v.isEmpty() || v.length() > 300)) {
            throw ApiException.badRequest("VALIDATION_FAILED", "Use 1 to 300 letters");
        }
        switch (key) {
            case "app.latest_version", "app.min_supported_version" -> {
                if (!v.matches("\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")) throw ApiException.badRequest("INVALID_VERSION", "Use a version like 0.2.0");
            }
            case "app.latest_build", "app.min_build" -> {
                if (!v.matches("\\d{1,9}")) throw ApiException.badRequest("INVALID_BUILD", "Use a whole build number like 25 (0 or more)");
            }
            case "ads.upi_id" -> {
                if (!v.equals("-") && !v.matches("[A-Za-z0-9._-]{2,64}@[A-Za-z0-9]{2,32}")) throw ApiException.badRequest("INVALID_UPI_ID", "Use a UPI ID like yourname@ybl (or - for not set)");
            }
            case "ads.upi_name" -> {
                if (v.length() > 60) throw ApiException.badRequest("VALIDATION_FAILED", "Name is too long (max 60)");
            }
            case "ads.example_title" -> {
                if (v.length() < 2 || v.length() > 60) throw ApiException.badRequest("VALIDATION_FAILED", "Example title must be 2 to 60 letters");
            }
            case "ads.example_line" -> {
                if (v.length() > 100) throw ApiException.badRequest("VALIDATION_FAILED", "Example line is too long (max 100)");
            }
            case "ads.example_tap" -> {
                if (v.length() > 30) throw ApiException.badRequest("VALIDATION_FAILED", "Example tap is too long (max 30)");
            }
            case "ads.example_image" -> {
                if (!v.equals("-") && !v.matches("(https://[^\\s]{3,490}|/api/public/ad-images/[a-f0-9]{32}\\.(jpg|png))")) {
                    throw ApiException.badRequest("INVALID_IMAGE_URL", "Use a photo link starting with https:// (or - for the built-in picture)");
                }
            }
            case "ads.gst_percent" -> {
                BigDecimal p = new BigDecimal(v);
                if (p.signum() < 0 || p.compareTo(BigDecimal.valueOf(28)) > 0) throw ApiException.badRequest("INVALID_PERCENT", "GST % must be between 0 and 28");
            }
            case "bus.convenience_fee.type" -> {
                if (!v.equals("PER_SEAT") && !v.equals("PER_BOOKING") && !v.equals("PERCENT")) {
                    throw ApiException.badRequest("INVALID_VALUE", "Use PER_SEAT, PER_BOOKING or PERCENT");
                }
            }
            case "bus.convenience_fee.value", "bus.convenience_fee.min", "bus.convenience_fee.max" -> {
                BigDecimal p = new BigDecimal(v);
                if (p.signum() < 0 || p.compareTo(BigDecimal.valueOf(10000)) > 0) throw ApiException.badRequest("INVALID_AMOUNT", "Use an amount from 0 to 10000");
            }
            case "localride.ring.tone" -> {
                if (!v.matches(com.ridebokking.localride.RideRingtones.TONE_PATTERN)) throw ApiException.badRequest("INVALID_VALUE", "Choose a ringtone in Operations > Driver ringtone");
            }
            case "localride.ring.volume" -> oneOf(v, "ALARM", "RING");
            case com.ridebokking.bus.service.AmenityLabels.SETTING -> com.ridebokking.bus.service.AmenityLabels.validate(v);
            case "bus.trip.complete_after_minutes" -> range(v, 0, 2880, "minutes");
            case "maps.route.url" -> {
                if (!v.matches("https://[A-Za-z0-9.-]+(:[0-9]{1,5})?(/[A-Za-z0-9._~/-]*)?")) {
                    throw ApiException.badRequest("INVALID_URL", "Use an OSRM server link starting with https:// (switch the route off with maps.route.enabled)");
                }
            }
            case "bus.max_seats_per_booking" -> range(v, 1, 60, "seats");
            case "bus.seat_lock.minutes" -> range(v, 1, 120, "minutes");
            case "bus.resale.buyer_hold_minutes" -> range(v, 1, 120, "minutes");
            case "payment.timeout.minutes" -> range(v, 1, 1440, "minutes");
            case "localride.offer_timeout_seconds" -> range(v, 5, 600, "seconds");
            case "localride.max_match_attempts" -> range(v, 1, 100, "drivers");
            case "localride.start_otp.max_attempts" -> range(v, 1, 20, "tries");
            case "localride.start_otp.wait_minutes" -> range(v, 1, 60, "minutes");
            case "localride.ring.upload_max_mb" -> {
                int n = Integer.parseInt(v);
                if (n < 1 || n > 10) throw ApiException.badRequest("VALIDATION_FAILED", "Use 1 to 10 MB");
            }
            case "bus.fee_gst.split", "bus.ticket_gst.split" -> oneOf(v, "AUTO", "CGST_SGST", "IGST", "SINGLE");
            case "bus.ticket_gst.applies_to" -> oneOf(v, "ALL", "AC", "NON_AC");
            case "bus.ticket_gst.base" -> oneOf(v, "AFTER_DISCOUNT", "FULL_FARE");
            case "bus.loyalty.expiry_days" -> {
                int n = Integer.parseInt(v);
                if (n < 1 || n > 3650) throw ApiException.badRequest("VALIDATION_FAILED", "Use 1 to 3650 days");
            }
            case "bus.loyalty.earn_percent", "bus.loyalty.max_redeem_percent" -> {
                BigDecimal p = new BigDecimal(v);
                if (p.signum() < 0 || p.compareTo(BigDecimal.valueOf(100)) > 0) throw ApiException.badRequest("INVALID_PERCENT", "Use 0 to 100");
            }
            case "bus.birthday.percent" -> {
                BigDecimal p = new BigDecimal(v);
                if (p.signum() < 0 || p.compareTo(BigDecimal.valueOf(100)) > 0) throw ApiException.badRequest("INVALID_PERCENT", "Use 0 to 100");
            }
            case "bus.birthday.max_discount", "bus.birthday.budget_total", "bus.birthday.budget_used" -> {
                if (new BigDecimal(v).signum() < 0) throw ApiException.badRequest("INVALID_AMOUNT", "Use 0 or more");
            }
            case "bus.birthday.tickets" -> {
                int n = Integer.parseInt(v);
                if (n < 1 || n > 20) throw ApiException.badRequest("VALIDATION_FAILED", "Use 1 to 20 tickets");
            }
            case "bus.birthday.min_days_after_dob" -> {
                int n = Integer.parseInt(v);
                if (n < 0 || n > 365) throw ApiException.badRequest("VALIDATION_FAILED", "Use 0 to 365 days");
            }
            case "bus.birthday.window" -> oneOf(v, "DAY", "MONTH");
            case "bus.birthday.date_used" -> oneOf(v, "BOOKING", "TRAVEL");
            case "bus.birthday.paid_by" -> oneOf(v, "PLATFORM", "OPERATOR");
            case "account.dob.signup" -> oneOf(v, "OPTIONAL", "REQUIRED", "OFF");
            case "bus.birthday.fare_note", "bus.birthday.signup_note", "bus.birthday.banner_title", "bus.birthday.banner_text",
                 "bus.birthday.add_dob_title", "bus.birthday.add_dob_text", "account.dob.locked_note" -> {
                if (v.isEmpty() || v.length() > 200) throw ApiException.badRequest("VALIDATION_FAILED", "Use 1 to 200 letters (or - for no message)");
            }
            case "bus.gst.home_state" -> {
                if (v.isEmpty() || v.length() > 60) throw ApiException.badRequest("VALIDATION_FAILED", "Use a state name like Telangana (or - for not set)");
            }
            case "bus.fee_gst.percent", "bus.ticket_gst.percent" -> {
                BigDecimal p = new BigDecimal(v);
                if (p.signum() < 0 || p.compareTo(BigDecimal.valueOf(28)) > 0) throw ApiException.badRequest("INVALID_PERCENT", "GST % must be between 0 and 28");
            }
            case "bus.convenience_fee.label", "bus.fee_gst.label", "bus.ticket_gst.label", "bus.gst.cgst_label", "bus.gst.sgst_label", "bus.gst.igst_label",
                 "bus.birthday.label" -> {
                if (v.isEmpty() || v.length() > 40) throw ApiException.badRequest("VALIDATION_FAILED", "Label must be 1 to 40 letters");
            }
            case "bus.loyalty.reset_note" -> {
                if (v.length() > 200) throw ApiException.badRequest("VALIDATION_FAILED", "Message is too long (max 200)");
            }
            case "bus.convenience_fee.note" -> {
                if (v.length() > 120) throw ApiException.badRequest("VALIDATION_FAILED", "Note is too long (max 120)");
            }
            case "bus.fee_gst.gstin" -> {
                if (!v.equals("-") && !v.toUpperCase().matches("[0-9]{2}[A-Z0-9]{13}")) throw ApiException.badRequest("INVALID_GSTIN", "A GSTIN has 15 letters and digits, e.g. 36ABCDE1234F1Z5 (or - for not set)");
            }
            case "ads.video_max_mb" -> {
                int n = Integer.parseInt(v);
                if (n < 1 || n > 20) throw ApiException.badRequest("VALIDATION_FAILED", "Video size must be 1 to 20 MB");
            }
            case "ads.video_max_seconds" -> {
                int n = Integer.parseInt(v);
                if (n < 3 || n > 120) throw ApiException.badRequest("VALIDATION_FAILED", "Video length must be 3 to 120 seconds");
            }
            case "ads.upload_daily_limit" -> {
                int n = Integer.parseInt(v);
                if (n < 1 || n > 1000) throw ApiException.badRequest("VALIDATION_FAILED", "Use 1 to 1000 uploads");
            }
            case "ads.unused_upload_days" -> {
                int n = Integer.parseInt(v);
                if (n < 0 || n > 365) throw ApiException.badRequest("VALIDATION_FAILED", "Use 0 (never) to 365 days");
            }
            case "launch.driver.slots", "launch.bus.slots" -> range(v, 0, 100000, "spots");
            case "launch.driver.months.bike", "launch.driver.months.auto", "launch.driver.months.cab", "launch.bus.months" -> range(v, 1, 60, "months");
            case "bus.subscription.monthly_fee", "localride.first_ride_free.max_amount" -> {
                java.math.BigDecimal n = new java.math.BigDecimal(v);
                if (n.signum() < 0 || n.compareTo(java.math.BigDecimal.valueOf(100000)) > 0) throw ApiException.badRequest("VALIDATION_FAILED", "Use 0 to 100000 rupees");
            }
            case "bus.subscription.from" -> {
                try { java.time.LocalDate.parse(v); } catch (java.time.DateTimeException e) { throw ApiException.badRequest("VALIDATION_FAILED", "Use a date like 2027-01-31"); }
            }
            case "launch.bus.count_by" -> oneOf(v, "BUS", "OPERATOR");
            case "launch.driver.image", "launch.bus.image" -> {
                if (!v.equals("-") && !v.matches("(https://[^\\s]{3,490}|/api/public/ad-images/[a-f0-9]{32}\\.(jpg|png))")) {
                    throw ApiException.badRequest("INVALID_IMAGE_URL", "Upload a photo or use a link starting with https:// (or - for the built-in icon)");
                }
            }
            case "app.apk_url" -> {
                if (!v.equals("-") && !v.matches("https?://[^\\s]+")) throw ApiException.badRequest("INVALID_URL", "Use a full link starting with https://");
            }
            case "app.release_feed.url" -> {
                if (!v.equals("-") && !v.matches("https://[A-Za-z0-9.-]+(:[0-9]{1,5})?/[A-Za-z0-9._~/%-]{1,400}")) {
                    throw ApiException.badRequest("INVALID_URL", "Use the link of latest.json starting with https:// (or - for not set)");
                }
            }
            case "app.release_feed.minutes" -> range(v, 1, 1440, "minutes");
            case "app.apk_sha256" -> {
                if (!v.equals("-") && !v.matches("[0-9a-fA-F]{64}")) throw ApiException.badRequest("INVALID_CHECKSUM", "A SHA-256 checksum has 64 letters and digits");
            }
            default -> { }
        }
    }

    private static void range(String v, int min, int max, String unit) {
        int n = Integer.parseInt(v);
        if (n < min || n > max) throw ApiException.badRequest("VALIDATION_FAILED", "Use " + min + " to " + max + " " + unit);
    }

    private static void oneOf(String v, String... allowed) {
        if (!java.util.List.of(allowed).contains(v)) throw ApiException.badRequest("INVALID_VALUE", "Use " + String.join(", ", allowed));
    }

    private static void validateType(String type, String value) {
        if (value == null) throw ApiException.badRequest("VALUE_REQUIRED", "Value is required");
        String v = value.trim();
        try {
            switch (type == null ? "STRING" : type) {
                case "INT" -> Integer.parseInt(v);
                case "DECIMAL" -> new BigDecimal(v);
                case "BOOLEAN" -> {
                    if (!v.equalsIgnoreCase("true") && !v.equalsIgnoreCase("false")) throw new IllegalArgumentException();
                }
                default -> { }
            }
        } catch (RuntimeException e) {
            throw ApiException.badRequest("INVALID_VALUE", "Value must be of type " + type);
        }
    }
}
