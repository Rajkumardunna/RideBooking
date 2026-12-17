package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "bus_trips")
@Getter @Setter @NoArgsConstructor
public class BusTrip {
    public static final String SCHEDULED = "SCHEDULED", BOARDING = "BOARDING", DEPARTED = "DEPARTED",
            ARRIVED = "ARRIVED", DELAYED = "DELAYED", CANCELLED = "CANCELLED";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long routeId;
    private Long busId;
    private Long operatorId;
    private Long fromCityId;
    private Long toCityId;
    private Instant departureAt;
    private Instant arrivalAt;
    private BigDecimal baseFare;
    private String status = SCHEDULED;
    private int delayMinutes;
    private String statusMessage;
    private Double currentLat;
    private Double currentLng;
    private Instant locationUpdatedAt;
    private boolean reminderSent;
    private String cancelReason;
    /** The operator's own id for this trip (Partner API), optional. */
    private String externalRef;
    /** Unpublished trips are hidden from customer search and cannot be booked. Existing bookings stay valid. */
    private boolean published = true;
    private Instant createdAt = Instant.now();
    @Version
    private int version;

    /** New bookings are allowed only before departure and while the trip is not departed/cancelled. */
    public boolean isBookable() {
        return published && (SCHEDULED.equals(status) || DELAYED.equals(status) || BOARDING.equals(status)) && departureAt.isAfter(Instant.now());
    }

    public int durationMinutes() { return (int) java.time.Duration.between(departureAt, arrivalAt).toMinutes(); }
}
