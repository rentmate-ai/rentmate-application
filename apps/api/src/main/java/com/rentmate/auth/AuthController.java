package com.rentmate.auth;

import com.rentmate.auth.AuthDtos.ActionAckResponse;
import com.rentmate.auth.AuthDtos.AuthTokenResponse;
import com.rentmate.auth.AuthDtos.ForgotPasswordRequest;
import com.rentmate.auth.AuthDtos.GoogleAuthConfigResponse;
import com.rentmate.auth.AuthDtos.GoogleLoginRequest;
import com.rentmate.auth.AuthDtos.LoginRequest;
import com.rentmate.auth.AuthDtos.LogoutRequest;
import com.rentmate.auth.AuthDtos.RefreshRequest;
import com.rentmate.auth.AuthDtos.ResendVerificationRequest;
import com.rentmate.auth.AuthDtos.ResetPasswordRequest;
import com.rentmate.auth.AuthDtos.SignupRequest;
import com.rentmate.auth.AuthDtos.VerifyEmailRequest;
import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AuthTokenResponse> signup(
            @Valid @RequestBody SignupRequest req, HttpServletRequest request) {
        return ApiResponse.ok(authService.signup(req), requestId(request));
    }

    @PostMapping("/login")
    public ApiResponse<AuthTokenResponse> login(
            @Valid @RequestBody LoginRequest req, HttpServletRequest request) {
        return ApiResponse.ok(authService.login(req), requestId(request));
    }

    @GetMapping("/google/config")
    public ApiResponse<GoogleAuthConfigResponse> googleConfig(HttpServletRequest request) {
        return ApiResponse.ok(authService.getGoogleAuthConfig(), requestId(request));
    }

    @PostMapping("/google")
    public ApiResponse<AuthTokenResponse> loginWithGoogle(
            @Valid @RequestBody GoogleLoginRequest req, HttpServletRequest request) {
        return ApiResponse.ok(authService.loginWithGoogle(req), requestId(request));
    }

    @PostMapping("/refresh")
    public ApiResponse<AuthTokenResponse> refresh(
            @Valid @RequestBody RefreshRequest req, HttpServletRequest request) {
        return ApiResponse.ok(authService.refresh(req), requestId(request));
    }

    @PostMapping("/logout")
    public ApiResponse<ActionAckResponse> logout(
            @Valid @RequestBody LogoutRequest req, HttpServletRequest request) {
        return ApiResponse.ok(authService.logout(req.refreshToken()), requestId(request));
    }

    @PostMapping("/logout-all")
    public ApiResponse<ActionAckResponse> logoutAll(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        return ApiResponse.ok(authService.logoutAll(principal.userId()), requestId(request));
    }

    @PostMapping("/verify-email")
    public ApiResponse<ActionAckResponse> verifyEmail(
            @Valid @RequestBody VerifyEmailRequest req, HttpServletRequest request) {
        return ApiResponse.ok(authService.verifyEmail(req), requestId(request));
    }

    @PostMapping("/resend-verification")
    public ApiResponse<ActionAckResponse> resendVerification(
            @Valid @RequestBody ResendVerificationRequest req, HttpServletRequest request) {
        return ApiResponse.ok(authService.resendVerification(req), requestId(request));
    }

    @PostMapping("/forgot-password")
    public ApiResponse<ActionAckResponse> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest req, HttpServletRequest request) {
        return ApiResponse.ok(authService.requestPasswordReset(req), requestId(request));
    }

    @PostMapping("/reset-password")
    public ApiResponse<ActionAckResponse> resetPassword(
            @Valid @RequestBody ResetPasswordRequest req, HttpServletRequest request) {
        return ApiResponse.ok(authService.resetPassword(req), requestId(request));
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
