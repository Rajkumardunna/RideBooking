package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "bus_routes")
@Getter @Setter @NoArgsConstructor
public class BusRoute {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long operatorId;
    private Long fromCityId;
    private Long toCityId;
    private int distanceKm;
    private int durationMinutes;
    private boolean active = true;
    private Instant createdAt = Instant.now();
}
