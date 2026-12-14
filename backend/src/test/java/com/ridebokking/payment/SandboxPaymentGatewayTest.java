package com.ridebokking.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ridebokking.config.AppProperties;
import org.junit.jupiter.api.Test;

/** The payment simulator may run on TESTING and DEV only; production must refuse to start with it. */
class SandboxPaymentGatewayTest {

    private static AppProperties env(String env) { return new AppProperties(env, null, null, null, null, null); }

    @Test
    void startsOnTestingAndDev() {
        assertEquals("SANDBOX_SIMULATOR", new SandboxPaymentGateway(env("testing")).name());
        assertEquals("SANDBOX_SIMULATOR", new SandboxPaymentGateway(env("dev")).name());
    }

    @Test
    void refusesProductionAndUnknownEnvironments() {
        for (String e : new String[] {"production", "prod", "", null}) {
            var ex = assertThrows(IllegalStateException.class, () -> new SandboxPaymentGateway(env(e)));
            assertTrue(ex.getMessage().contains("testing and DEV"));
        }
    }

    @Test
    void onlyTheSimulatorProofIsAccepted() {
        var g = new SandboxPaymentGateway(env("dev"));
        assertTrue(g.verify(new Payment(), "sbx_pay_abc", "SANDBOX-OK"));
        assertFalse(g.verify(new Payment(), "pay_real123", "SANDBOX-OK"));
        assertFalse(g.verify(new Payment(), "sbx_pay_abc", "forged"));
    }
}
