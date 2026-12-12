package com.ridebokking.auth;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One login on one device. Used for device history, logout and "log out other devices". */
@Entity
@Table(name = "user_sessions")
@Getter @Setter @NoArgsConstructor
public class UserSession {
    @Id
    private UUID id;
    private Long userId;
    private String refreshTokenHash;
    private String deviceId;
    private String deviceName;
    private String platform;
    private String ipAddress;
    private String pushToken;
    private Instant createdAt = Instant.now();
    private Instant lastSeenAt = Instant.now();
    private Instant expiresAt;
    private Instant revokedAt;

    public boolean isActive() { return revokedAt == null && expiresAt.isAfter(Instant.now()); }
}
