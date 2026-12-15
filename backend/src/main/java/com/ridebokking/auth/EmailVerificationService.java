package com.ridebokking.auth;

import com.ridebokking.common.ApiException;
import com.ridebokking.common.Refs;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.config.AppProperties;
import com.ridebokking.notification.ChannelSender;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Email verification with single-use links (only the SHA-256 of the token is stored; 24 h expiry; a resend
 * cancels older links; at most 5 per hour). Delivery is reported truthfully: EMAIL when an SMTP provider took it,
 * TEST when no provider exists on a testing/DEV server (the link is then readable only through the key- or
 * admin-protected DEV lookup), and an error in production without a provider.
 */
@Service
public class EmailVerificationService {

    public interface TokenRepository extends JpaRepository<EmailVerificationToken, Long> {
        Optional<EmailVerificationToken> findByTokenHash(String tokenHash);
        long countByUserIdAndCreatedAtAfter(Long userId, Instant after);

        @Modifying
        @Query("update EmailVerificationToken t set t.consumedAt = :now where t.userId = :userId and t.consumedAt is null")
        int invalidateOpen(Long userId, Instant now);
    }

    public record SendResult(String delivery, String email, int validHours) {}

    static final Duration VALID = Duration.ofHours(24);

    private final TokenRepository tokens;
    private final UserRepository users;
    private final AppProperties props;
    private final AuditService audit;
    private final ChannelSender email;
    private final String linkBase;
    /** DEV/testing only: newest link per email, in memory, for the protected DEV lookup. */
    private final Map<String, String> devLinks = new ConcurrentHashMap<>();

    public EmailVerificationService(TokenRepository tokens, UserRepository users, AppProperties props, AuditService audit,
                                    List<ChannelSender> senders,
                                    @Value("${rb.public.customer-web-url:}") String customerWebUrl) {
        this.tokens = tokens;
        this.users = users;
        this.props = props;
        this.audit = audit;
        this.email = senders.stream().filter(s -> "EMAIL".equals(s.channel()) && !NotificationService.TEST_PROVIDER.equals(s.providerName()))
                .findFirst().orElse(null);
        this.linkBase = customerWebUrl == null ? "" : customerWebUrl.replaceAll("/+$", "");
    }

    @Transactional
    public SendResult send(Long userId) {
        User u = users.findById(userId).orElseThrow(() -> ApiException.unauthorized("Please log in"));
        if (u.getEmail() == null || u.getEmail().isBlank()) throw ApiException.badRequest("EMAIL_MISSING", "Add an email address first");
        if (u.isEmailVerified()) throw ApiException.conflict("EMAIL_ALREADY_VERIFIED", "This email is already verified");
        if (tokens.countByUserIdAndCreatedAtAfter(userId, Instant.now().minus(Duration.ofHours(1))) >= 5) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "EMAIL_LIMIT", "Too many verification emails. Please try after one hour.");
        }
        if (email == null && !props.isNonProduction()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_DELIVERY_UNAVAILABLE", "We cannot send emails right now. Please try later.");
        }
        tokens.invalidateOpen(userId, Instant.now());
        String token = Refs.token(32);
        EmailVerificationToken t = new EmailVerificationToken();
        t.setUserId(userId);
        t.setEmail(u.getEmail());
        t.setTokenHash(AuthService.sha256(token));
        t.setExpiresAt(Instant.now().plus(VALID));
        tokens.save(t);
        String link = (linkBase.isEmpty() ? "" : linkBase) + "/verify-email?token=" + token;
        String delivery;
        if (email != null) {
            try {
                email.send(u, "Verify your RideBooking email",
                        "Hello " + u.getFullName() + ",\n\nPlease confirm your email address: " + link
                                + "\n\nThe link works for 24 hours. If you did not ask for this, ignore this email.");
            } catch (RuntimeException e) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_DELIVERY_FAILED", "The email could not be sent. Please try again later.");
            }
            delivery = "EMAIL";
        } else {
            devLinks.put(u.getEmail().toLowerCase(), token);
            delivery = "TEST";
        }
        audit.record(userId, "EMAIL_VERIFICATION_SENT", "USER", userId, null, delivery, null);
        return new SendResult(delivery, u.getEmail(), (int) VALID.toHours());
    }

    @Transactional
    public void verify(String token) {
        EmailVerificationToken t = token == null ? null : tokens.findByTokenHash(AuthService.sha256(token.trim())).orElse(null);
        if (t == null || t.getConsumedAt() != null || t.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.badRequest("EMAIL_TOKEN_INVALID", "This link is wrong, used or expired. Ask for a new one.");
        }
        User u = users.findById(t.getUserId()).orElseThrow(() -> ApiException.badRequest("EMAIL_TOKEN_INVALID", "This link is no longer valid"));
        t.setConsumedAt(Instant.now());
        tokens.save(t);
        if (u.getEmail() == null || !u.getEmail().equalsIgnoreCase(t.getEmail())) {
            throw ApiException.badRequest("EMAIL_TOKEN_INVALID", "The email address changed after this link was sent. Ask for a new one.");
        }
        u.setEmailVerified(true);
        u.setUpdatedAt(Instant.now());
        users.save(u);
        devLinks.remove(u.getEmail().toLowerCase());
        audit.record(u.getId(), "EMAIL_VERIFIED", "USER", u.getId(), null, null, null);
    }

    /** DEV lookup (caller already authorised by DevOtpController rules). */
    Optional<String> devToken(String emailAddress) {
        return props.isNonProduction() && emailAddress != null ? Optional.ofNullable(devLinks.get(emailAddress.toLowerCase())) : Optional.empty();
    }
}
