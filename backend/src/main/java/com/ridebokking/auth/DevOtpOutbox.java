package com.ridebokking.auth;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * TEST mode with GENERATED codes keeps the newest plain code here, in memory only, until it expires or is used,
 * so an authorised tester can read it with the DEV OTP lookup. Never filled in production; never stored in the database.
 */
@Component
public class DevOtpOutbox {

    record Entry(String code, Instant expiresAt) {}

    private final Map<String, Entry> codes = new ConcurrentHashMap<>();

    void put(String phone, String purpose, String code, Instant expiresAt) {
        if (codes.size() > 10_000) codes.clear(); // memory safety
        codes.put(key(phone, purpose), new Entry(code, expiresAt));
    }

    void remove(String phone, String purpose) { codes.remove(key(phone, purpose)); }

    Optional<Entry> get(String phone, String purpose) {
        Entry e = codes.get(key(phone, purpose));
        if (e == null) return Optional.empty();
        if (e.expiresAt().isBefore(Instant.now())) { codes.remove(key(phone, purpose)); return Optional.empty(); }
        return Optional.of(e);
    }

    private static String key(String phone, String purpose) { return phone + "|" + purpose; }
}
