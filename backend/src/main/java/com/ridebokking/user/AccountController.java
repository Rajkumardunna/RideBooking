package com.ridebokking.user;

import com.ridebokking.auth.AuthDtos.UserView;
import com.ridebokking.auth.AuthService;
import com.ridebokking.auth.UserSession;
import com.ridebokking.auth.UserSessionRepository;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.security.AuthUser;
import com.ridebokking.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** The logged-in user's own account: profile, preferences, devices, password and account deletion. */
@RestController
@RequestMapping("/api/me")
public class AccountController {

    private final UserRepository users;
    private final UserSessionRepository sessions;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    @org.springframework.beans.factory.annotation.Autowired
    private com.ridebokking.common.settings.SettingsService settings;

    private final com.ridebokking.auth.EmailVerificationService emailVerification;
    private final com.ridebokking.common.settings.SettingsService settings;

    public AccountController(UserRepository users, UserSessionRepository sessions, PasswordEncoder encoder, AuditService audit, com.ridebokking.auth.EmailVerificationService emailVerification,
                             com.ridebokking.common.settings.SettingsService settings) {
        this.settings = settings;
        this.emailVerification = emailVerification;
        this.users = users;
        this.sessions = sessions;
        this.encoder = encoder;
        this.audit = audit;
    }

    public record UpdateProfile(@Size(min = 2, max = 120) String fullName, @Email String email,
                                @Pattern(regexp = "MALE|FEMALE|OTHER") String gender, @Past LocalDate dateOfBirth,
                                @Pattern(regexp = "[a-z]{2,3}") String preferredLanguage,
                                @Pattern(regexp = "LIGHT|DARK|SYSTEM") String themeMode,
                                @Pattern(regexp = "TEAL|INDIGO|CORAL|AMBER|EMERALD") String accentColor) {}

