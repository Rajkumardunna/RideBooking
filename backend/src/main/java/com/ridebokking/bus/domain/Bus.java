package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "buses")
@Getter @Setter @NoArgsConstructor
public class Bus {
    /** Facilities a bus may offer. Only those set by the operator are shown. */
    public static final List<String> AMENITIES = List.of("WIFI", "CHARGING", "WATER", "BLANKET", "READING_LIGHT", "AC", "TOILET", "ENTERTAINMENT", "GPS");

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long operatorId;
    private String registrationNumber;
    private String name;
    private boolean ac;
    private String seatType;
    private Long layoutId;
    private String amenities = "";
    private boolean gpsEnabled;
    /** Seats sold on RideBooking, comma separated; null = every seat (the rest stay with the operator). */
    private String appSeats;
    private boolean active = true;
    private Instant createdAt = Instant.now();

    public List<String> amenityList() {
        return amenities == null || amenities.isBlank() ? List.of() : Arrays.stream(amenities.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
