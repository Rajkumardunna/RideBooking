package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "cancellation_rules")
@Getter @Setter @NoArgsConstructor
public class CancellationRule {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long operatorId;
    private int hoursBeforeMin;
    private int refundPercent;
    private boolean active = true;
}