    public record ChangePassword(@NotBlank String currentPassword, @NotBlank @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters") @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*[0-9]).*$", message = "Password needs at least one letter and one number") String newPassword) {}

    public record DeleteAccount(@NotBlank String password, String reason) {}

    public record SessionView(UUID id, String deviceName, String platform, String ipAddress, Instant createdAt,
                              Instant lastSeenAt, boolean active, boolean current) {}

    private User me() {
        return users.findById(CurrentUser.id()).orElseThrow(() -> ApiException.unauthorized("Please log in"));
    }

    @GetMapping
    public UserView get() {
        return AuthService.view(me());
    }

    @PutMapping
    @Transactional
    public UserView update(@Valid @RequestBody UpdateProfile req) {
        User u = me();
        if (req.fullName() != null) u.setFullName(req.fullName().trim());
        if (req.email() != null) {
            String email = req.email().isBlank() ? null : req.email().trim().toLowerCase();
            if (email != null && users.findByEmailIgnoreCase(email).filter(o -> !o.getId().equals(u.getId())).isPresent()) {
                throw ApiException.conflict("EMAIL_ALREADY_USED", "This email is already used by another account");
            }
            if (!java.util.Objects.equals(email, u.getEmail())) u.setEmailVerified(false); // a new address must be verified again
            u.setEmail(email);
        }
        if (req.gender() != null) u.setGender(req.gender());
        if (req.dateOfBirth() != null && !req.dateOfBirth().equals(u.getDateOfBirth())) {
            // The birthday offer depends on it, so once saved only Support or Super Admin can correct it (Admin > Customers).
            if (u.getDateOfBirth() != null && settings.getBool("account.dob.locked", true)) {
                String note = settings.getString("account.dob.locked_note", "-").trim();
                throw ApiException.conflict("DOB_LOCKED", "-".equals(note) ? "Your date of birth is already saved" : note);
            }
            AuthService.checkDateOfBirth(req.dateOfBirth());
            u.setDateOfBirth(req.dateOfBirth());
            u.setDateOfBirthSetAt(Instant.now());
        }
        if (req.preferredLanguage() != null) u.setPreferredLanguage(req.preferredLanguage());
        if (req.themeMode() != null) u.setThemeMode(req.themeMode());
        if (req.accentColor() != null) u.setAccentColor(req.accentColor());
        u.setUpdatedAt(Instant.now());
        return AuthService.view(users.save(u));
    }

    /** Sends (or re-sends) the email verification link. delivery: EMAIL or TEST (testing/DEV without a mail provider). */
    @PostMapping("/email/verification")
    public com.ridebokking.auth.EmailVerificationService.SendResult sendEmailVerification() {
        return emailVerification.send(CurrentUser.id());
    }

    @PutMapping("/password")
    @Transactional
    public Map<String, Boolean> changePassword(@Valid @RequestBody ChangePassword req) {
        User u = me();
        if (!encoder.matches(req.currentPassword(), u.getPasswordHash())) {
            throw ApiException.badRequest("WRONG_PASSWORD", "Current password is wrong");
        }
        u.setPasswordHash(encoder.encode(req.newPassword()));
        u.setUpdatedAt(Instant.now());
        users.saveAndFlush(u);
        // A lost or shared phone must not stay signed in after the password is changed (Admin setting, default on).
        if (settings.getBool("auth.logout_others_on_password_change", true)) {
            sessions.revokeOthers(u.getId(), CurrentUser.require().sessionId(), Instant.now());
        }
        audit.record(u.getId(), "PASSWORD_CHANGED", "USER", u.getId(), null, null, null);
        return Map.of("ok", true);
    }

    /** Device history: every login with device name, IP and last use. */
    @GetMapping("/sessions")
    public List<SessionView> sessions() {
        AuthUser cu = CurrentUser.require();
        return sessions.findByUserIdOrderByLastSeenAtDesc(cu.id()).stream()
                .map(s -> new SessionView(s.getId(), s.getDeviceName(), s.getPlatform(), s.getIpAddress(), s.getCreatedAt(),
                        s.getLastSeenAt(), s.isActive(), s.getId().equals(cu.sessionId())))
                .toList();
    }

    @DeleteMapping("/sessions/{id}")
    @Transactional
    public Map<String, Boolean> revoke(@PathVariable UUID id) {
        UserSession s = sessions.findById(id).filter(x -> x.getUserId().equals(CurrentUser.id()))
                .orElseThrow(() -> ApiException.notFound("Session"));
        s.setRevokedAt(Instant.now());
        sessions.save(s);
        return Map.of("ok", true);
    }

    public record PushToken(@NotBlank @Size(max = 300) String token) {}

    @PostMapping("/push-token")
    @Transactional
    public Map<String, Boolean> pushToken(@Valid @RequestBody PushToken req) {
        UUID current = CurrentUser.require().sessionId();
        // One phone = one token: a token moved to this login is removed from older sessions (no duplicate pushes).
        sessions.clearPushTokenOnOtherSessions(req.token(), current);
        sessions.findById(current).ifPresent(s -> { s.setPushToken(req.token()); sessions.save(s); });
        return Map.of("ok", true);
    }

    /**
     * Privacy: account deletion. Personal details are removed (anonymised); booking and payment
     * records stay for legal/accounting reasons but no longer point to a name or phone number.
     */
    @DeleteMapping
    @Transactional
    public Map<String, Boolean> deleteAccount(@Valid @RequestBody DeleteAccount req) {
        User u = me();
        if (!encoder.matches(req.password(), u.getPasswordHash())) {
            throw ApiException.badRequest("WRONG_PASSWORD", "Password is wrong");
        }
        u.setStatus(User.DELETED);
        u.setFullName("Deleted user");
        u.setPhone("DEL" + u.getId());
        u.setEmail(null);
        u.setDateOfBirth(null);
        u.setDateOfBirthSetAt(null);
        u.setGender(null);
        u.setPasswordHash(encoder.encode(UUID.randomUUID().toString()));
        u.setDeletedAt(Instant.now());
        u.setUpdatedAt(Instant.now());
        users.save(u);
        sessions.revokeAll(u.getId(), Instant.now());
        audit.record(u.getId(), "ACCOUNT_DELETED", "USER", u.getId(), null, null, req.reason());
        return Map.of("ok", true);
    }
}
