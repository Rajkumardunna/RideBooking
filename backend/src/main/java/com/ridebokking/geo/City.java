package com.ridebokking.geo;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "cities")
@Getter @Setter @NoArgsConstructor
public class City {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String state;
    /** Country name, e.g. India (default for cities created before V12). */
    private String country = "India";
    /** District inside the state; empty for cities created before V12 until an admin edits them. */
    private String district;
    private String code;
    private BigDecimal latitude;
    private BigDecimal longitude;
    private String defaultLanguage = "en";
    private boolean popular;
    private boolean active = true;
    private boolean busEnabled = true;
    private boolean friendlyRideEnabled = true;
    private boolean localRideEnabled;
    private Instant createdAt = Instant.now();
}
