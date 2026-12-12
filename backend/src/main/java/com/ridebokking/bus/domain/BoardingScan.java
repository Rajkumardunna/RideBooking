package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "boarding_scans")
@Getter @Setter @NoArgsConstructor
public class BoardingScan {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long passengerId;
    private Long tripId;
    private Long scannedBy;
    private String result;
    private Instant createdAt = Instant.now();
}
