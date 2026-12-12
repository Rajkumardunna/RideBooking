package com.ridebokking.driver;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One money line for a driver. Plus = platform owes driver. Minus = driver owes platform / already has the cash. */
@Entity
@Table(name = "driver_ledger")
@Getter @Setter @NoArgsConstructor
public class LedgerEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long driverUserId;
    private String entryType;
    private BigDecimal amount;
    private String paymentMode = "NA";
    private String rideType;
    private Long rideId;
    private String reference;
    private String note;
    private boolean settleable = true;
    private Long settlementId;
    private Long createdBy;
    private Instant createdAt = Instant.now();
}
