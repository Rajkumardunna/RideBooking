package com.ridebokking.payment;

import java.math.BigDecimal;

/** A payment provider (sandbox simulator, Razorpay, ...). */
public interface PaymentGateway {
    String name();

    /** Creates an order at the provider and returns the provider order id. */
    String createOrder(Payment payment);

    /** Checks the provider's proof (signature) that the payment succeeded. */
    boolean verify(Payment payment, String providerPaymentId, String signature);

    /** Starts a refund at the provider and returns the provider refund id. Throws on failure. */
    String refund(Payment payment, BigDecimal amount);
}
