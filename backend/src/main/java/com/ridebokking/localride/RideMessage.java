package com.ridebokking.localride;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One in-ride chat message of a LocalRide (customer <-> driver). */
@Entity
@Table(name = "ride_messages")
@Getter @Setter @NoArgsConstructor
public class RideMessage {
    public static final String CUSTOMER = "CUSTOMER";
    public static final String DRIVER = "DRIVER";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long rideId;
    private Long senderUserId;
    private String senderRole;
    private String body;
    private Instant createdAt = Instant.now();
}
