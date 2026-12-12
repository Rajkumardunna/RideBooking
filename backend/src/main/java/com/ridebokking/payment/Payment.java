package com.ridebokking.payment;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "payments")
@Getter @Setter @NoArgsConstructor
public class Payment {
    public static final String CREATED = "CREATED";
    public static final String SUCCESS = "SUCCESS";
    public static final String FAILED = "FAILED";
    public static final String REFUNDED = "REFUNDED";
    public static final String PARTIALLY_REFUNDED = "PARTIALLY_REFUNDED";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String paymentRef;
    private Long userId;
    private String purpose;
    private Long referenceId;
    private BigDecimal amount;
    private String currency = "INR";
    private String method;
    private String provider;
    private String providerOrderId;
    private String providerPaymentId;
    private String status;
    private String idempotencyKey;
    private BigDecimal refundedAmount = BigDecimal.ZERO;
    private String failureReason;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();
    @Version
    private int version;

    public BigDecimal refundable() { return amount.subtract(refundedAmount); }
}
