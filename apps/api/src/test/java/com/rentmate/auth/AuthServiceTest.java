package com.rentmate.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthDtos.ActionAckResponse;
import com.rentmate.auth.AuthDtos.AuthTokenResponse;
import com.rentmate.auth.AuthDtos.ForgotPasswordRequest;
import com.rentmate.auth.AuthDtos.LoginRequest;
import com.rentmate.auth.AuthDtos.RefreshRequest;
import com.rentmate.auth.AuthDtos.ResendVerificationRequest;
import com.rentmate.auth.AuthDtos.ResetPasswordRequest;
import com.rentmate.auth.AuthDtos.SignupRequest;
import com.rentmate.auth.AuthDtos.VerifyEmailRequest;
import com.rentmate.common.crypto.TokenHashUtil;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ConflictException;
import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.common.exception.UnauthorizedException;
import com.rentmate.notification.EmailService;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import com.rentmate.user.UserRole;
import com.rentmate.user.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceTest {

    private UserRepository userRepository;
    private RefreshSessionRepository refreshSessionRepository;
    private AuthTokenRepository authTokenRepository;
    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private EmailService emailService;
    private AuditService auditService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        refreshSessionRepository = mock(RefreshSessionRepository.class);
        authTokenRepository = mock(AuthTokenRepository.class);
        passwordEncoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
        jwtService = new JwtService("test-secret-key-at-least-32-bytes-long", "rentmate-ai", 900);
        emailService = mock(EmailService.class);
        auditService = mock(AuditService.class);

        authService =
                new AuthService(
                        userRepository,
                        refreshSessionRepository,
                        authTokenRepository,
                        passwordEncoder,
                        jwtService,
                        emailService,
                        auditService,
                        2592000,
                        "IN",
                        "en-IN",
                        "Asia/Kolkata");
    }

    @Test
    void signupHashesPasswordWithArgon2idAndIssuesTokens() {
        when(userRepository.existsByEmailIgnoreCase("aarti@example.com")).thenReturn(false);
        when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(refreshSessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(authTokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AuthTokenResponse resp =
                authService.signup(
                        new SignupRequest(
                                "Aarti@example.com",
                                "StrongPass#2026",
                                "Aarti Sharma",
                                "IN",
                                "Hyderabad",
                                Set.of(UserRole.SEEKER, UserRole.TENANT)));

        assertThat(resp.accessToken()).isNotBlank();
        assertThat(resp.refreshToken()).isNotBlank();
        assertThat(resp.user().email()).isEqualTo("aarti@example.com");
        assertThat(resp.user().status()).isEqualTo(UserStatus.PENDING_VERIFICATION);

        ArgumentCaptor<UserDocument> savedUser = ArgumentCaptor.forClass(UserDocument.class);
        verify(userRepository).save(savedUser.capture());
        assertThat(savedUser.getValue().getPasswordHash()).startsWith("$argon2id$");
        verify(emailService).sendVerificationEmail(eq("aarti@example.com"), any());
    }

    @Test
    void signupRejectsAdminSelfAssignmentAndDuplicateEmail() {
        when(userRepository.existsByEmailIgnoreCase("dup@example.com")).thenReturn(true);
        assertThatThrownBy(
                        () ->
                                authService.signup(
                                        new SignupRequest(
                                                "dup@example.com", "StrongPass#2026", "Dup", "IN", null, null)))
                .isInstanceOf(ConflictException.class);

        when(userRepository.existsByEmailIgnoreCase("hacker@example.com")).thenReturn(false);
        assertThatThrownBy(
                        () ->
                                authService.signup(
                                        new SignupRequest(
                                                "hacker@example.com",
                                                "StrongPass#2026",
                                                "Hacker",
                                                "IN",
                                                null,
                                                Set.of(UserRole.ADMIN))))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void loginFailsForWrongPasswordAndRotatesOnRefresh() {
        UserDocument user = new UserDocument();
        user.setId("user-1");
        user.setEmail("user@example.com");
        user.setPasswordHash(passwordEncoder.encode("CorrectPass#123"));
        user.setDisplayName("User");
        user.setStatus(UserStatus.ACTIVE);
        user.setRoles(Set.of(UserRole.SEEKER));

        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(userRepository.findById("user-1")).thenReturn(Optional.of(user));
        when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(refreshSessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(
                        () -> authService.login(new LoginRequest("user@example.com", "WrongPass", "web")))
                .isInstanceOf(UnauthorizedException.class);

        AuthTokenResponse loggedIn =
                authService.login(new LoginRequest("user@example.com", "CorrectPass#123", "web"));
        String oldHash = TokenHashUtil.sha256Hex(loggedIn.refreshToken());
        RefreshSessionDocument storedSession =
                new RefreshSessionDocument(
                        "sess-1",
                        "user-1",
                        oldHash,
                        Instant.now().plusSeconds(3600),
                        null,
                        "web",
                        Instant.now());
        when(refreshSessionRepository.findByTokenHash(oldHash)).thenReturn(Optional.of(storedSession));

        AuthTokenResponse refreshed =
                authService.refresh(new RefreshRequest(loggedIn.refreshToken(), "web"));
        assertThat(refreshed.refreshToken()).isNotEqualTo(loggedIn.refreshToken());
    }

    @Test
    void verifyEmailActivatesUser() {
        UserDocument user = new UserDocument();
        user.setId("user-2");
        user.setEmail("verify@example.com");
        user.setStatus(UserStatus.PENDING_VERIFICATION);

        String raw = "verify-token-xyz";
        AuthTokenDocument tokenDoc =
                new AuthTokenDocument(
                        "tok-1",
                        "user-2",
                        AuthTokenDocument.TokenPurpose.EMAIL_VERIFY,
                        TokenHashUtil.sha256Hex(raw),
                        Instant.now().plusSeconds(3600),
                        null,
                        Instant.now());

        when(authTokenRepository.findByTokenHashAndPurpose(
                        TokenHashUtil.sha256Hex(raw), AuthTokenDocument.TokenPurpose.EMAIL_VERIFY))
                .thenReturn(Optional.of(tokenDoc));
        when(userRepository.findById("user-2")).thenReturn(Optional.of(user));
        when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(authTokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        authService.verifyEmail(new VerifyEmailRequest(raw));
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getEmailVerifiedAt()).isNotNull();
    }

    @Test
    void bootstrapAdminEmailReceivesAdminRoleOnSignupAndLogin() {
        authService.setAdminBootstrapEmails("admin@rentmate.com");
        when(userRepository.existsByEmailIgnoreCase("admin@rentmate.com")).thenReturn(false);
        when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(refreshSessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(authTokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AuthTokenResponse resp =
                authService.signup(
                        new SignupRequest(
                                "Admin@rentmate.com",
                                "StrongPass#2026",
                                "Admin User",
                                "IN",
                                "Hyderabad",
                                Set.of(UserRole.SEEKER)));

        assertThat(resp.user().roles()).contains(UserRole.ADMIN);
    }

    @Test
    void googleLoginCreatesVerifiedUserAndIssuesSession() {
        GoogleTokenVerifier verifier = mock(GoogleTokenVerifier.class);
        authService.setGoogleTokenVerifier(verifier);
        authService.setGoogleClientId("google-client-123.apps.googleusercontent.com");

        when(verifier.verifyIdToken("id-tok-1", "google-client-123.apps.googleusercontent.com"))
                .thenReturn(
                        new GoogleTokenVerifier.GoogleIdentity(
                                "sub-1", "priya@gmail.com", "Priya Sharma", null));
        when(userRepository.findByEmailIgnoreCase("priya@gmail.com")).thenReturn(Optional.empty());
        when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(refreshSessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(authService.getGoogleAuthConfig().enabled()).isTrue();
        AuthTokenResponse resp =
                authService.loginWithGoogle(
                        new AuthDtos.GoogleLoginRequest("id-tok-1", "web-google", null));

        assertThat(resp.user().email()).isEqualTo("priya@gmail.com");
        assertThat(resp.user().displayName()).isEqualTo("Priya Sharma");
        assertThat(resp.user().emailVerified()).isTrue();
        assertThat(resp.user().status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(resp.accessToken()).isNotBlank();
    }

    @Test
    void forgotAndResetPasswordFlowIssuesTokenUpdatesHashAndRevokesSessions() {
        UserDocument user = new UserDocument();
        user.setId("user-reset-1");
        user.setEmail("reset@example.com");
        user.setStatus(UserStatus.ACTIVE);
        user.setPasswordHash(passwordEncoder.encode("OldPass#123"));

        when(userRepository.findByEmailIgnoreCase("reset@example.com")).thenReturn(Optional.of(user));
        when(userRepository.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());
        when(authTokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ActionAckResponse unknownAck =
                authService.requestPasswordReset(new ForgotPasswordRequest("missing@example.com"));
        assertThat(unknownAck.message()).contains("If an account exists");
        verify(emailService, never()).sendPasswordResetEmail(eq("missing@example.com"), any());

        ActionAckResponse knownAck =
                authService.requestPasswordReset(new ForgotPasswordRequest("Reset@example.com"));
        assertThat(knownAck.message()).contains("If an account exists");

        ArgumentCaptor<String> rawTokenCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendPasswordResetEmail(eq("reset@example.com"), rawTokenCaptor.capture());
        String rawResetToken = rawTokenCaptor.getValue();
        assertThat(rawResetToken).isNotBlank();

        AuthTokenDocument storedToken =
                new AuthTokenDocument(
                        "tok-reset-1",
                        "user-reset-1",
                        AuthTokenDocument.TokenPurpose.PASSWORD_RESET,
                        TokenHashUtil.sha256Hex(rawResetToken),
                        Instant.now().plusSeconds(3600),
                        null,
                        Instant.now());
        when(authTokenRepository.findByTokenHashAndPurpose(
                        TokenHashUtil.sha256Hex(rawResetToken),
                        AuthTokenDocument.TokenPurpose.PASSWORD_RESET))
                .thenReturn(Optional.of(storedToken));
        when(userRepository.findById("user-reset-1")).thenReturn(Optional.of(user));
        when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RefreshSessionDocument activeSession =
                new RefreshSessionDocument(
                        "sess-1",
                        "user-reset-1",
                        "hash-1",
                        Instant.now().plusSeconds(3600),
                        null,
                        "web",
                        Instant.now());
        when(refreshSessionRepository.findByUserIdAndRevokedAtIsNull("user-reset-1"))
                .thenReturn(List.of(activeSession));

        ActionAckResponse resetAck =
                authService.resetPassword(new ResetPasswordRequest(rawResetToken, "NewPass#999"));
        assertThat(resetAck.message()).contains("Password updated successfully");
        assertThat(passwordEncoder.matches("NewPass#999", user.getPasswordHash())).isTrue();
        verify(refreshSessionRepository).saveAll(any());

        AuthTokenDocument usedToken =
                new AuthTokenDocument(
                        "tok-reset-1",
                        "user-reset-1",
                        AuthTokenDocument.TokenPurpose.PASSWORD_RESET,
                        TokenHashUtil.sha256Hex(rawResetToken),
                        Instant.now().plusSeconds(3600),
                        Instant.now(),
                        Instant.now());
        when(authTokenRepository.findByTokenHashAndPurpose(
                        TokenHashUtil.sha256Hex(rawResetToken),
                        AuthTokenDocument.TokenPurpose.PASSWORD_RESET))
                .thenReturn(Optional.of(usedToken));

        assertThatThrownBy(
                        () ->
                                authService.resetPassword(
                                        new ResetPasswordRequest(rawResetToken, "AnotherPass#1")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void manualLoginRequiresEmailVerificationAndResendIssuesFreshToken() {
        UserDocument pendingUser = new UserDocument();
        pendingUser.setId("user-pending-1");
        pendingUser.setEmail("pending@example.com");
        pendingUser.setPasswordHash(passwordEncoder.encode("StrongPass#2026"));
        pendingUser.setStatus(UserStatus.PENDING_VERIFICATION);
        pendingUser.setRoles(Set.of(UserRole.SEEKER));

        when(userRepository.findByEmailIgnoreCase("pending@example.com"))
                .thenReturn(Optional.of(pendingUser));
        when(authTokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(refreshSessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(
                        () ->
                                authService.login(
                                        new LoginRequest(
                                                "pending@example.com", "StrongPass#2026", "web")))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("verify your email");

        ActionAckResponse resendAck =
                authService.resendVerification(
                        new ResendVerificationRequest("Pending@example.com"));
        assertThat(resendAck.message()).contains("verification link");

        ArgumentCaptor<String> verifyTokenCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendVerificationEmail(eq("pending@example.com"), verifyTokenCaptor.capture());
        String rawVerifyToken = verifyTokenCaptor.getValue();

        AuthTokenDocument verifyDoc =
                new AuthTokenDocument(
                        "tok-ver-1",
                        "user-pending-1",
                        AuthTokenDocument.TokenPurpose.EMAIL_VERIFY,
                        TokenHashUtil.sha256Hex(rawVerifyToken),
                        Instant.now().plusSeconds(3600),
                        null,
                        Instant.now());
        when(authTokenRepository.findByTokenHashAndPurpose(
                        TokenHashUtil.sha256Hex(rawVerifyToken),
                        AuthTokenDocument.TokenPurpose.EMAIL_VERIFY))
                .thenReturn(Optional.of(verifyDoc));
        when(userRepository.findById("user-pending-1")).thenReturn(Optional.of(pendingUser));

        authService.verifyEmail(new VerifyEmailRequest(rawVerifyToken));

        AuthTokenResponse loggedIn =
                authService.login(new LoginRequest("pending@example.com", "StrongPass#2026", "web"));
        assertThat(loggedIn.accessToken()).isNotBlank();
        assertThat(loggedIn.user().emailVerified()).isTrue();
    }
}
