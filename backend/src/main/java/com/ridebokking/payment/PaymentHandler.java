package com.ridebokking.payment;

/**
 * Each module that takes money registers one handler for its purpose (BUS_BOOKING, ...).
 * Called inside the payment transaction, while the payment row is locked.
 */
public interface PaymentHandler {
    String purpose();

    /**
     * Payment succeeded. Return true when the order was completed (seat confirmed, etc.).
     * Return false when it can no longer be completed (for example the seat lock expired and the seat
     * was taken): the payment is then refunded in full automatically.
     */
    boolean onSuccess(Payment payment);

    /** Payment failed or timed out: release whatever was held (seats, offers ...). */
    void onFailure(Payment payment);
}
