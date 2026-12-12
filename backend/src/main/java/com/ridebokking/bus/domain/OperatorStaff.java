package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "operator_staff")
@Getter @Setter @NoArgsConstructor
public class OperatorStaff {
    public static final String OWNER = "OWNER", MANAGER = "MANAGER", BOOKING_STAFF = "BOOKING_STAFF", BOARDING_STAFF = "BOARDING_STAFF";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long operatorId;
    private Long userId;
    private String staffRole;
    private boolean active = true;
    private Instant createdAt = Instant.now();
}
