package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "saved_passengers")
@Getter @Setter @NoArgsConstructor
public class SavedPassenger {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long userId;
    private String name;
    private int age;
    private String gender;
    private String assistance = "NONE";
    private Instant createdAt = Instant.now();
}
