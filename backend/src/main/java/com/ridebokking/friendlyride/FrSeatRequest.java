package com.ridebokking.friendlyride;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A passenger's request for seats, with the price negotiation state. */
@Entity
@Table(name = "fr_seat_requests")
@Getter @Setter @NoArgsConstructor
public class FrSeatRequest {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long tripId;
    private Long passengerUserId;
    private int seats;
    private BigDecimal currentPricePerSeat;
    private BigDecimal agreedPricePerSeat;
    private String lastOfferBy; // PASSENGER, DRIVER
    private int rounds = 1;
    private String status;      // PENDING (driver to answer), COUNTERED (passenger to answer), ACCEPTED, REJECTED, CANCELLED, EXPIRED
    private Instant offerExpiresAt;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();
    @Version
    private int version;
}
