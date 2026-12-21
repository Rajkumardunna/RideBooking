package com.ridebokking.ads;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * An ad a business bought on the customer website ("Promote my business").
 * Payment: UNPAID -> SUBMITTED (advertiser says "I have paid", optional UTR/screenshot) -> CONFIRMED by Super Admin,
 * or PAY_REJECTED (money not found; the advertiser can send the details again). After an ad is rejected the money
 * is REFUND_DUE until Admin marks it REFUNDED.
 * Review: PENDING -> APPROVED (a home banner is made for the dates) or REJECTED (with a reason).
 */
@Entity
@Table(name = "advertiser_ads")
@Getter @Setter @NoArgsConstructor
public class AdvertiserAd {
    public static final String UNPAID = "UNPAID", SUBMITTED = "SUBMITTED", CONFIRMED = "CONFIRMED", PAY_REJECTED = "PAY_REJECTED",
            REFUND_DUE = "REFUND_DUE", REFUNDED = "REFUNDED";
    public static final String PENDING = "PENDING", APPROVED = "APPROVED", REJECTED = "REJECTED";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long userId;
    private String businessName;
    private String contactPhone;
    private String title;
    private String subtitle;
    private String imageUrl;
    /** Optional video (uploaded MP4 or YouTube link); the photo stays as its cover. */
    private String videoUrl;
    /** NONE, WHATSAPP, CALL, WEBSITE or MAPS. */
    private String linkType = "NONE";
    private String linkValue;
    private Long cityId;
    private Long planId;
    private String planName;
    private int days;
    private LocalDate startDate;
    private LocalDate endDate;
    private BigDecimal price;
    private BigDecimal gstPercent = BigDecimal.ZERO;
    private BigDecimal gstAmount = BigDecimal.ZERO;
    private BigDecimal total;
    private String paymentStatus = UNPAID;
    private String paymentUtr;
    private String paymentApp;
    @JsonIgnore
    private String paymentProof;
    private Instant paymentSubmittedAt;
    private Long paymentCheckedBy;
    private Instant paymentCheckedAt;
    private String paymentNote;
    private String reviewStatus = PENDING;
    private String rejectReason;
    private Long reviewedBy;
    private Instant reviewedAt;
    private Long bannerId;
    /** Edits made after approval. The first one goes live at once; later ones wait for Admin (edit_status PENDING). */
    private int editCount;
    /** null, PENDING (waiting for Admin) or REJECTED (the last edit was not accepted; the old ad keeps showing). */
    private String editStatus;
    private String editRejectReason;
    private Instant editRequestedAt;
    private String pendingTitle;
    private String pendingSubtitle;
    private String pendingImageUrl;
    private String pendingVideoUrl;
    private String pendingLinkType;
    private String pendingLinkValue;
    private Long pendingCityId;
    private LocalDate pendingStartDate;
    private Instant createdAt = Instant.now();
    private Instant updatedAt;

    /** Reference shown to the advertiser and in the UPI payment note, e.g. AD-000042. */
    public String getRef() { return id == null ? null : String.format("AD-%06d", id); }

    public boolean isHasProof() { return paymentProof != null; }
}
