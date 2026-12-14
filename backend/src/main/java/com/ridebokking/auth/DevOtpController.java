package com.ridebokking.auth;

import com.ridebokking.common.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authorised DEV-only OTP lookup for testers (TEST mode, GENERATED codes). Allowed with header X-RB-Dev-Key equal
 * to RB_DEV_ACCESS_KEY, or for a signed-in Super Admin / Support Admin (Admin portal "DEV test codes"). Answers 404 in
 * production and to anyone else, so the endpoint cannot be discovered. Every read is audited by phone suffix only.
 */
@RestController
public class DevOtpController {

    private final OtpPolicy policy;
    private final DevOtpOutbox outbox;
    private final com.ridebokking.config.AppProperties props;
    private final com.ridebokking.common.audit.AuditService audit;
    private final EmailVerificationService emailVerification;

    public DevOtpController(OtpPolicy policy, DevOtpOutbox outbox, com.ridebokking.config.AppProperties props,
                            com.ridebokking.common.audit.AuditService audit, EmailVerificationService emailVerification) {
        this.emailVerification = emailVerification;
        this.policy = policy;
        this.outbox = outbox;
        this.props = props;
        this.audit = audit;
    }

    /** DEV email verification without a mail provider: the newest verification token for an address. */
    @GetMapping("/api/dev/email-token")
    public Map<String, Object> emailToken(@RequestHeader(name = "X-RB-Dev-Key", required = false) String key,
                                          @RequestParam String email) {
        authorise(key);
        String token = emailVerification.devToken(email).orElseThrow(() -> ApiException.notFound("Token"));
        audit.record(com.ridebokking.security.CurrentUser.idOrNull(), "DEV_EMAIL_TOKEN_LOOKUP", "USER", null, null, null, null);
        return Map.of("email", email, "token", token, "environment", props.environmentLabel());
    }

    private void authorise(String key) {
        boolean keyOk = policy.devLookupEnabled() && key != null
                && MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8), props.otp().devAccessKey().getBytes(StandardCharsets.UTF_8));
        boolean adminOk = props.isNonProduction() && com.ridebokking.security.CurrentUser.get()
                .map(u -> u.has(com.ridebokking.user.Role.SUPER_ADMIN) || u.has(com.ridebokking.user.Role.SUPPORT_ADMIN)).orElse(false);
        if (!keyOk && !adminOk) throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Not found");
    }

    @GetMapping("/api/dev/otp")
    public Map<String, Object> latest(@RequestHeader(name = "X-RB-Dev-Key", required = false) String key,
                                      @RequestParam String phone,
                                      @RequestParam(defaultValue = "REGISTER") String purpose) {
        boolean keyOk = policy.devLookupEnabled() && key != null
                && MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8), props.otp().devAccessKey().getBytes(StandardCharsets.UTF_8));
        boolean adminOk = props.isNonProduction() && com.ridebokking.security.CurrentUser.get()
                .map(u -> u.has(com.ridebokking.user.Role.SUPER_ADMIN) || u.has(com.ridebokking.user.Role.SUPPORT_ADMIN)).orElse(false);
        if (!keyOk && !adminOk) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Not found");
        }
        DevOtpOutbox.Entry e = outbox.get(phone, purpose)
                .orElseThrow(() -> ApiException.notFound("OTP"));
        audit.record(com.ridebokking.security.CurrentUser.idOrNull(), "DEV_OTP_LOOKUP", "OTP", null, null, null,
                "phone ending " + (phone.length() > 4 ? phone.substring(phone.length() - 4) : "****") + " " + purpose);
        return Map.of("phone", phone, "purpose", purpose, "otp", e.code(), "expiresAt", e.expiresAt().toString(),
                "environment", props.environmentLabel());
    }
}
