package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "pricing_rules")
@Getter @Setter @NoArgsConstructor
public class PricingRule {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String ruleType;
    private Long operatorId;
    private Long routeId;
    private String seatType;
    private BigDecimal multiplier;
    private LocalDate startDate;
    private LocalDate endDate;
    private Integer minDaysBefore;
    private Integer maxHoursBefore;
    private boolean active = true;
    private Long createdBy;
    private Instant createdAt = Instant.now();
}
