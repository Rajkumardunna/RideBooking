package com.ridebokking.geo;

import com.ridebokking.common.GeoUtils;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "service_areas")
@Getter @Setter @NoArgsConstructor
public class ServiceArea {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long cityId;
    private String name;
    private BigDecimal centerLat;
    private BigDecimal centerLng;
    private BigDecimal radiusKm;
    private boolean active = true;
    private Instant createdAt = Instant.now();

    public boolean contains(double lat, double lng) {
        return GeoUtils.distanceKm(centerLat.doubleValue(), centerLng.doubleValue(), lat, lng) <= radiusKm.doubleValue();
    }
}
