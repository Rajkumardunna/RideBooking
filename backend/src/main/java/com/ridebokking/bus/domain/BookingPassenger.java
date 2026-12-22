package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One passenger = one seat = one ticket (with its own ticket number and QR code). */
@Entity
@Table(name = "booking_passengers")
@Getter @Setter @NoArgsConstructor
public class BookingPassenger {
    public static final String PENDING = "PENDING", CONFIRMED = "CONFIRMED", CANCELLED = "CANCELLED",
            TRANSFERRED = "TRANSFERRED", EXPIRED = "EXPIRED";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long bookingId;
    private Long tripId;
    private Long tripSeatId;
    private String seatNumber;
    private Long holderUserId;
    private String name;
    private int age;
    private String gender;
    private String assistance = "NONE";
    private boolean lowerBerthPref;
    private BigDecimal fare;
    private BigDecimal paidAmount = BigDecimal.ZERO;
    private String status = PENDING;
    private String ticketNo;
    private String qrToken;
    private boolean qrValid;
    private Instant boardedAt;
    private Long boardedBy;
    private BigDecimal refundAmount = BigDecimal.ZERO;
    /** This ticket's part of the booking's convenience fee and its GST (not in paidAmount), and how much of it was refunded. */
    private BigDecimal feeShare = BigDecimal.ZERO;
    private BigDecimal feeGstShare = BigDecimal.ZERO;
    private BigDecimal feeRefundAmount = BigDecimal.ZERO;
    /** This ticket's part of the GST on the fare (not in paidAmount), and how much of it was refunded. */
    private BigDecimal ticketGstShare = BigDecimal.ZERO;
    private BigDecimal ticketGstRefundAmount = BigDecimal.ZERO;
    /** Part of the birthday discount RideBooking pays the operator for this ticket (0 when the operator bears it). */
    private BigDecimal birthdayTopup = BigDecimal.ZERO;
    private Instant cancelledAt;
    private Instant createdAt = Instant.now();
    @Version
    private int version;
}
