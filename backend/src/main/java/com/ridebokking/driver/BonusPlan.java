package com.ridebokking.driver;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "bonus_plans")
@Getter @Setter @NoArgsConstructor
public class BonusPlan {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String vehicleType;
    private Long cityId;
    private String name;
    private int rideTarget;
    private BigDecimal bonusAmount;
    private BigDecimal minRating;
    private LocalDate validFrom;
    private LocalDate validTo;
    private boolean active = true;
    private Instant createdAt = Instant.now();
}
