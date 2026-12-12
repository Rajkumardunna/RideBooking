package com.ridebokking.auth;

import com.ridebokking.auth.AuthDtos.*;
import com.ridebokking.common.ApiException;
import com.ridebokking.common.Refs;
import com.ridebokking.common.audit.AuditService;
import com.ridebokking.config.AppProperties;
import com.ridebokking.notification.NotificationService;
import com.ridebokking.security.JwtService;
import com.ridebokking.user.Role;
import com.ridebokking.user.User;
import com.ridebokking.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final int MAX_OTP_PER_HOUR = 5;
    /** A new code for the same purpose is sent only after this wait (matches the app's Resend timer). */
    static final Duration OTP_RESEND_WAIT = Duration.ofSeconds(30);
    /** Wrong passwords allowed per mobile number in LOCK_WINDOW before password sign-in is paused for LOCK_WINDOW. */
    static final int MAX_WRONG_PASSWORDS = 5;
    static final Duration LOCK_WINDOW = Duration.ofMinutes(15);

    /** Wrong password attempts per mobile number (one backend instance in testing; Live needs a shared store). */
    private final java.util.concurrent.ConcurrentHashMap<String, java.util.Deque<Instant>> wrongPasswords = new java.util.concurrent.ConcurrentHashMap<>();

    private final UserRepository users;
    private final OtpCodeRepository otps;
    private final UserSessionRepository sessions;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AppProperties props;
    private final NotificationService notifications;
    private final AuditService audit;

    public AuthService(UserRepository users, OtpCodeRepository otps, UserSessionRepository sessions, PasswordEncoder encoder,
                       JwtService jwt, AppProperties props, NotificationService notifications, AuditService audit) {
        this.users = users;
        this.otps = otps;
        this.sessions = sessions;
        this.encoder = encoder;
        this.jwt = jwt;
        this.props = props;
        this.notifications = notifications;
        this.audit = audit;
    }

    // ---------------- OTP ----------------

    @Transactional
    public SendOtpResponse sendOtp(SendOtpRequest req) {
        String phone = req.phone();
        boolean exists = users.existsByPhone(phone);
        if ("REGISTER".equals(req.purpose()) && exists) {
            throw ApiException.conflict("PHONE_ALREADY_REGISTERED", "This mobile number is already registered. Please log in.");
        }
        if (!"REGISTER".equals(req.purpose()) && !exists) {
            // Same answer as success would leak which numbers exist; but the app needs to guide the user.
            throw ApiException.badRequest("PHONE_NOT_REGISTERED", "This mobile number is not registered");
        }
        if (otps.countByPhoneAndCreatedAtAfter(phone, Instant.now().minus(Duration.ofHours(1))) >= MAX_OTP_PER_HOUR) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_LIMIT", "Too many OTP requests. Please try after one hour.");
        }
        otps.findFirstByPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(phone, req.purpose()).ifPresent(last -> {
            long wait = Duration.between(Instant.now(), last.getCreatedAt().plus(OTP_RESEND_WAIT)).toSeconds();
            if (wait > 0) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_RESEND_WAIT",
                        "A code was sent just now. You can ask for a new one in " + wait + " seconds.");
            }
        });
        String code = Refs.digits(props.otp().length());
        OtpCode otp = new OtpCode();
        otp.setPhone(phone);
        otp.setPurpose(req.purpose());
        otp.setCodeHash(encoder.encode(code));
        otp.setExpiresAt(Instant.now().plus(Duration.ofMinutes(props.otp().validMinutes())));
        otps.save(otp);

        String text = "Your RideBokking OTP is " + code + ". Valid for " + props.otp().validMinutes() + " minutes. Do not share it.";
        User target = users.findByPhone(phone).orElseGet(() -> { User u = new User(); u.setId(-1L); u.setPhone(phone); return u; });
        notifications.sendSms(target, text);
        boolean testing = props.isTesting();
        if (testing) log.info("TESTING OTP for {}: {}", phone, code);
        return new SendOtpResponse(true, props.otp().validMinutes(), testing ? code : null);
    }

    /** Checks and consumes the latest OTP. Test accounts may also use the fixed testing code. */
    void verifyOtp(String phone, String purpose, String code) {
        if (props.isTesting() && props.otp().testFixedCode() != null && !props.otp().testFixedCode().isBlank()
                && props.otp().testFixedCode().equals(code)) {
            boolean isTestAccount = users.findByPhone(phone).map(User::isTestAccount).orElse(false);
            if (isTestAccount) return;
        }
        OtpCode otp = otps.findFirstByPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(phone, purpose)
                .orElseThrow(() -> ApiException.badRequest("OTP_INVALID", "OTP is wrong or expired. Please request a new OTP."));
        if (otp.getExpiresAt().isBefore(Instant.now()) || otp.getAttempts() >= props.otp().maxAttempts()) {
            throw ApiException.badRequest("OTP_INVALID", "OTP is wrong or expired. Please request a new OTP.");
        }
        if (!encoder.matches(code, otp.getCodeHash())) {
            otp.setAttempts(otp.getAttempts() + 1);
            otps.save(otp);
            throw ApiException.badRequest("OTP_INVALID", "OTP is wrong or expired. Please request a new OTP.");
        }
        otp.setConsumedAt(Instant.now());
        otps.save(otp);
    }

    // ---------------- Register / login ----------------

    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse register(RegisterRequest req, String ip) {
        if (users.existsByPhone(req.phone())) {
            throw ApiException.conflict("PHONE_ALREADY_REGISTERED", "This mobile number is already registered. Please log in.");
        }
        if (req.email() != null && !req.email().isBlank() && users.findByEmailIgnoreCase(req.email()).isPresent()) {
            throw ApiException.conflict("EMAIL_ALREADY_USED", "This email is already used by another account");
        }
        verifyOtp(req.phone(), "REGISTER", req.otp());
        User u = new User();
        u.setPhone(req.phone());
        u.setEmail(req.email() == null || req.email().isBlank() ? null : req.email().trim().toLowerCase());
        u.setFullName(req.fullName().trim());
        u.setGender(req.gender());
        u.setDateOfBirth(req.dateOfBirth());
        u.setPasswordHash(encoder.encode(req.password()));
        u.setPhoneVerified(true);
        u.setReferralCode(uniqueReferralCode());
        if (req.referralCode() != null && !req.referralCode().isBlank()) {
            users.findByReferralCode(req.referralCode().trim().toUpperCase()).ifPresent(r -> u.setReferredBy(r.getId()));
        }
        users.save(u);
        audit.record(u.getId(), "USER_REGISTERED", "USER", u.getId(), null, null, null);
        return issueTokens(u, req.device(), ip);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse login(LoginRequest req, String ip) {
        if (lockedOut(req.phone())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "LOGIN_LOCKED",
                    "Too many wrong passwords. Please try again in 15 minutes, sign in with OTP, or reset your password.");
        }
        User u = users.findByPhone(req.phone()).orElse(null);
        if (u == null || !encoder.matches(req.password(), u.getPasswordHash())) {
            wrongPasswords.computeIfAbsent(req.phone(), k -> new java.util.concurrent.ConcurrentLinkedDeque<>()).add(Instant.now());
            throw ApiException.unauthorized("Mobile number or password is wrong");
        }
        wrongPasswords.remove(req.phone());
        checkCanLogin(u);
        return issueTokens(u, req.device(), ip);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse loginWithOtp(OtpLoginRequest req, String ip) {
        User u = users.findByPhone(req.phone()).orElseThrow(() -> ApiException.unauthorized("Mobile number is not registered"));
        verifyOtp(req.phone(), "LOGIN", req.otp());
        checkCanLogin(u);
        return issueTokens(u, req.device(), ip);
    }

    @Transactional
    public TokenResponse refresh(RefreshRequest req) {
        UserSession s = sessions.findByRefreshTokenHash(sha256(req.refreshToken()))
                .filter(UserSession::isActive)
                .orElseThrow(() -> ApiException.unauthorized("Session expired. Please log in again."));
        User u = users.findById(s.getUserId()).orElseThrow(() -> ApiException.unauthorized("Please log in again"));
        checkCanLogin(u);
        String newRefresh = Refs.token(48); // rotate on every use
        s.setRefreshTokenHash(sha256(newRefresh));
        s.setLastSeenAt(Instant.now());
        sessions.save(s);
        return new TokenResponse(jwt.createAccessToken(u.getId(), u.getRoles(), s.getId()), newRefresh, jwt.accessSeconds(), view(u));
    }

    @Transactional
    public void logout(UUID sessionId) {
        sessions.findById(sessionId).ifPresent(s -> { s.setRevokedAt(Instant.now()); sessions.save(s); });
    }

    @Transactional(noRollbackFor = ApiException.class)
    public void resetPassword(ResetPasswordRequest req) {
        User u = users.findByPhone(req.phone()).orElseThrow(() -> ApiException.badRequest("PHONE_NOT_REGISTERED", "This mobile number is not registered"));
        verifyOtp(req.phone(), "RESET_PASSWORD", req.otp());
        u.setPasswordHash(encoder.encode(req.newPassword()));
        u.setPhoneVerified(true); // the OTP just proved the number (staff accounts created by Super Admin start unverified)
        u.setUpdatedAt(Instant.now());
        users.save(u);
        wrongPasswords.remove(u.getPhone());
        sessions.revokeAll(u.getId(), Instant.now()); // log out everywhere after a reset
        audit.record(u.getId(), "PASSWORD_RESET", "USER", u.getId(), null, null, null);
    }

    private boolean lockedOut(String phone) {
        java.util.Deque<Instant> tries = wrongPasswords.get(phone);
        if (tries == null) return false;
        Instant since = Instant.now().minus(LOCK_WINDOW);
        tries.removeIf(t -> t.isBefore(since));
        return tries.size() >= MAX_WRONG_PASSWORDS;
    }

    /** Test support: forget wrong-password counts between tests. */
    public void clearLoginFailures() { wrongPasswords.clear(); }

    private void checkCanLogin(User u) {
        if (User.SUSPENDED.equals(u.getStatus())) {
            throw ApiException.forbidden("Your account is suspended. Please contact support.");
        }
        if (User.DELETED.equals(u.getStatus())) {
            throw ApiException.unauthorized("Mobile number or password is wrong");
        }
    }

    private TokenResponse issueTokens(User u, DeviceInfo device, String ip) {
        UserSession s = new UserSession();
        s.setId(UUID.randomUUID());
        s.setUserId(u.getId());
        String refresh = Refs.token(48);
        s.setRefreshTokenHash(sha256(refresh));
        if (device != null) {
            s.setDeviceId(cut(device.deviceId(), 100));
            s.setDeviceName(cut(device.deviceName(), 120));
            s.setPlatform(cut(device.platform(), 20));
        }
        s.setIpAddress(ip);
        s.setExpiresAt(Instant.now().plus(Duration.ofDays(props.jwt().refreshDays())));
        sessions.save(s);
        return new TokenResponse(jwt.createAccessToken(u.getId(), u.getRoles(), s.getId()), refresh, jwt.accessSeconds(), view(u));
    }

    private String uniqueReferralCode() {
        for (int i = 0; i < 10; i++) {
            String c = Refs.next("RB", 6);
            if (users.findByReferralCode(c).isEmpty()) return c;
        }
        return Refs.next("RB", 10);
    }

    public static UserView view(User u) {
        return new UserView(u.getId(), u.getPhone(), u.getEmail(), u.getFullName(), u.getGender(), u.getDateOfBirth(),
                u.getRoles().stream().map(Role::name).collect(Collectors.toCollection(java.util.TreeSet::new)),
                u.getPreferredLanguage(), u.getThemeMode(), u.getAccentColor(), u.getReferralCode(), u.isTestAccount());
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String cut(String s, int max) {
        return s == null ? null : (s.length() > max ? s.substring(0, max) : s);
    }

    /** For other modules that need a notification payload map. */
    public static Map<String, Object> params(Object... kv) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }
}
