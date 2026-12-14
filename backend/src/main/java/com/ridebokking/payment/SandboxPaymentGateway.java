package com.ridebokking.payment;

import com.ridebokking.common.Refs;
import com.ridebokking.config.AppProperties;
import java.math.BigDecimal;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * TESTING and DEV payment simulator. No real money moves. It exists so the full booking,
 * cancellation and refund flows can be tested before a real gateway account is approved.
 * It refuses to start in production (any environment other than testing or dev).
 * The tester chooses success or failure in the app ("Sandbox payment" screen).
 */
@Component
@ConditionalOnProperty(name = "rb.payment.provider", havingValue = "SANDBOX_SIMULATOR")
public class SandboxPaymentGateway implements PaymentGateway {

    public SandboxPaymentGateway(AppProperties props) {
        if (!props.isNonProduction()) {
            throw new IllegalStateException("SANDBOX_SIMULATOR payment provider is allowed only in the testing and DEV environments");
        }
    }

    @Override public String name() { return "SANDBOX_SIMULATOR"; }

    @Override public String createOrder(Payment payment) { return "sbx_order_" + Refs.token(9); }

    /** In the sandbox the "signature" is the fixed text SANDBOX-OK. */
    @Override public boolean verify(Payment payment, String providerPaymentId, String signature) {
        return "SANDBOX-OK".equals(signature) && providerPaymentId != null && providerPaymentId.startsWith("sbx_pay_");
    }

    @Override public String refund(Payment payment, BigDecimal amount) { return "sbx_rfnd_" + Refs.token(9); }
}
