package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "insurance_partners")
@Getter @Setter @NoArgsConstructor
public class InsurancePartner {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String licenceNumber;
    private boolean apiConfigured;
    private boolean active;
    private Instant createdAt = Instant.now();
}
