package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "corporate_accounts")
@Getter @Setter @NoArgsConstructor
public class CorporateAccount {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String gstNumber;
    private String billingEmail;
    private BigDecimal discountPercent = BigDecimal.ZERO;
    private boolean active = true;
    private Instant createdAt = Instant.now();
}
