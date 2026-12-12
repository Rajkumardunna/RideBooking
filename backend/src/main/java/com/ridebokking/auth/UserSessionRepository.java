package com.ridebokking.auth;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {
    List<UserSession> findByUserIdOrderByLastSeenAtDesc(Long userId);
    Optional<UserSession> findByRefreshTokenHash(String hash);

    @Modifying
    @Query("update UserSession s set s.revokedAt = :now where s.userId = :userId and s.revokedAt is null")
    int revokeAll(Long userId, Instant now);

    @Query("select s.pushToken from UserSession s where s.userId = :userId and s.revokedAt is null and s.pushToken is not null")
    List<String> activePushTokens(Long userId);
}
