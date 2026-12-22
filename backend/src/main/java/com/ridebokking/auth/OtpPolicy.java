package com.ridebokking.auth;

import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.config.AppProperties;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The OTP rules in force. Environment variables (application.yml) set the starting values and the safety limits;
 * Super Admin may change mode and limits in system settings (category AUTH), but a database value that the
 * environment does not allow is ignored: TEST and LOG never work in production, whatever the database says.
 */
@Component
public class OtpPolicy {

    private static final Logger log = LoggerFactory.getLogger(OtpPolicy.class);

    public enum Mode { TEST, SMS, LOG, DISABLED }

    public enum TestStrategy { FIXED, GENERATED }

    public static final String KEY_MODE = "otp.mode";
    public static final String KEY_VALID_MINUTES = "otp.valid_minutes";
    public static final String KEY_MAX_ATTEMPTS = "otp.max_attempts";
    public static final String KEY_RESEND_COOLDOWN = "otp.resend_cooldown_seconds";
    public static final String KEY_MAX_SENDS_PER_HOUR = "otp.max_sends_per_hour";
    public static final String KEY_SHOW_CODE_ON_SCREEN = "otp.show_code_on_screen";

    public static final String KEY_SHOW_ADMIN_CODE = "otp.show_admin_code_on_screen";
    public static final String KEY_ADMIN_TWO_STEP = "auth.admin_two_step_enabled";

    /** Effective values for one request. */
    public record Effective(Mode mode, TestStrategy testStrategy, int length, int validMinutes, int maxAttempts,
                            int resendCooldownSeconds, int maxSendsPerHour) {}

    private final AppProperties props;
    private final SettingsService settings;
    private final Mode envMode;
    private final TestStrategy strategy;

    @org.springframework.beans.factory.annotation.Value("${RB_ADMIN_TWO_STEP_OFF:false}")
    private boolean twoStepOff;

    public OtpPolicy(AppProperties props, SettingsService settings) {
        this.props = props;
        this.settings = settings;
        AppProperties.Otp o = props.otp();
        this.envMode = parseMode(o.mode(), Mode.SMS);
        if (!allowedModes().contains(envMode)) {
            throw new IllegalStateException("RB_OTP_MODE=" + envMode + " is not allowed in the " + props.environmentLabel()
                    + " environment. Use SMS or DISABLED.");
        }
        if (o.length() < 4 || o.length() > 8) throw new IllegalStateException("rb.otp.length must be 4 to 8");
        TestStrategy s = "FIXED".equalsIgnoreCase(o.testStrategy()) ? TestStrategy.FIXED : TestStrategy.GENERATED;
        if (s == TestStrategy.FIXED && !validFixedCode(o.testFixedCode(), o.length())) {
            log.warn("RB_OTP_TEST_STRATEGY=FIXED but RB_OTP_TEST_CODE is missing or not {} digits; using GENERATED codes.", o.length());
            s = TestStrategy.GENERATED;
        }
        this.strategy = s;
        if (!props.isNonProduction() && o.devAccessKey() != null && !o.devAccessKey().isBlank()) {
            log.warn("RB_DEV_ACCESS_KEY is set in {}: it is ignored there. Remove it.", props.environmentLabel());
        }
        log.info("OTP mode {} (environment {})", envMode, props.environmentLabel());
    }

    /**
     * Whether a TEST-mode code may be returned to the sign-in screen. Always false in production; on testing and
     * DEV servers it follows the Super Admin setting otp.show_code_on_screen (default on).
     */
    public boolean showCodeOnScreen() {
        return props.isNonProduction() && settings.getBool(KEY_SHOW_CODE_ON_SCREEN, true);
    }

    /** The same for admin accounts: a separate setting, default off, because the code opens an admin account. */
    public boolean showAdminCodeOnScreen() {
        return showCodeOnScreen() && settings.getBool(KEY_SHOW_ADMIN_CODE, false);
    }

    /**
     * Admin accounts need password + code. RB_ADMIN_TWO_STEP_OFF=true on the server is the way back in when SMS
     * stops working and no admin is signed in.
     */
    public boolean adminTwoStep() {
        return !twoStepOff && settings.getBool(KEY_ADMIN_TWO_STEP, false);
    }

    /** Modes the environment permits. Production: SMS and DISABLED only. */
    public Set<Mode> allowedModes() {
        return props.isNonProduction() ? EnumSet.allOf(Mode.class) : EnumSet.of(Mode.SMS, Mode.DISABLED);
    }

    public Effective current() {
        AppProperties.Otp o = props.otp();
        Mode mode = envMode;
        String db = settings.getString(KEY_MODE, "");
        if (db != null && !db.isBlank() && !"ENV".equalsIgnoreCase(db.trim())) {
            Mode m = parseMode(db, null);
            if (m != null && allowedModes().contains(m)) mode = m;
            else log.warn("Ignoring system setting {}={} (not allowed in {})", KEY_MODE, db, props.environmentLabel());
        }
        int valid = clamp(settings.getInt(KEY_VALID_MINUTES, o.validMinutes()), 1, 30);
        int attempts = clamp(settings.getInt(KEY_MAX_ATTEMPTS, o.maxAttempts()), 1, 10);
        int cooldown = clamp(settings.getInt(KEY_RESEND_COOLDOWN, o.resendCooldownSeconds()), 10, 600);
        int perHour = clamp(settings.getInt(KEY_MAX_SENDS_PER_HOUR, o.maxSendsPerHour()), 1, 20);
        return new Effective(mode, strategy, o.length(), valid, attempts, cooldown, perHour);
    }

    /** The fixed TEST code, or null when the strategy is GENERATED. Never logged, never returned by an API. */
    String fixedTestCode() {
        return strategy == TestStrategy.FIXED ? props.otp().testFixedCode() : null;
    }

    /** True when the key-protected DEV OTP lookup may answer. */
    public boolean devLookupEnabled() {
        String k = props.otp().devAccessKey();
        return props.isNonProduction() && k != null && k.length() >= 12;
    }

    /** What Super Admin sees (no secrets). */
    public Map<String, Object> describe() {
        Effective e = current();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("environment", props.environmentLabel());
        m.put("mode", e.mode().name());
        m.put("environmentMode", envMode.name());
        m.put("allowedModes", allowedModes().stream().map(Enum::name).toList());
        m.put("testStrategy", e.mode() == Mode.TEST ? e.testStrategy().name() : null);
        m.put("length", e.length());
        m.put("validMinutes", e.validMinutes());
        m.put("maxAttempts", e.maxAttempts());
        m.put("resendCooldownSeconds", e.resendCooldownSeconds());
        m.put("maxSendsPerHour", e.maxSendsPerHour());
        m.put("devLookupEnabled", devLookupEnabled());
        return m;
    }

    /** For the admin setting: ENV is accepted as "use the server setting" (returned as the environment mode). */
    public static Mode parseModeOrNull(String v) { return parseMode(v, null); }

    static Mode parseMode(String v, Mode fallback) {
        if (v == null || v.isBlank()) return fallback;
        try {
            return Mode.valueOf(v.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            if (fallback == null) return null;
            throw new IllegalStateException("Unknown OTP mode " + v + " (use TEST, SMS, LOG or DISABLED)");
        }
    }

    private static boolean validFixedCode(String c, int length) {
        return c != null && c.length() == length && c.chars().allMatch(Character::isDigit);
    }

    private static int clamp(int v, int min, int max) { return Math.max(min, Math.min(max, v)); }
}
