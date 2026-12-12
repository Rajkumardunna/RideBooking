package com.ridebokking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings that come from application.yml / environment variables (not from the database).
 * Business rules that Admin can change live are in system_settings instead (see SettingsService).
 */
@ConfigurationProperties(prefix = "rb")
public record AppProperties(
        String env,
        Jwt jwt,
        Db db,
        Payment payment,
        Otp otp,
        Upload upload
) {
    public boolean isTesting() { return "testing".equalsIgnoreCase(env); }

    public record Jwt(String secret, int accessMinutes, int refreshDays) {}

    public record Db(boolean embedded, String embeddedDataDir, int embeddedPort, boolean embeddedClean,
                     String embeddedDatabase, boolean embeddedFreshDatabase, String embeddedTemplateDir) {}

    public record Payment(String provider) {}

    /** In testing, OTP is also written to the server log and the fixed test code is accepted for test accounts. */
    public record Otp(int length, int validMinutes, int maxAttempts, String testFixedCode) {}

    public record Upload(String dir, long maxBytes) {}
}
