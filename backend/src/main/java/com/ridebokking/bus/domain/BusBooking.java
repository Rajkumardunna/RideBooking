package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "bus_bookings")
@Getter @Setter @NoArgsConstructor
public class BusBooking {
    public static final String PENDING_PAYMENT = "PENDING_PAYMENT", CONFIRMED = "CONFIRMED",
            PARTIALLY_CANCELLED = "PARTIALLY_CANCELLED", CANCELLED = "CANCELLED", EXPIRED = "EXPIRED", FAILED = "FAILED";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String bookingRef;
    private Long userId;
    private Long tripId;
    private String status;
    private String source = "DIRECT";
    private Long boardingStopId;
    private Long droppingStopId;
    private BigDecimal baseAmount;
    private Long offerId;
    private String offerCode;
    private BigDecimal offerDiscount = BigDecimal.ZERO;
    private int cashbackPoints;
    private Long corporateAccountId;
    private BigDecimal corporateDiscount = BigDecimal.ZERO;
    private BigDecimal birthdayDiscount = BigDecimal.ZERO;
    /** The birthday (year) the discount was for, how many of its tickets were used (0 = given back), and who pays: PLATFORM or OPERATOR. */
    private Integer birthdayYear;
    private int birthdayTickets;
    private String birthdayPaidBy = "OPERATOR";
    private int loyaltyPointsUsed;
    private BigDecimal loyaltyDiscount = BigDecimal.ZERO;
    private BigDecimal totalAmount;
    private BigDecimal refundedAmount = BigDecimal.ZERO;
    /** Convenience fee and GST on it (RideBooking's money, not the operator's). Included in totalAmount. */
    private BigDecimal convenienceFee = BigDecimal.ZERO;
    private BigDecimal feeGstPercent = BigDecimal.ZERO;
    private BigDecimal feeGstAmount = BigDecimal.ZERO;
    /** SINGLE, CGST_SGST or IGST, as it was when booked. */
    private String feeGstSplit = "SINGLE";
    /** GST on the ticket fare (collected to pay the government, not the operator's money). Included in totalAmount. */
    private BigDecimal ticketGstPercent = BigDecimal.ZERO;
    private BigDecimal ticketGstAmount = BigDecimal.ZERO;
    private String ticketGstSplit = "SINGLE";
    private String contactPhone;
    private String contactEmail;
    private Long paymentId;
    private Instant createdAt = Instant.now();
    private Instant expiresAt;
    private Instant confirmedAt;
    private Instant cancelledAt;
    /** Random token for the booking-level ticket (one link and one QR for all seats). */
    private String ticketToken;
    @Version
    private int version;

    @PrePersist
    void newTicketToken() { if (ticketToken == null) ticketToken = com.ridebokking.common.Refs.token(24); }

    public boolean isActiveTicketBooking() { return CONFIRMED.equals(status) || PARTIALLY_CANCELLED.equals(status); }
}
