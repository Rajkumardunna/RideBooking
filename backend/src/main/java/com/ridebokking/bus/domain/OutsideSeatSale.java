package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A seat the operator sold outside RideBooking and marked here (fee basis). Released seats carry releasedAt and cost nothing. */
@Entity
@Table(name = "outside_seat_sales")
@Getter @Setter @NoArgsConstructor
public class OutsideSeatSale {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long operatorId;
    private Long tripId;
    private String seatNumber;
    private String outsideRef;
    private String channel;
    private Instant departureAt;
    private Instant heldAt = Instant.now();
    private Instant releasedAt;
}
