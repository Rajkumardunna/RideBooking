package com.ridebokking.payment;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "refunds")
@Getter @Setter @NoArgsConstructor
public class Refund {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String refundRef;
    private Long paymentId;
    private BigDecimal amount;
    private String reason;
    private String status;
    private String providerRefundId;
    private Long initiatedBy;
    private Instant createdAt = Instant.now();
    private Instant processedAt;
}
