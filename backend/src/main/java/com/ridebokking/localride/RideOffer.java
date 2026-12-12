package com.ridebokking.localride;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One ride request shown to one driver, with a time limit. */
@Entity
@Table(name = "ride_offers")
@Getter @Setter @NoArgsConstructor
public class RideOffer {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long rideId;
    private Long driverUserId;
    private BigDecimal distanceKm;
    private String status; // OFFERED, ACCEPTED, REJECTED, EXPIRED, CANCELLED
    private Instant offeredAt = Instant.now();
    private Instant expiresAt;
    private Instant respondedAt;
}
