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
    /** Wrong passwords allowed per mobile number in LOCK_WINDOW before password sign-in is paused for LOCK_WINDOW. */
    static final int MAX_WRONG_PASSWORDS = 5;
    static final Duration LOCK_WINDOW = Duration.ofMinutes(15);


    private final UserRepository users;
    private final OtpCodeRepository otps;
    private final UserSessionRepository sessions;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AppProperties props;
    private final NotificationService notifications;
    private final AuditService audit;
    private final OtpPolicy otpPolicy;
    private final DevOtpOutbox devOutbox;
    @org.springframework.beans.factory.annotation.Autowired
    private com.ridebokking.common.settings.SettingsService settings;

    public AuthService(UserRepository users, OtpCodeRepository otps, UserSessionRepository sessions, PasswordEncoder encoder,
                       JwtService jwt, AppProperties props, NotificationService notifications, AuditService audit,
                       OtpPolicy otpPolicy, DevOtpOutbox devOutbox) {
        this.otpPolicy = otpPolicy;
        this.devOutbox = devOutbox;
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

    /**
     * Creates a new one-time code and delivers it the way OtpPolicy says (TEST, SMS, LOG or DISABLED).
     * {@code sent} is true only when an SMS provider really accepted the message. Older unused codes for the same
     * number and purpose stop working. Plain codes are never saved in the database.
     */
    @Transactional
    public SendOtpResponse sendOtp(SendOtpRequest req) {
        String phone = req.phone();
        OtpPolicy.Effective p = otpPolicy.current();
        if (p.mode() == OtpPolicy.Mode.DISABLED) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "OTP_DISABLED",
                    "OTP is not available right now. Please sign in with your password or contact support.");
        }
        boolean exists = users.existsByPhone(phone);
        if ("REGISTER".equals(req.purpose()) && exists) {
            throw ApiException.conflict("PHONE_ALREADY_REGISTERED", "This mobile number is already registered. Please log in.");
        }
        if (!"REGISTER".equals(req.purpose()) && !exists) {
            // Same answer as success would leak which numbers exist; but the app needs to guide the user.
            throw ApiException.badRequest("PHONE_NOT_REGISTERED", "This mobile number is not registered");
        }
        return issueOtp(phone, req.purpose(), p);
    }

    /** OTP purpose for moving an account to a new sign-in mobile number. The code goes to the NEW number. */
    public static final String PURPOSE_CHANGE_PHONE = "CHANGE_PHONE";

    /**
     * Sends a code to a new mobile number before an account is moved to it (Super Admin, Admin User Management).
     * The number must not belong to any account. Same delivery, limits and TEST-mode screen code as sign-in OTPs.
     */
    @Transactional
    public SendOtpResponse sendPhoneChangeOtp(String newPhone) {
        OtpPolicy.Effective p = otpPolicy.current();
        if (p.mode() == OtpPolicy.Mode.DISABLED) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "OTP_DISABLED",
                    "OTP is not available right now, so the mobile number cannot be verified.");
        }
        if (users.existsByPhone(newPhone)) {
            throw ApiException.conflict("PHONE_ALREADY_REGISTERED", "This mobile number already belongs to another account");
        }
        return issueOtp(newPhone, PURPOSE_CHANGE_PHONE, p);
    }

    /** OTP purpose of the second step of an admin password sign-in. Never sent through the public send endpoint. */
    public static final String PURPOSE_ADMIN_LOGIN = "ADMIN_LOGIN";

    /** True when an admin can really receive a code: a real SMS provider, or the key-protected look-up on testing/DEV. */
    public boolean adminCodesDeliverable() {
        return switch (otpPolicy.current().mode()) {
            case SMS -> !notifications.smsIsTestOnly();
            case TEST -> otpPolicy.devLookupEnabled();
            default -> false;
        };
    }

    /** Second step of an admin sign-in: without a code, sends one and answers OTP_REQUIRED; with a code, checks it. */
    private void adminSecondStep(User u, String otp) {
        if (otp != null && !otp.isBlank()) {
            verifyOtp(u.getPhone(), PURPOSE_ADMIN_LOGIN, otp.trim());
            return;
        }
        try {
            issueOtp(u.getPhone(), PURPOSE_ADMIN_LOGIN, otpPolicy.current());
        } catch (ApiException e) {
            if (!"OTP_RESEND_WAIT".equals(e.getCode())) throw e; // the code sent a moment ago still works
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "OTP_REQUIRED",
                "Admin account: enter the code sent to your mobile, on the Admin portal.");
    }

    /** Checks and consumes the code sent by {@link #sendPhoneChangeOtp}. */
    public void verifyPhoneChangeOtp(String newPhone, String code) {
        verifyOtp(newPhone, PURPOSE_CHANGE_PHONE, code);
    }

    private SendOtpResponse issueOtp(String phone, String purpose, OtpPolicy.Effective p) {
        if (otps.countByPhoneAndCreatedAtAfter(phone, Instant.now().minus(Duration.ofHours(1))) >= p.maxSendsPerHour()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_LIMIT", "Too many OTP requests. Please try after one hour.");
        }
        SendOtpRequest req = new SendOtpRequest(phone, purpose);
        java.util.Optional<OtpCode> previous = otps.findFirstByPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(phone, req.purpose());
        previous.ifPresent(last -> {
            long wait = Duration.between(Instant.now(), last.getCreatedAt().plus(Duration.ofSeconds(p.resendCooldownSeconds()))).toSeconds();
            if (wait > 0) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_RESEND_WAIT",
                        "A code was sent just now. You can ask for a new one in " + wait + " seconds.");
            }
        });
        User target = users.findByPhone(phone).orElseGet(() -> { User u = new User(); u.setId(-1L); u.setPhone(phone); return u; });
        if (p.mode() == OtpPolicy.Mode.SMS && notifications.smsIsTestOnly()) {
            // Never pretend: without a real SMS provider nothing can be delivered.
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "OTP_DELIVERY_UNAVAILABLE",
                    "We cannot send SMS codes right now. Please sign in with your password or contact support.");
        }

        boolean admin = target.isAdmin();
        // Admin accounts always get a random code: the shared tester code must not open them.
        String fixed = p.mode() == OtpPolicy.Mode.TEST && !admin ? otpPolicy.fixedTestCode() : null;
        String code = fixed != null ? fixed : Refs.digits(p.length());
        Instant expires = Instant.now().plus(Duration.ofMinutes(p.validMinutes()));
        // A resend makes every older code for this number and purpose unusable.
        otps.invalidateOpen(phone, req.purpose(), Instant.now());
        OtpCode otp = new OtpCode();
        otp.setPhone(phone);
        otp.setPurpose(req.purpose());
        otp.setCodeHash(encoder.encode(code));
        otp.setExpiresAt(expires);
        otps.save(otp);

        boolean sent = false;
        switch (p.mode()) {
            case SMS -> {
                String text = "Your RideBooking OTP is " + code + ". Valid for " + p.validMinutes() + " minutes. Do not share it.";
                try {
                    notifications.sendSmsOrThrow(target, text);
                    sent = true;
                } catch (RuntimeException e) {
                    log.warn("OTP SMS to number ending {} failed: {}", tail(phone), e.getMessage());
                    otp.setConsumedAt(Instant.now());
                    otps.save(otp);
                    throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "OTP_DELIVERY_FAILED",
                            "We could not send the SMS code. Please try again in a few minutes.");
                }
            }
            case LOG -> log.info("DEV OTP (LOG mode, not sent by SMS) for number ending {} [{}]: {}", tail(phone), req.purpose(), code);
            case TEST -> {
                if (fixed == null) devOutbox.put(phone, req.purpose(), code, expires);
                if (props.isTesting()) log.info("TESTING OTP for {}: {}", phone, code);
            }
            default -> { }
        }
        // TEST mode sends no SMS, so on testing/DEV servers the code is returned for the sign-in screen to show, unless
        // Super Admin switched otp.show_code_on_screen off. Production never runs TEST mode and never returns the code.
        // Admin accounts have their own setting (default off): their code is read on the admin page "Verification codes".
        boolean onScreen = admin ? otpPolicy.showAdminCodeOnScreen() : otpPolicy.showCodeOnScreen();
        String shown = props.isNonProduction() && p.mode() == OtpPolicy.Mode.TEST && onScreen ? code : null;
        return new SendOtpResponse(sent, p.mode().name(), p.validMinutes(), p.resendCooldownSeconds(), shown);
    }

    /** Checks and consumes the latest OTP. On the local testing machine, test accounts may also use the fixed code. */
    void verifyOtp(String phone, String purpose, String code) {
        OtpPolicy.Effective p = otpPolicy.current();
        if (p.mode() == OtpPolicy.Mode.DISABLED) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "OTP_DISABLED",
                    "OTP is not available right now. Please sign in with your password or contact support.");
        }
        if (props.isTesting() && props.otp().testFixedCode() != null && !props.otp().testFixedCode().isBlank()
                && props.otp().testFixedCode().equals(code)) {
            boolean isTestAccount = users.findByPhone(phone).map(User::isTestAccount).orElse(false);
            if (isTestAccount) return;
        }
        OtpCode otp = otps.findFirstByPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(phone, purpose)
                .orElseThrow(() -> ApiException.badRequest("OTP_INVALID", "OTP is wrong or expired. Please request a new OTP."));
        if (otp.getExpiresAt().isBefore(Instant.now()) || otp.getAttempts() >= p.maxAttempts()) {
            throw ApiException.badRequest("OTP_INVALID", "OTP is wrong or expired. Please request a new OTP.");
        }
        if (code == null || !encoder.matches(code, otp.getCodeHash())) {
            otp.setAttempts(otp.getAttempts() + 1);
            otps.save(otp);
            throw ApiException.badRequest("OTP_INVALID", "OTP is wrong or expired. Please request a new OTP.");
        }
        otp.setConsumedAt(Instant.now());
        otps.save(otp);
        devOutbox.remove(phone, purpose);
    }

    private static String tail(String phone) {
        return phone == null || phone.length() < 4 ? "****" : phone.substring(phone.length() - 4);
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
        String dobRule = settings.getString("account.dob.signup", "OPTIONAL");
        if (req.dateOfBirth() == null && "REQUIRED".equals(dobRule)) throw ApiException.badRequest("DOB_REQUIRED", "Please enter your date of birth");
        checkDateOfBirth(req.dateOfBirth());
        verifyOtp(req.phone(), "REGISTER", req.otp());
        User u = new User();
        u.setPhone(req.phone());
        u.setEmail(req.email() == null || req.email().isBlank() ? null : req.email().trim().toLowerCase());
        u.setFullName(req.fullName().trim());
        u.setGender(req.gender());
        if (req.dateOfBirth() != null && !"OFF".equals(dobRule)) {
            u.setDateOfBirth(req.dateOfBirth());
            u.setDateOfBirthSetAt(Instant.now());
        }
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

    /** A real date: in the past (India time) and not more than 120 years ago. null is fine (nothing given). */
    public static void checkDateOfBirth(java.time.LocalDate dob) {
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        if (dob != null && (!dob.isBefore(today) || dob.isBefore(today.minusYears(120)))) {
            throw ApiException.badRequest("INVALID_DOB", "Please check the date of birth");
        }
    }

    /**
     * Password sign-in. Wrong passwords are counted on the account in the database (so the lock survives restarts
     * and works across servers): after MAX_WRONG_PASSWORDS the password sign-in is paused for LOCK_WINDOW.
     * Unknown numbers get the same answer as a wrong password.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse login(LoginRequest req, String ip) {
        User u = users.findByPhone(req.phone()).orElse(null);
        Instant now = Instant.now();
        if (u != null && u.getLoginLockedUntil() != null && u.getLoginLockedUntil().isAfter(now)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "LOGIN_LOCKED",
                    "Too many wrong passwords. Please try again in 15 minutes, sign in with OTP, or reset your password.");
        }
        if (u == null || !encoder.matches(req.password(), u.getPasswordHash())) {
            if (u != null) {
                int count = u.getFailedLoginCount() + 1;
                if (count >= MAX_WRONG_PASSWORDS) {
                    u.setLoginLockedUntil(now.plus(LOCK_WINDOW));
                    u.setFailedLoginCount(0);
                    audit.record(u.getId(), "LOGIN_LOCKED", "USER", u.getId(), null, null, "Too many wrong passwords from " + ip);
                } else {
                    u.setFailedLoginCount(count);
                }
                users.save(u);
            }
            throw ApiException.unauthorized("Mobile number or password is wrong");
        }
        checkCanLogin(u);
        clearLock(u);
        if (u.isAdmin() && otpPolicy.adminTwoStep()) adminSecondStep(u, req.otp());
        return issueTokens(u, req.device(), ip);
    }

    private void clearLock(User u) {
        if (u.getFailedLoginCount() != 0 || u.getLoginLockedUntil() != null) {
            u.setFailedLoginCount(0);
            u.setLoginLockedUntil(null);
            users.save(u);
        }
    }

    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse loginWithOtp(OtpLoginRequest req, String ip) {
        User u = users.findByPhone(req.phone()).orElseThrow(() -> ApiException.unauthorized("Mobile number is not registered"));
        if (u.isAdmin() && otpPolicy.adminTwoStep()) {
            throw ApiException.forbidden("Admin accounts sign in with password and code. Please use your password first.");
        }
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
        u.setFailedLoginCount(0);
        u.setLoginLockedUntil(null);
        users.save(u);
        sessions.revokeAll(u.getId(), Instant.now()); // log out everywhere after a reset
        audit.record(u.getId(), "PASSWORD_RESET", "USER", u.getId(), null, null, null);
    }

    /** Test support: forget wrong-password counts between tests. */
    @Transactional
    public void clearLoginFailures() { users.clearLoginLocks(); }

    private void checkCanLogin(User u) {
        if (User.SUSPENDED.equals(u.getStatus())) {
            throw ApiException.forbidden("Your account is suspended. Please contact support.");
        }
        if (User.DEACTIVATED.equals(u.getStatus())) {
            throw ApiException.forbidden("Your account is deactivated. Please contact your Super Admin.");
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
                u.getPreferredLanguage(), u.getThemeMode(), u.getAccentColor(), u.getReferralCode(), u.isTestAccount(),
                u.isEmailVerified());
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
