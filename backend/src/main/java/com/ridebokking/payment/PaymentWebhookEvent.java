package com.ridebokking.payment;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One provider webhook delivery, stored so the same event is never processed twice. */
@Entity
@Table(name = "payment_webhook_events")
@Getter @Setter @NoArgsConstructor
public class PaymentWebhookEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String provider;
    private String eventId;
    private String eventType;
    private String status;
    private String detail;
    private Instant receivedAt = Instant.now();
}
