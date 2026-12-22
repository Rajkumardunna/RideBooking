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

    /** Signs out every other device; the session that made the change stays. */
    @Modifying
    @Query("update UserSession s set s.revokedAt = :now where s.userId = :userId and s.id <> :keep and s.revokedAt is null")
    int revokeOthers(Long userId, UUID keep, Instant now);

    @Query("select s.pushToken from UserSession s where s.userId = :userId and s.revokedAt is null and s.pushToken is not null")
    List<String> activePushTokens(Long userId);

    /** Firebase said the token is no longer valid (app removed or token replaced): forget it. */
    @Modifying
    @org.springframework.transaction.annotation.Transactional
    @Query("update UserSession s set s.pushToken = null where s.pushToken = :token")
    void clearPushToken(String token);

    /** The phone registered this token on a new login: remove it from older sessions (no duplicate pushes). */
    @Modifying
    @org.springframework.transaction.annotation.Transactional
    @Query("update UserSession s set s.pushToken = null where s.pushToken = :token and s.id <> :keep")
    void clearPushTokenOnOtherSessions(String token, UUID keep);
}
