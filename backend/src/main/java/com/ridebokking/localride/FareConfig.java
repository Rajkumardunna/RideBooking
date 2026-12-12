package com.ridebokking.localride;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Admin pricing for one vehicle type in one city. Bike, Auto and Cab each have their own row. */
@Entity
@Table(name = "fare_configs")
@Getter @Setter @NoArgsConstructor
public class FareConfig {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long cityId;
    private String vehicleType;
    private BigDecimal baseFare;
    private BigDecimal perKm;
    private BigDecimal perMinute;
    private BigDecimal minimumFare;
    private BigDecimal bookingFee = BigDecimal.ZERO;
    private BigDecimal peakMultiplier = BigDecimal.ONE;
    private String peakHours;
    private BigDecimal nightMultiplier = BigDecimal.ONE;
    private LocalTime nightStart;
    private LocalTime nightEnd;
    private BigDecimal waitingPerMinute = BigDecimal.ZERO;
    private int freeWaitingMinutes = 3;
    private BigDecimal discountPercent = BigDecimal.ZERO;
    private BigDecimal customerCancelFee = BigDecimal.ZERO;
    private int freeCancelSeconds = 120;
    private BigDecimal driverCancelPenalty = BigDecimal.ZERO;
    private boolean active = true;
    /** Service hours (India time). Both empty = open all day. End before start means it runs past midnight. */
    private LocalTime serviceStart;
    private LocalTime serviceEnd;
    private Long updatedBy;
    private Instant updatedAt = Instant.now();

    public boolean isOpenAt(LocalTime t) {
        if (serviceStart == null || serviceEnd == null || serviceStart.equals(serviceEnd)) return true;
        return serviceStart.isBefore(serviceEnd) ? !t.isBefore(serviceStart) && t.isBefore(serviceEnd)
                : !t.isBefore(serviceStart) || t.isBefore(serviceEnd);
    }

    /** "06:00-23:00", or null when open all day. */
    public String serviceHoursText() {
        return serviceStart == null || serviceEnd == null || serviceStart.equals(serviceEnd) ? null : serviceStart + "-" + serviceEnd;
    }
}
