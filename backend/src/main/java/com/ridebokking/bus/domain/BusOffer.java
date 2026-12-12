package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "bus_offers")
@Getter @Setter @NoArgsConstructor
public class BusOffer {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String code;
    private String title;
    private String description;
    private String offerType;
    private String discountType;
    private BigDecimal discountValue;
    private BigDecimal maxDiscount;
    private BigDecimal minAmount = BigDecimal.ZERO;
    private int minPassengers = 1;
    private Long routeId;
    private Long operatorId;
    private Instant validFrom;
    private Instant validTo;
    private Integer usageLimitTotal;
    private int usageLimitPerUser = 1;
    private int usedCount;
    private boolean cashback;
    private boolean active = true;
    private Instant createdAt = Instant.now();
    @Version
    private int version;
}
