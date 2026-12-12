package com.ridebokking.localride;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ride_location_points")
@Getter @Setter @NoArgsConstructor
public class RideLocationPoint {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long rideId;
    private double lat;
    private double lng;
    private Instant recordedAt = Instant.now();
}
