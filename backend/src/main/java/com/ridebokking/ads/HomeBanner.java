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
    /** One line under the title (optional). */
    private String subtitle;
    /** Word on the card button, e.g. Book now (optional; apps show View). */
    private String buttonLabel;
    private String imageUrl;
    /** Optional video on top of the photo: /api/public/ad-videos/x.mp4 or a YouTube link (see AdVideos). */
    private String videoUrl;
    private String linkUrl;
    private String advertiser;
    private Long cityId;
    private String service = "ALL";
    private int sortOrder;
    private Instant validFrom;
    private Instant validTo;
    private boolean active = true;
    private long clickCount;
    /** Times the banner was sent to a home screen (app or website). */
    private long viewCount;
    /** Set when the banner came from a paid advertiser request (Promote my business). */
    private Long advertiserAdId;
    private Long createdBy;
    private Instant createdAt = Instant.now();
    private Instant updatedAt;
}
