package com.ridebokking.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ridebokking.common.settings.SettingsService;
import com.ridebokking.config.AppProperties;
import org.junit.jupiter.api.Test;

/** Environment safety rules of OtpPolicy, without a database (settings return their defaults). */
class OtpPolicyTest {

    /** SettingsService stand-in: no stored values, so every read returns the default. */
    static final class NoSettings extends SettingsService {
        NoSettings() { super(null, null); }
        @Override public String getString(String key, String d) { return d; }
        @Override public int getInt(String key, int d) { return d; }
    }

    static AppProperties props(String env, String mode, String strategy, String fixed) {
        return new AppProperties(env, null, null, null,
                new AppProperties.Otp(6, 5, 5, fixed, mode, strategy, 30, 5, ""), null);
    }

    @Test
    void productionRefusesTestAndLogModes() {
        assertThatThrownBy(() -> new OtpPolicy(props("production", "TEST", "FIXED", "123456"), new NoSettings()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("not allowed");
        assertThatThrownBy(() -> new OtpPolicy(props("production", "LOG", null, null), new NoSettings()))
                .isInstanceOf(IllegalStateException.class);
        OtpPolicy p = new OtpPolicy(props("production", "SMS", null, null), new NoSettings());
        assertThat(p.allowedModes()).containsExactlyInAnyOrder(OtpPolicy.Mode.SMS, OtpPolicy.Mode.DISABLED);
        assertThat(p.devLookupEnabled()).isFalse();
    }

    @Test
    void unknownEnvironmentCountsAsProduction() {
        assertThatThrownBy(() -> new OtpPolicy(props("staging-typo", "TEST", null, null), new NoSettings()))
                .isInstanceOf(IllegalStateException.class);
        assertThat(props("whatever", "SMS", null, null).environmentLabel()).isEqualTo("PRODUCTION");
        assertThat(props("dev", "SMS", null, null).environmentLabel()).isEqualTo("DEV");
    }

    @Test
    void devAllowsTestModeWithFixedCode() {
        OtpPolicy p = new OtpPolicy(props("dev", "TEST", "FIXED", "482913"), new NoSettings());
        assertThat(p.current().mode()).isEqualTo(OtpPolicy.Mode.TEST);
        assertThat(p.fixedTestCode()).isEqualTo("482913");
    }

    @Test
    void fixedStrategyWithoutAValidCodeFallsBackToGenerated() {
        OtpPolicy p = new OtpPolicy(props("dev", "TEST", "FIXED", "12"), new NoSettings());
        assertThat(p.current().testStrategy()).isEqualTo(OtpPolicy.TestStrategy.GENERATED);
        assertThat(p.fixedTestCode()).isNull();
    }
}
