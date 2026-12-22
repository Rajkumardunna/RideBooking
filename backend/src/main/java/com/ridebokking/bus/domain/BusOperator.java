package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "bus_operators")
@Getter @Setter @NoArgsConstructor
public class BusOperator {
    public static final String PENDING = "PENDING", APPROVED = "APPROVED", REJECTED = "REJECTED", SUSPENDED = "SUSPENDED";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String legalName;
    private String contactPhone;
    private String email;
    private String gstNumber;
    private String status = PENDING;
    private String statusReason;
    private boolean supportsTransfer;
    private BigDecimal ratingAvg = BigDecimal.ZERO;
    private int ratingCount;
    private Long ownerUserId;
    /** City the operator is based in. A City Admin of this city may approve or reject the operator. */
    private Long baseCityId;
    /** Commission on RideBooking ticket sales for this operator; null = the system setting bus.commission.percent. */
    private java.math.BigDecimal commissionPercent;
    /** true = the operator charges and pays its own GST (e.g. a company): RideBooking adds no ticket GST. */
    private boolean chargesOwnGst;
    private Instant createdAt = Instant.now();
    private Instant approvedAt;
}
