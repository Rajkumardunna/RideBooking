package com.ridebokking.driver;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Set;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A driver's vehicle. Vehicle approval is separate from driver approval. */
@Entity
@Table(name = "vehicles")
@Getter @Setter @NoArgsConstructor
public class Vehicle {
    public static final Set<String> TYPES = Set.of("BIKE", "AUTO", "CAB", "CAR");
    public static final Set<String> LOCAL_TYPES = Set.of("BIKE", "AUTO", "CAB");

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long ownerUserId;
    private String vehicleType;
    private String registrationNumber;
    private String make;
    private String model;
    private String color;
    private int seats;
    private String status = "PENDING";
    private String reviewNote;
    private Long reviewedBy;
    private Instant reviewedAt;
    private Instant createdAt = Instant.now();

    public boolean isApproved() { return "APPROVED".equals(status); }
}
