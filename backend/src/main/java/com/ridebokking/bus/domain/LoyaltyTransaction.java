package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "loyalty_transactions")
@Getter @Setter @NoArgsConstructor
public class LoyaltyTransaction {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long userId;
    private int points;
    private String txnType;
    private String reference;
    private int remaining;
    private Instant expiresAt;
    private Instant createdAt = Instant.now();
}
