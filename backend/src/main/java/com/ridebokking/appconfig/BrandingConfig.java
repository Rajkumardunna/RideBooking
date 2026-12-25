package com.ridebokking.appconfig;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.settings.SettingsService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * One place for official branding text and splash animation settings. Values come from Super Admin settings
 * (categories BRANDING and SPLASH); every change needs a reason and is audit-logged by {@link SettingsService}.
 * Text left as "-" is not sent, so the app shows its built-in text in the user's language.
 */
@Component
public class BrandingConfig {

    public static final String APP_NAME = "RideBooking";
    /** Service display names (one place; used by app-config). */
    public static final Map<String, String> SERVICES = Map.of("BUS", "BookTheBus", "FRIENDLY", "FriendlyRide", "LOCAL", "LocalRide");
    static final List<String> SERVICE_ORDER = List.of("BUS", "FRIENDLY", "LOCAL");
    static final List<String> TEXT_KEYS = List.of("tagline", "devotional", "journey_tagline");
    static final List<String> LANGS = List.of("te", "hi");
    public static final Set<String> VEHICLES = Set.of("CAR", "BUS", "BIKE", "AUTO");
    static final Set<String> ROUTE_STYLES = Set.of("DASHED", "SOLID", "GLOW");
    static final Set<String> REDUCED_MOTION = Set.of("STATIC", "FADE");
    static final Set<String> LOW_END = Set.of("SIMPLE", "STATIC");
    static final int MAX_TEXT = 120;
    /** Parts of the day for the splash headline and line (Admin: splash.text.<part>.greeting / .line). */
    static final List<String> DAY_PARTS = List.of("morning", "afternoon", "evening", "night");
    static final int MAX_BLESSINGS_TEXT = 4000;

    private final SettingsService settings;

    public BrandingConfig(SettingsService settings) { this.settings = settings; }

    public Map<String, Object> branding() {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("appName", text("branding.app_name", APP_NAME));
        List<Map<String, String>> services = new ArrayList<>();
        for (String code : SERVICE_ORDER) services.add(Map.of("code", code, "name", SERVICES.get(code)));
        b.put("services", services);
        // Overrides only: {"tagline": {"*": "...", "te": "..."}}. Missing = built-in translated text.
        Map<String, Map<String, String>> overrides = new LinkedHashMap<>();
        for (String k : TEXT_KEYS) {
            Map<String, String> o = new LinkedHashMap<>();
            String all = text("branding." + k, null);
            if (all != null) o.put("*", all);
            for (String l : LANGS) {
                String v = text("branding." + k + "." + l, null);
                if (v != null) o.put(l, v);
            }
            if (!o.isEmpty()) overrides.put(camel(k), o);
        }
        b.put("text", overrides);
        b.put("showDevotional", settings.getBool("branding.devotional.enabled", true));
        return b;
    }

    /** The "Developed by" line for the website, app and portals; empty = turned off (Admin > Website content > Footer). */
    public String developerCredit() {
        return settings.getBool("branding.developer_credit.enabled", true) ? text("branding.developer_credit", "") : "";
    }

