package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "trip_seats")
@Getter @Setter @NoArgsConstructor
public class TripSeat {
    public static final String AVAILABLE = "AVAILABLE", LOCKED = "LOCKED", BOOKED = "BOOKED", BLOCKED = "BLOCKED";
    public static final String BY_QUOTA = "QUOTA", BY_OUTSIDE = "OUTSIDE";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long tripId;
    private String seatNumber;
    private String deck;
    private int rowNo;
    private int colNo;
    private String seatType;
    private String position;
    private boolean ladiesOnly;
    private String status = AVAILABLE;
    private Long lockedByUserId;
    private Instant lockExpiresAt;
    private BigDecimal lockedFare;
    private Long bookingId;
    /** Why a BLOCKED seat is blocked: QUOTA (operator keeps it), OUTSIDE (sold on the operator's website or counter), null (trip cancelled). */
    private String blockedBy;
    /** The operator's own booking number for a seat sold outside (optional). */
    private String outsideRef;
    @Version
    private int version;

    public boolean lockActiveFor(Long userId) {
        return LOCKED.equals(status) && userId.equals(lockedByUserId) && lockExpiresAt != null && lockExpiresAt.isAfter(Instant.now());
    }

    public boolean isFreeFor(Long userId) {
        if (AVAILABLE.equals(status)) return true;
        if (LOCKED.equals(status)) {
            boolean expired = lockExpiresAt == null || lockExpiresAt.isBefore(Instant.now());
            if (expired) return true; // an expired hold (even of an unpaid booking) can be taken
            return bookingId == null && userId.equals(lockedByUserId);
        }
        return false;
    }

    public void release() {
        status = AVAILABLE;
        lockedByUserId = null;
        lockExpiresAt = null;
        lockedFare = null;
        bookingId = null;
        blockedBy = null;
        outsideRef = null;
    }

    /** True for a seat the operator keeps or sold outside (it can give it back to RideBooking). */
    public boolean heldByOperator() {
        return BLOCKED.equals(status) && (BY_QUOTA.equals(blockedBy) || BY_OUTSIDE.equals(blockedBy));
    }
}
