package com.ridebokking.driver;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "subscription_plans")
@Getter @Setter @NoArgsConstructor
public class SubscriptionPlan {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String vehicleType;
    private String name;
    private BigDecimal amount;
    private int durationDays;
    private int trialDays;
    private boolean active = true;
    private Instant createdAt = Instant.now();
}
