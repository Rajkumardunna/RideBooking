package com.ridebokking.driver;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "verification_documents")
@Getter @Setter @NoArgsConstructor
public class VerificationDocument {
    public static final Set<String> DRIVER_TYPES = Set.of("IDENTITY", "DRIVING_LICENCE");
    public static final Set<String> VEHICLE_TYPES = Set.of("VEHICLE_RC", "INSURANCE", "PERMIT", "FITNESS");

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String ownerType;
    private Long ownerId;
    private Long userId;
    private String docType;
    private String docNumber;
    @JsonIgnore
    private String storedName;
    private String originalName;
    private String contentType;
    private long fileSize;
    private LocalDate expiresOn;
    private String status = "SUBMITTED";
    private String reviewNote;
    private Long reviewedBy;
    private Instant reviewedAt;
    private Instant expiryAlertSentAt;
    private Instant createdAt = Instant.now();

    /** Valid = approved and not expired today. */
    public boolean isValidOn(LocalDate day) {
        return "APPROVED".equals(status) && (expiresOn == null || !expiresOn.isBefore(day));
    }
}
