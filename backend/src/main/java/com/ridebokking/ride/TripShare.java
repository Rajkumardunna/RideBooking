package com.ridebokking.ride;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "trip_shares")
@Getter @Setter @NoArgsConstructor
public class TripShare {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String token;
    private Long userId;
    private String rideType;
    private Long rideId;
    private String contactName;
    private String contactPhone;
    private Instant expiresAt;
    private Instant revokedAt;
    private Instant createdAt = Instant.now();

    /** Link for the contact: the customer website's /share/{token} page (not stored). Null when RB_PUBLIC_CUSTOMER_WEB_URL is not set. */
    @jakarta.persistence.Transient
    private String shareUrl;
}
