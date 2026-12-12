package com.ridebokking.driver;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "driver_bonuses")
@Getter @Setter @NoArgsConstructor
public class DriverBonus {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long planId;
    private Long driverUserId;
    private int ridesCounted;
    private String status; // IN_PROGRESS, ELIGIBLE, APPROVED, PAID, REJECTED
    private BigDecimal amount;
    private Long approvedBy;
    private Instant approvedAt;
    private Instant paidAt;
    private String note;
    private Instant updatedAt = Instant.now();
}
