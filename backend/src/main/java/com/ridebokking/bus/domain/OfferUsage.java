package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "offer_usages")
@Getter @Setter @NoArgsConstructor
public class OfferUsage {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long offerId;
    private Long userId;
    private Long bookingId;
    private BigDecimal amount;
    private Instant createdAt = Instant.now();
}
