package com.ridebokking.driver;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Driver mode of a user account. The same user stays a customer too. */
@Entity
@Table(name = "driver_profiles")
@Getter @Setter @NoArgsConstructor
public class DriverProfile {
    public static final String DRAFT = "DRAFT";
    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String MORE_INFO = "MORE_INFO";
    public static final String SUSPENDED = "SUSPENDED";

    @Id
    private Long userId;
    private String status = DRAFT;
    private Long cityId;
    private boolean online;
    private Double currentLat;
    private Double currentLng;
    private Instant locationUpdatedAt;
    private Long activeVehicleId;
    private BigDecimal ratingAvg = BigDecimal.ZERO;
    private int ratingCount;
    private String settlementCycle = "WEEKLY";
    private boolean localrideBlocked;
    private boolean friendlyrideBlocked;
    private String restrictionReason;
    private String reviewNote;
    private Instant submittedAt;
    private Instant approvedAt;
    private boolean trialUsed;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();
    @Version
    private int version;

    public boolean isApproved() { return APPROVED.equals(status); }
}
