package com.ridebokking.ride;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ratings")
@Getter @Setter @NoArgsConstructor
public class Rating {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String rideType;
    private Long rideId;
    private Long fromUserId;
    private Long toUserId;
    private int rating;
    private String comment;
    private Instant createdAt = Instant.now();
}
