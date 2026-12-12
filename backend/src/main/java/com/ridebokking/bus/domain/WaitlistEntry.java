package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "waitlist_entries")
@Getter @Setter @NoArgsConstructor
public class WaitlistEntry {
    public static final String WAITING = "WAITING", OFFERED = "OFFERED", ACCEPTED = "ACCEPTED", EXPIRED = "EXPIRED", CANCELLED = "CANCELLED";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long tripId;
    private Long userId;
    private int seatsRequested;
    private int priority;
    private String status = WAITING;
    private String offeredSeats;
    private Instant offeredAt;
    private Instant offerExpiresAt;
    private Long bookingId;
    private Instant createdAt = Instant.now();
    @Version
    private int version;
}
