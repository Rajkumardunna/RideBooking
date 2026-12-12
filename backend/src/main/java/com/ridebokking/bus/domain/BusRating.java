package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "bus_ratings")
@Getter @Setter @NoArgsConstructor
public class BusRating {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long bookingId;
    private Long userId;
    private Long operatorId;
    private Long tripId;
    private int rating;
    private String comment;
    private Instant createdAt = Instant.now();
}
