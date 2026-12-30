package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "operator_settlements")
@Getter @Setter @NoArgsConstructor
public class OperatorSettlement {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long operatorId;
    private LocalDate periodStart;
    private LocalDate periodEnd;
    private BigDecimal grossAmount;
    private BigDecimal commissionAmount;
    private BigDecimal refundAmount;
    private BigDecimal netAmount;
    private BigDecimal commissionPercent;
    private int outsideSeats;
    private BigDecimal outsideSeatFee = BigDecimal.ZERO;
    private BigDecimal apiFee = BigDecimal.ZERO;
    /** Birthday discounts paid by RideBooking, added to the operator's money. */
    private BigDecimal birthdayTopup = BigDecimal.ZERO;
    /** Ticket money without commission because of the launch offer (part of gross - refunds + top-up). */
    private BigDecimal launchFreeAmount = BigDecimal.ZERO;
    /** Monthly fee per bus for this period; busFeeDays = buses x days charged (launch-offer days are free). */
    private BigDecimal busFee = BigDecimal.ZERO;
    private int busFeeDays;
    private String status = "PENDING";
    private String note;
    private Instant createdAt = Instant.now();
    private Instant processedAt;
}
