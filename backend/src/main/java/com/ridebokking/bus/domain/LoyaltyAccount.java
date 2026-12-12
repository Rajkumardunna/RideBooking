package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "loyalty_accounts")
@Getter @Setter @NoArgsConstructor
public class LoyaltyAccount {
    @Id
    private Long userId;
    private int pointsBalance;
    private Instant updatedAt = Instant.now();
    @Version
    private int version;
}
