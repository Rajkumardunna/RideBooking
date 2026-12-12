package com.ridebokking.driver;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "driver_subscriptions")
@Getter @Setter @NoArgsConstructor
public class DriverSubscription {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long driverUserId;
    private Long planId;
    private String kind;   // TRIAL, PAID, FREE_ACCESS, CUSTOM
    private String status; // PENDING_PAYMENT, ACTIVE, EXPIRED, CANCELLED
    private Instant startAt;
    private Instant endAt;
    private BigDecimal amount = BigDecimal.ZERO;
    private Long paymentId;
    private Long grantedBy;
    private String note;
    private boolean expiryNotified;
    private Instant createdAt = Instant.now();

    public boolean isActiveAt(Instant t) {
        return "ACTIVE".equals(status) && startAt != null && endAt != null && !startAt.isAfter(t) && endAt.isAfter(t);
    }
}
