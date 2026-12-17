package com.ridebokking.bus.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Partner API key of a bus operator. Only the SHA-256 hash is stored; the key itself is shown once. */
@Entity
@Table(name = "operator_api_keys")
@Getter @Setter @NoArgsConstructor
public class OperatorApiKey {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long operatorId;
    private String name;
    private String keyPrefix;
    @JsonIgnore
    private String keyHash;
    private Long createdBy;
    private Instant createdAt = Instant.now();
    private Instant lastUsedAt;
    private Instant revokedAt;
}
