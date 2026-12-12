package com.ridebokking.bus.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "bus_search_history")
@Getter @Setter @NoArgsConstructor
public class SearchHistory {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long userId;
    private Long fromCityId;
    private Long toCityId;
    private LocalDate journeyDate;
    private Instant createdAt = Instant.now();
}
