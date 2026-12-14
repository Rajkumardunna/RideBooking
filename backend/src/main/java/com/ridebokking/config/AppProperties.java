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

    /** Hosted, internet-reachable DEV environment (Spring profile "dev"). */
    public boolean isDev() { return "dev".equalsIgnoreCase(env); }

    /** Local testing or hosted DEV. Test-only features (TEST / LOG OTP, sandbox helpers) need this. */
    public boolean isNonProduction() { return isTesting() || isDev(); }

    /** Name shown to apps and admins: TESTING, DEV or PRODUCTION. Anything unknown counts as PRODUCTION. */
    public String environmentLabel() { return isTesting() ? "TESTING" : isDev() ? "DEV" : "PRODUCTION"; }

    public record Jwt(String secret, int accessMinutes, int refreshDays) {}

    public record Db(boolean embedded, String embeddedDataDir, int embeddedPort, boolean embeddedClean,
                     String embeddedDatabase, boolean embeddedFreshDatabase, String embeddedTemplateDir) {}

    public record Payment(String provider) {}

    /**
     * OTP delivery and limits. {@code mode} is TEST, SMS, LOG or DISABLED (see OtpPolicy). TEST and LOG are refused
     * outside the testing and dev environments. {@code testStrategy} is FIXED (every TEST code is testFixedCode) or
     * GENERATED (random code, readable only through the key-protected DEV OTP lookup). {@code devAccessKey} protects
     * that lookup; empty turns it off.
     */
    public record Otp(int length, int validMinutes, int maxAttempts, String testFixedCode,
                      String mode, String testStrategy, int resendCooldownSeconds, int maxSendsPerHour,
                      String devAccessKey) {}

    public record Upload(String dir, long maxBytes) {}
}
