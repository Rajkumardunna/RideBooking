package com.ridebokking.payment;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** When the Razorpay adapter is created (the Admin switch then decides if customers see it). */
class RazorpayConditionTest {

    private static boolean created(String provider, String keyId, String keySecret) {
        MockEnvironment env = new MockEnvironment();
        if (provider != null) env.setProperty("rb.payment.provider", provider);
        if (keyId != null) env.setProperty("rb.payment.razorpay.key-id", keyId);
        if (keySecret != null) env.setProperty("rb.payment.razorpay.key-secret", keySecret);
        return RazorpayCondition.matches(env);
    }

    @Test
    void providerRazorpayAlwaysCreatesItAsBefore() {
        assertThat(created("RAZORPAY", "rzp_test_x", "s")).isTrue();
        assertThat(created("RAZORPAY", null, null)).isTrue(); // the adapter itself then refuses to start without keys
    }

    @Test
    void providerNoneCreatesItOnlyWhenBothKeysAreSet() {
        assertThat(created("NONE", "rzp_test_x", "s")).isTrue();
        assertThat(created("NONE", "rzp_test_x", "")).isFalse();
        assertThat(created("NONE", "", "s")).isFalse();
        assertThat(created("NONE", null, null)).isFalse();
    }

    @Test
    void sandboxAndUnsetProviderNeverCreateIt() {
        assertThat(created("SANDBOX_SIMULATOR", "rzp_test_x", "s")).isFalse();
        assertThat(created(null, "rzp_test_x", "s")).isFalse();
    }
}
