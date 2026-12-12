package com.ridebokking.driver;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "settlements")
@Getter @Setter @NoArgsConstructor
public class Settlement {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long driverUserId;
    private String cycle;
    private Instant periodEnd;
    private BigDecimal amount;
    private int entryCount;
    private String status; // PENDING, PROCESSING, COMPLETED, FAILED
    private String reference;
    private String failureReason;
    private Instant processedAt;
    private Long updatedBy;
    private Instant createdAt = Instant.now();
}
