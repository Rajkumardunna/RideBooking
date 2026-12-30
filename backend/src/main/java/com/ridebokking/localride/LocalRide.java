package com.ridebokking.localride;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "local_rides")
@Getter @Setter @NoArgsConstructor
public class LocalRide {
    public static final String SEARCHING = "SEARCHING";
    public static final String ACCEPTED = "ACCEPTED";
    public static final String ARRIVED = "ARRIVED";
    public static final String STARTED = "STARTED";
    public static final String COMPLETED = "COMPLETED";
    public static final String CANCELLED_BY_CUSTOMER = "CANCELLED_BY_CUSTOMER";
    public static final String CANCELLED_BY_ADMIN = "CANCELLED_BY_ADMIN";
    public static final String NO_DRIVER = "NO_DRIVER";
    public static final Set<String> ACTIVE = Set.of(SEARCHING, ACCEPTED, ARRIVED, STARTED);

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String rideRef;
    private Long customerUserId;
    private Long driverUserId;
    private Long vehicleId;
    private String vehicleType;
    private Long cityId;
    private double pickupLat;
    private double pickupLng;
    private String pickupAddress;
    private double dropLat;
    private double dropLng;
    private String dropAddress;
    private BigDecimal estDistanceKm;
    private int estMinutes;
    private BigDecimal estFare;
    private BigDecimal finalDistanceKm;
    private Integer finalMinutes;
    private Integer waitingMinutes;
    private BigDecimal finalFare;
    private BigDecimal previousDues = BigDecimal.ZERO;
    private String fareBreakdown;
    /** Promised at booking: this customer's first ride is free, the driver bears it. Cap = most taken off (0 = the whole fare). */
    private boolean firstRideFree;
    @JsonIgnore
    private BigDecimal firstRideCap = BigDecimal.ZERO;
    private BigDecimal firstRideDiscount = BigDecimal.ZERO;
    private String paymentMethod;
    private String paymentStatus = "UNPAID";
    private Long paymentId;
    private String status;
    @JsonIgnore
    private String rideOtp;
    /** Wrong start OTPs typed by the driver since the last correct one or the last wait. */
    @JsonIgnore
    private int otpFailedCount;
    @JsonIgnore
    private Instant otpBlockedUntil;
    private int matchAttempts;
    private Instant requestedAt = Instant.now();
    private Instant acceptedAt;
    private Instant arrivedAt;
    private Instant startedAt;
    private Instant completedAt;
    private Instant cancelledAt;
    private String cancelledBy;
    private String cancelReason;
    private BigDecimal cancellationFee = BigDecimal.ZERO;
    private boolean feeSettled;
    private Long feeDriverUserId;
    @Version
    private int version;
}
