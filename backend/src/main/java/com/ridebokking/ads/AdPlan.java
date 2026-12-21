package com.ridebokking.ads;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** An ad plan businesses can buy on "Promote my business" (Weekly, Monthly ...). Prices are set by Super Admin. */
@Entity
@Table(name = "ad_plans")
@Getter @Setter @NoArgsConstructor
public class AdPlan {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private int days;
    private BigDecimal price;
    private boolean active = true;
    /** Ads on this plan may add a video (Super Admin can keep video for a costlier plan only). */
    private boolean videoAllowed = true;
    private int sortOrder;
    private Instant createdAt = Instant.now();
    private Instant updatedAt;
}
