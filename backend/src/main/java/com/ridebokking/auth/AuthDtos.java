package com.ridebokking.auth;

import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.Set;

public final class AuthDtos {
    private AuthDtos() {}

    public static final String PHONE_REGEX = "^[6-9][0-9]{9}$"; // Indian mobile number, 10 digits

    public record SendOtpRequest(
            @NotBlank @Pattern(regexp = PHONE_REGEX, message = "Enter a valid 10-digit mobile number") String phone,
            @NotBlank @Pattern(regexp = "REGISTER|LOGIN|RESET_PASSWORD") String purpose) {}

    /**
     * sent: true only when an SMS provider accepted the message. delivery: SMS, TEST or LOG (how the code reaches the
     * tester). testOtp: filled only in TEST mode on testing/DEV servers while otp.show_code_on_screen is on (never in production).
     */
    public record SendOtpResponse(boolean sent, String delivery, int validMinutes, int resendAfterSeconds, String testOtp) {}

    public record DeviceInfo(String deviceId, String deviceName, String platform) {}

    public record RegisterRequest(
            @NotBlank @Pattern(regexp = PHONE_REGEX, message = "Enter a valid 10-digit mobile number") String phone,
            @NotBlank @Size(min = 4, max = 8) String otp,
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @NotBlank @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters") @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*[0-9]).*$", message = "Password needs at least one letter and one number") String password,
            @Email String email,
            @Pattern(regexp = "MALE|FEMALE|OTHER") String gender,
            @Past LocalDate dateOfBirth,
            String referralCode,
            DeviceInfo device) {}

    /** otp: only for admin accounts while auth.admin_two_step_enabled is on (second step, after OTP_REQUIRED). */
    public record LoginRequest(@NotBlank String phone, @NotBlank String password, @Size(max = 8) String otp, DeviceInfo device) {}

    public record OtpLoginRequest(@NotBlank String phone, @NotBlank String otp, DeviceInfo device) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record ResetPasswordRequest(
            @NotBlank @Pattern(regexp = PHONE_REGEX) String phone,
            @NotBlank String otp,
            @NotBlank @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters") @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*[0-9]).*$", message = "Password needs at least one letter and one number") String newPassword) {}

    public record TokenResponse(String accessToken, String refreshToken, int expiresInSeconds, UserView user) {}

    public record UserView(Long id, String phone, String email, String fullName, String gender, LocalDate dateOfBirth,
                           Set<String> roles, String preferredLanguage, String themeMode, String accentColor,
                           String referralCode, boolean testAccount, boolean emailVerified) {}
}
