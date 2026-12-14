package com.ridebokking.auth;

import com.ridebokking.auth.AuthDtos.*;
import com.ridebokking.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;
    private final EmailVerificationService emailVerification;

    public AuthController(AuthService auth, EmailVerificationService emailVerification) {
        this.auth = auth;
        this.emailVerification = emailVerification;
    }

    public record EmailToken(@jakarta.validation.constraints.NotBlank String token) {}

    /** Opened from the email link (no login needed: the single-use token is the proof). */
    @PostMapping("/email/verify")
    public Map<String, Boolean> verifyEmail(@Valid @RequestBody EmailToken req) {
        emailVerification.verify(req.token());
        return Map.of("ok", true);
    }

    @PostMapping("/otp/send")
    public SendOtpResponse sendOtp(@Valid @RequestBody SendOtpRequest req) {
        return auth.sendOtp(req);
    }

    @PostMapping("/register")
    public TokenResponse register(@Valid @RequestBody RegisterRequest req, HttpServletRequest http) {
        return auth.register(req, http.getRemoteAddr());
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest http) {
        return auth.login(req, http.getRemoteAddr());
    }

    @PostMapping("/login/otp")
    public TokenResponse loginOtp(@Valid @RequestBody OtpLoginRequest req, HttpServletRequest http) {
        return auth.loginWithOtp(req, http.getRemoteAddr());
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest req) {
        return auth.refresh(req);
    }

    @PostMapping("/password/reset")
    public Map<String, Boolean> reset(@Valid @RequestBody ResetPasswordRequest req) {
        auth.resetPassword(req);
        return Map.of("ok", true);
    }

    /** Logout needs a valid token; it is under /api/auth so it is listed with the other auth calls. */
    @PostMapping("/logout")
    public Map<String, Boolean> logout() {
        CurrentUser.get().ifPresent(u -> auth.logout(u.sessionId()));
        return Map.of("ok", true);
    }
}
