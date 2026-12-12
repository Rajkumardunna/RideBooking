package com.ridebokking.auth;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "otp_codes")
@Getter @Setter @NoArgsConstructor
public class OtpCode {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String phone;
    private String purpose;
    private String codeHash;
    private int attempts;
    private Instant expiresAt;
    private Instant consumedAt;
    private Instant createdAt = Instant.now();
}
