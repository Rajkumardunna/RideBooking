package com.ridebokking.bus.service;

import com.ridebokking.bus.domain.Bus;
import com.ridebokking.common.ApiException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Names of bus facilities (Admin > Settings, bus.amenity.labels), written as "CODE=Name, CODE=Name". */
public final class AmenityLabels {
    public static final String SETTING = "bus.amenity.labels";
    private static final int MAX_NAME = 40;
    private static final Map<String, String> DEFAULTS = Map.of("WIFI", "Wi-Fi", "CHARGING", "Charging point", "WATER", "Water bottle",
            "BLANKET", "Blanket", "READING_LIGHT", "Reading light", "AC", "AC", "TOILET", "Toilet", "ENTERTAINMENT", "Entertainment", "GPS", "GPS tracking");

    private AmenityLabels() {}

    /** One name for every known code; a code missing from the setting keeps its normal name. */
    public static Map<String, String> of(String setting) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String code : Bus.AMENITIES) out.put(code, DEFAULTS.getOrDefault(code, code));
        if (setting == null) return out;
        for (String part : setting.split(",")) {
            int eq = part.indexOf('=');
            if (eq < 1) continue;
            String code = part.substring(0, eq).trim().toUpperCase(Locale.ROOT);
            String name = part.substring(eq + 1).trim();
            if (out.containsKey(code) && !name.isEmpty()) out.put(code, name);
        }
        return out;
    }

    public static void validate(String setting) {
        for (String part : setting.split(",")) {
            int eq = part.indexOf('=');
            String code = eq < 1 ? "" : part.substring(0, eq).trim().toUpperCase(Locale.ROOT);
            String name = eq < 1 ? "" : part.substring(eq + 1).trim();
            if (!Bus.AMENITIES.contains(code) || name.isEmpty() || name.length() > MAX_NAME) {
                throw ApiException.badRequest("INVALID_VALUE", "Write CODE=Name separated by commas, for example READING_LIGHT=Reading light. Codes: "
                        + String.join(", ", Bus.AMENITIES) + ". A name has 1 to " + MAX_NAME + " letters.");
            }
        }
    }
}
