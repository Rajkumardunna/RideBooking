package com.ridebokking.notification;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "notifications")
@Getter @Setter @NoArgsConstructor
public class Notification {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long userId;
    private String code;
    private String channel;
    private String title;
    private String body;
    private String status;
    private String provider;
    private String failureReason;
    private Instant createdAt = Instant.now();
    private Instant sentAt;
    private Instant readAt;
}
