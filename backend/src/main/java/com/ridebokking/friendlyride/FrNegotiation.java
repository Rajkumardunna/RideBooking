package com.ridebokking.friendlyride;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One step in the price negotiation history. */
@Entity
@Table(name = "fr_negotiations")
@Getter @Setter @NoArgsConstructor
public class FrNegotiation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long requestId;
    private Long byUserId;
    private String byRole;  // PASSENGER, DRIVER, SYSTEM
    private String action;  // OFFER, COUNTER, ACCEPT, REJECT, CANCEL, EXPIRE
    private BigDecimal pricePerSeat;
    private Instant createdAt = Instant.now();
}
