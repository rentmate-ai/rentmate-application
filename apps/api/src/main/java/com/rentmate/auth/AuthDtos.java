package com.rentmate.auth;

import com.rentmate.user.UserRole;
import com.rentmate.user.UserStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Set;

public final class AuthDtos {

    private AuthDtos() {}

    public record SignupRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 128) String password,
            @NotBlank @Size(min = 2, max = 120) String displayName,
            String countryCode,
            String city,
            Set<UserRole> roles) {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password,
            String deviceLabel) {}

    public record RefreshRequest(@NotBlank String refreshToken, String deviceLabel) {}

    public record LogoutRequest(@NotBlank String refreshToken) {}

    public record VerifyEmailRequest(@NotBlank String token) {}

    public record ResendVerificationRequest(@NotBlank @Email String email) {}

    public record ForgotPasswordRequest(@NotBlank @Email String email) {}

    public record ResetPasswordRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 8, max = 128) String newPassword) {}

    public record GoogleLoginRequest(
            @NotBlank String idToken, String deviceLabel, Set<UserRole> roles) {}

    public record GoogleAuthConfigResponse(boolean enabled, String clientId) {}

    public record AuthUserSummary(
            String id,
            String email,
            String displayName,
            UserStatus status,
            Set<UserRole> roles,
            boolean emailVerified,
            String countryCode,
            String city) {}

    public record AuthTokenResponse(
            String accessToken,
            String refreshToken,
            String tokenType,
            long expiresInSeconds,
            AuthUserSummary user) {}

    public record ActionAckResponse(String message) {}
}