    public Map<String, Object> splash() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("enabled", settings.getBool("splash.animation.enabled", true));
        s.put("durationMs", Math.max(1500, Math.min(6000, settings.getInt("splash.animation.duration_ms", 2600))));
        s.put("vehicles", vehicles(settings.getString("splash.animation.vehicles", "CAR,BUS,BIKE,AUTO")));
        s.put("routeStyle", oneOf(settings.getString("splash.animation.route_style", "DASHED"), ROUTE_STYLES, "DASHED"));
        s.put("reducedMotion", oneOf(settings.getString("splash.animation.reduced_motion", "STATIC"), REDUCED_MOTION, "STATIC"));
        s.put("lowEndFallback", oneOf(settings.getString("splash.animation.low_end_fallback", "SIMPLE"), LOW_END, "SIMPLE"));
        // Super Admin splash words; only values that were set ("-" = the app's built-in words).
        Map<String, Object> words = new LinkedHashMap<>();
        for (String part : DAY_PARTS) {
            Map<String, String> p = new LinkedHashMap<>();
            String g = text("splash.text." + part + ".greeting", null), l = text("splash.text." + part + ".line", null);
            if (g != null) p.put("greeting", g);
            if (l != null) p.put("line", l);
            if (!p.isEmpty()) words.put(part, p);
        }
        List<String> blessings = blessings(text("splash.text.blessings", null));
        if (!blessings.isEmpty()) words.put("blessings", blessings);
        s.put("text", words);
        return s;
    }

    /** Checks a branding/splash value before it is saved (called from settings update). Other keys: no check. */
    public static void validate(String key, String v) {
        if (key.startsWith("splash.text.")) {
            boolean list = key.equals("splash.text.blessings");
            int max = list ? MAX_BLESSINGS_TEXT : MAX_TEXT;
            if (v.isEmpty() || v.length() > max || v.chars().anyMatch(c -> c < 32 || c == '<' || c == '>')) {
                throw ApiException.badRequest("INVALID_BRANDING_TEXT", "Use 1 to " + max + " characters without < or > (\"-\" = built-in text)");
            }
            if (list && !v.equals("-") && blessings(v).stream().anyMatch(b -> b.length() > MAX_TEXT)) {
                throw ApiException.badRequest("INVALID_BRANDING_TEXT", "Each blessing can have up to " + MAX_TEXT + " characters; separate them with |");
            }
            if (list && !v.equals("-") && blessings(v).isEmpty()) {
                throw ApiException.badRequest("INVALID_BRANDING_TEXT", "Write at least one blessing, separated by |");
            }
            return;
        }
        if (key.startsWith("branding.") && !key.equals("branding.devotional.enabled")) {
            if (v.isEmpty() || v.length() > MAX_TEXT || v.chars().anyMatch(c -> c < 32 || c == '<' || c == '>')) {
                throw ApiException.badRequest("INVALID_BRANDING_TEXT", "Use 1 to " + MAX_TEXT + " characters without < or > (\"-\" = built-in text)");
            }
            if (key.equals("branding.developer_credit") && v.equals("-")) throw ApiException.badRequest("INVALID_BRANDING_TEXT", "Write the developer line, or turn it off with branding.developer_credit.enabled");
            if (key.equals("branding.app_name") && v.equals("-")) throw ApiException.badRequest("INVALID_BRANDING_TEXT", "The brand name cannot be empty");
        }
        switch (key) {
            case "splash.animation.duration_ms" -> {
                int ms = Integer.parseInt(v);
                if (ms < 1500 || ms > 6000) throw ApiException.badRequest("INVALID_VALUE", "Use 1500 to 6000 milliseconds");
            }
            case "splash.animation.vehicles" -> {
                List<String> list = vehicles(v);
                if (list.isEmpty() || list.size() != v.split(",").length) throw ApiException.badRequest("INVALID_VALUE", "Use CAR, BUS, BIKE, AUTO separated by commas");
            }
            case "splash.animation.route_style" -> must(v, ROUTE_STYLES);
            case "splash.animation.reduced_motion" -> must(v, REDUCED_MOTION);
            case "splash.animation.low_end_fallback" -> must(v, LOW_END);
            default -> { }
        }
    }

    private static void must(String v, Set<String> allowed) {
        if (!allowed.contains(v.toUpperCase())) throw ApiException.badRequest("INVALID_VALUE", "Allowed: " + String.join(", ", new java.util.TreeSet<>(allowed)));
    }

    /** Blessing lines from "a | b | c": trimmed, empty parts dropped. */
    static List<String> blessings(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String p : raw.split("\\|")) {
            String b = p.trim();
            if (!b.isEmpty()) out.add(b);
        }
        return out;
    }

    static List<String> vehicles(String raw) {
        List<String> out = new ArrayList<>();
        for (String p : raw.split(",")) {
            String v = p.trim().toUpperCase();
            if (VEHICLES.contains(v) && !out.contains(v)) out.add(v);
        }
        return out;
    }

    private static String oneOf(String v, Set<String> allowed, String fallback) {
        String u = v == null ? "" : v.trim().toUpperCase();
        return allowed.contains(u) ? u : fallback;
    }

    private String text(String key, String fallback) {
        String v = settings.getString(key, "-");
        return v == null || v.isBlank() || v.equals("-") ? fallback : v.trim();
    }

    private static String camel(String k) {
        StringBuilder sb = new StringBuilder();
        boolean up = false;
        for (char c : k.toCharArray()) {
            if (c == '_') { up = true; continue; }
            sb.append(up ? Character.toUpperCase(c) : c);
            up = false;
        }
        return sb.toString();
    }
}
