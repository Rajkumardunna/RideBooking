package com.ridebokking.auth;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface OtpCodeRepository extends JpaRepository<OtpCode, Long> {
    Optional<OtpCode> findFirstByPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(String phone, String purpose);
    long countByPhoneAndCreatedAtAfter(String phone, Instant after);

    /** Marks every unused code for this number and purpose as used (a resend invalidates older codes). */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("update OtpCode o set o.consumedAt = :now where o.phone = :phone and o.purpose = :purpose and o.consumedAt is null")
    int invalidateOpen(String phone, String purpose, Instant now);
}
