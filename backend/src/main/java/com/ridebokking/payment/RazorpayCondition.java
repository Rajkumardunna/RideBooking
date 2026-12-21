package com.ridebokking.payment;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * When the Razorpay adapter is created:
 * <ul>
 *   <li>RB_PAYMENT_PROVIDER=RAZORPAY (as before; the keys are then required), or</li>
 *   <li>RB_PAYMENT_PROVIDER=NONE (the DEV default) and both Razorpay keys are set.</li>
 * </ul>
 * Whether customers are actually offered Razorpay is decided by the Admin switch {@code payment.razorpay.enabled}
 * (see {@link PaymentService}), so the owner can turn it on/off without changing server settings.
 */
public class RazorpayCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        return matches(context.getEnvironment());
    }

    static boolean matches(Environment env) {
        String provider = env.getProperty("rb.payment.provider", "").trim();
        if ("RAZORPAY".equalsIgnoreCase(provider)) return true;
        return "NONE".equalsIgnoreCase(provider)
                && !env.getProperty("rb.payment.razorpay.key-id", "").isBlank()
                && !env.getProperty("rb.payment.razorpay.key-secret", "").isBlank();
    }
}
