package com.ridebokking.friendlyride;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** An intercity carpool trip offered by a driver. */
@Entity
@Table(name = "fr_trips")
@Getter @Setter @NoArgsConstructor
public class FrTrip {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long driverUserId;
    private Long vehicleId;
    private Long fromCityId;
    private Long toCityId;
    private String fromText;
    private String toText;
    private Instant departureAt;
    private int totalSeats;
    private int availableSeats;
    private BigDecimal seatPrice;
    private BigDecimal distanceKm;
    private String status; // OPEN, FULL, STARTED, COMPLETED, CANCELLED
    private String notes;
    private String cancelReason;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();
    @Version
    private int version;
}
