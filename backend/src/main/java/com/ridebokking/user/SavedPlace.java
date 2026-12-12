package com.ridebokking.user;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A place the customer saved (Home, Work, ...) for quick pickup and drop selection. */
@Entity
@Table(name = "saved_places")
@Getter @Setter @NoArgsConstructor
public class SavedPlace {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long userId;
    private String label;
    private String address;
    private double latitude;
    private double longitude;
    private Instant createdAt = Instant.now();
}
