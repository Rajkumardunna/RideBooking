package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "resale_listings")
@Getter @Setter @NoArgsConstructor
public class ResaleListing {
    public static final String ACTIVE = "ACTIVE", LOCKED = "LOCKED", SOLD = "SOLD", CANCELLED = "CANCELLED", EXPIRED = "EXPIRED";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long passengerId;
    private Long bookingId;
    private Long tripId;
    private Long sellerUserId;
    private BigDecimal originalFare;
    private BigDecimal askingPrice;
    private BigDecimal platformFee;
    private BigDecimal sellerPayout;
    private String genderRestriction;
    private String status = ACTIVE;
    private Long buyerUserId;
    private String buyerName;
    private Integer buyerAge;
    private Instant lockedUntil;
    private Long paymentId;
    private Long newPassengerId;
    private String payoutStatus = "NONE";
    private Instant createdAt = Instant.now();
    private Instant soldAt;
    @Version
    private int version;
}
