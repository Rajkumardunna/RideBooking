package com.ridebokking.ads;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A banner ad on the customer app home and customer website home (Super Admin managed). */
@Entity
@Table(name = "home_banners")
@Getter @Setter @NoArgsConstructor
public class HomeBanner {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String title;
    private String imageUrl;
    private String linkUrl;
    private String advertiser;
    private Long cityId;
    private String service = "ALL";
    private int sortOrder;
    private Instant validFrom;
    private Instant validTo;
    private boolean active = true;
    private long clickCount;
    private Long createdBy;
    private Instant createdAt = Instant.now();
    private Instant updatedAt;
}
