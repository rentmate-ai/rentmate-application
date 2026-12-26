package com.rentmate.auth;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthDtos.ActionAckResponse;
import com.rentmate.auth.AuthDtos.AuthTokenResponse;
import com.rentmate.auth.AuthDtos.AuthUserSummary;
import com.rentmate.auth.AuthDtos.ForgotPasswordRequest;
import com.rentmate.auth.AuthDtos.LoginRequest;
import com.rentmate.auth.AuthDtos.RefreshRequest;
import com.rentmate.auth.AuthDtos.ResetPasswordRequest;
import com.rentmate.auth.AuthDtos.SignupRequest;
import com.rentmate.auth.AuthDtos.VerifyEmailRequest;
import com.rentmate.common.crypto.TokenHashUtil;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ConflictException;
import com.rentmate.common.exception.UnauthorizedException;
import com.rentmate.notification.EmailService;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import com.rentmate.user.UserRole;
import com.rentmate.user.UserStatus;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshSessionRepository refreshSessionRepository;
    private final AuthTokenRepository authTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final EmailService emailService;
    private final AuditService auditService;
    private final long refreshTtlSeconds;
    private final String defaultCountry;
    private final String defaultLocale;
    private final String defaultTimezone;

    public AuthService(
            UserRepository userRepository,
            RefreshSessionRepository refreshSessionRepository,
            AuthTokenRepository authTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            EmailService emailService,
            AuditService auditService,
            @Value("${rentmate.security.refresh-ttl-seconds:2592000}") long refreshTtlSeconds,
            @Value("${rentmate.defaults.country:IN}") String defaultCountry,
            @Value("${rentmate.defaults.locale:en-IN}") String defaultLocale,
            @Value("${rentmate.defaults.timezone:Asia/Kolkata}") String defaultTimezone) {
        this.userRepository = userRepository;
        this.refreshSessionRepository = refreshSessionRepository;
        this.authTokenRepository = authTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.emailService = emailService;
        this.auditService = auditService;
        this.refreshTtlSeconds = refreshTtlSeconds;
        this.defaultCountry = defaultCountry;
        this.defaultLocale = defaultLocale;
        this.defaultTimezone = defaultTimezone;
    }

    public AuthTokenResponse signup(SignupRequest req) {
        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("EMAIL_EXISTS", "An account with this email already exists.");
        }

        Set<UserRole> assignedRoles = resolvePublicRoles(req.roles());
        Instant now = Instant.now();

        UserDocument user = new UserDocument();
        user.setId(UUID.randomUUID().toString());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setDisplayName(req.displayName().trim());
        user.setStatus(UserStatus.PENDING_VERIFICATION);
        user.setRoles(assignedRoles);
        user.setCountryCode(
                req.countryCode() != null && !req.countryCode().isBlank()
                        ? req.countryCode().trim().toUpperCase(Locale.ROOT)
                        : defaultCountry);
        user.setCity(req.city() != null && !req.city().isBlank() ? req.city().trim() : null);
        user.setPreferredLocale(defaultLocale);
        user.setTimezone(defaultTimezone);
        user.setContactPreference("INQUIRY_FORM");
        user.setCreatedAt(now);
        user.setUpdatedAt(now);

        userRepository.save(user);

        String verifyToken = issueActionToken(user.getId(), AuthTokenDocument.TokenPurpose.EMAIL_VERIFY, 24);
        emailService.sendVerificationEmail(normalizedEmail, verifyToken);
        auditService.record(user.getId(), "USER_SIGNED_UP", "USER", user.getId(), Map.of("roles", assignedRoles));

        return createSessionResponse(user, "web-signup");
    }

    public AuthTokenResponse login(LoginRequest req) {
        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);
        UserDocument user =
                userRepository
                        .findByEmailIgnoreCase(normalizedEmail)
                        .orElseThrow(
                                () ->
                                        new UnauthorizedException(
                                                "INVALID_CREDENTIALS", "Invalid email or password."));

        if (user.getStatus() == UserStatus.DELETED || user.getStatus() == UserStatus.SUSPENDED) {
            throw new UnauthorizedException("ACCOUNT_DISABLED", "This account cannot be accessed.");
        }
        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password.");
        }

        user.setLastLoginAt(Instant.now());
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);
        auditService.record(user.getId(), "USER_LOGGED_IN", "USER", user.getId(), Map.of());

        return createSessionResponse(user, req.deviceLabel());
    }

    public AuthTokenResponse refresh(RefreshRequest req) {
        Instant now = Instant.now();
        String tokenHash = TokenHashUtil.sha256Hex(req.refreshToken());
        RefreshSessionDocument session =
                refreshSessionRepository
                        .findByTokenHash(tokenHash)
                        .orElseThrow(
                                () -> new UnauthorizedException("INVALID_REFRESH_TOKEN", "Invalid session."));

        if (!session.isActive(now)) {
            throw new UnauthorizedException("EXPIRED_REFRESH_TOKEN", "Session has expired or been revoked.");
        }

        UserDocument user =
                userRepository
                        .findById(session.userId())
                        .orElseThrow(
                                () -> new UnauthorizedException("INVALID_SESSION", "Account not found."));
        if (user.getStatus() == UserStatus.DELETED || user.getStatus() == UserStatus.SUSPENDED) {
            throw new UnauthorizedException("ACCOUNT_DISABLED", "Account is disabled.");
        }

        // Rotate refresh token: revoke the used session before issuing a replacement.
        refreshSessionRepository.save(
                new RefreshSessionDocument(
                        session.id(),
                        session.userId(),
                        session.tokenHash(),
                        session.expiresAt(),
                        now,
                        session.deviceLabel(),
                        session.createdAt()));

        String device = req.deviceLabel() != null ? req.deviceLabel() : session.deviceLabel();
        return createSessionResponse(user, device);
    }

    public ActionAckResponse logout(String rawRefreshToken) {
        String tokenHash = TokenHashUtil.sha256Hex(rawRefreshToken);
        refreshSessionRepository
                .findByTokenHash(tokenHash)
                .ifPresent(
                        session -> {
                            if (session.revokedAt() == null) {
                                refreshSessionRepository.save(
                                        new RefreshSessionDocument(
                                                session.id(),
                                                session.userId(),
                                                session.tokenHash(),
                                                session.expiresAt(),
                                                Instant.now(),
                                                session.deviceLabel(),
                                                session.createdAt()));
                            }
                        });
        return new ActionAckResponse("Logged out.");
    }

    public ActionAckResponse logoutAll(String userId) {
        Instant now = Instant.now();
        List<RefreshSessionDocument> active =
                refreshSessionRepository.findByUserIdAndRevokedAtIsNull(userId);
        List<RefreshSessionDocument> revoked =
                active.stream()
                        .map(
                                s ->
                                        new RefreshSessionDocument(
                                                s.id(),
                                                s.userId(),
                                                s.tokenHash(),
                                                s.expiresAt(),
                                                now,
                                                s.deviceLabel(),
                                                s.createdAt()))
                        .toList();
        refreshSessionRepository.saveAll(revoked);
        auditService.record(userId, "USER_LOGGED_OUT_ALL", "USER", userId, Map.of("revokedCount", revoked.size()));
        return new ActionAckResponse("All active sessions revoked.");
    }

    public ActionAckResponse verifyEmail(VerifyEmailRequest req) {
        Instant now = Instant.now();
        String hash = TokenHashUtil.sha256Hex(req.token());
        AuthTokenDocument tokenDoc =
                authTokenRepository
                        .findByTokenHashAndPurpose(hash, AuthTokenDocument.TokenPurpose.EMAIL_VERIFY)
                        .orElseThrow(
                                () -> new BadRequestException("INVALID_TOKEN", "Verification token is invalid."));

        if (!tokenDoc.isUsable(now)) {
            throw new BadRequestException("EXPIRED_TOKEN", "Verification token has expired or been used.");
        }

        UserDocument user =
                userRepository
                        .findById(tokenDoc.userId())
                        .orElseThrow(() -> new BadRequestException("INVALID_TOKEN", "Account not found."));

        user.setEmailVerifiedAt(now);
        if (user.getStatus() == UserStatus.PENDING_VERIFICATION) {
            user.setStatus(UserStatus.ACTIVE);
        }
        user.setUpdatedAt(now);
        userRepository.save(user);

        markTokenUsed(tokenDoc, now);
        auditService.record(user.getId(), "EMAIL_VERIFIED", "USER", user.getId(), Map.of());
        return new ActionAckResponse("Email verified successfully.");
    }

    public ActionAckResponse forgotPassword(ForgotPasswordRequest req) {
        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);
        userRepository
                .findByEmailIgnoreCase(normalizedEmail)
                .filter(u -> u.getStatus() != UserStatus.DELETED && u.getStatus() != UserStatus.SUSPENDED)
                .ifPresent(
                        user -> {
                            String token =
                                    issueActionToken(
                                            user.getId(), AuthTokenDocument.TokenPurpose.PASSWORD_RESET, 1);
                            emailService.sendPasswordResetEmail(normalizedEmail, token);
                            auditService.record(
                                    user.getId(), "PASSWORD_RESET_REQUESTED", "USER", user.getId(), Map.of());
                        });
        // Always return generic response to prevent account enumeration.
        return new ActionAckResponse("If an account exists for that email, reset instructions were sent.");
    }

    public ActionAckResponse resetPassword(ResetPasswordRequest req) {
        Instant now = Instant.now();
        String hash = TokenHashUtil.sha256Hex(req.token());
        AuthTokenDocument tokenDoc =
                authTokenRepository
                        .findByTokenHashAndPurpose(hash, AuthTokenDocument.TokenPurpose.PASSWORD_RESET)
                        .orElseThrow(() -> new BadRequestException("INVALID_TOKEN", "Reset token is invalid."));

        if (!tokenDoc.isUsable(now)) {
            throw new BadRequestException("EXPIRED_TOKEN", "Reset token has expired or been used.");
        }

        UserDocument user =
                userRepository
                        .findById(tokenDoc.userId())
                        .orElseThrow(() -> new BadRequestException("INVALID_TOKEN", "Account not found."));

        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        user.setUpdatedAt(now);
        userRepository.save(user);

        markTokenUsed(tokenDoc, now);
        logoutAll(user.getId());
        auditService.record(user.getId(), "PASSWORD_RESET_COMPLETED", "USER", user.getId(), Map.of());
        return new ActionAckResponse("Password has been reset.");
    }

    private AuthTokenResponse createSessionResponse(UserDocument user, String deviceLabel) {
        Instant now = Instant.now();
        String rawRefreshToken = TokenHashUtil.generateOpaqueToken();
        RefreshSessionDocument session =
                new RefreshSessionDocument(
                        UUID.randomUUID().toString(),
                        user.getId(),
                        TokenHashUtil.sha256Hex(rawRefreshToken),
                        now.plusSeconds(refreshTtlSeconds),
                        null,
                        deviceLabel,
                        now);
        refreshSessionRepository.save(session);

        String accessToken =
                jwtService.issueAccessToken(user.getId(), user.getEmail(), user.getRoles());

        AuthUserSummary summary =
                new AuthUserSummary(
                        user.getId(),
                        user.getEmail(),
                        user.getDisplayName(),
                        user.getStatus(),
                        user.getRoles(),
                        user.getEmailVerifiedAt() != null,
                        user.getCountryCode(),
                        user.getCity());

        return new AuthTokenResponse(
                accessToken,
                rawRefreshToken,
                "Bearer",
                jwtService.getAccessTtlSeconds(),
                summary);
    }

    private String issueActionToken(
            String userId, AuthTokenDocument.TokenPurpose purpose, int ttlHours) {
        Instant now = Instant.now();
        String raw = TokenHashUtil.generateOpaqueToken();
        authTokenRepository.save(
                new AuthTokenDocument(
                        UUID.randomUUID().toString(),
                        userId,
                        purpose,
                        TokenHashUtil.sha256Hex(raw),
                        now.plus(ttlHours, ChronoUnit.HOURS),
                        null,
                        now));
        return raw;
    }

    private void markTokenUsed(AuthTokenDocument tokenDoc, Instant now) {
        authTokenRepository.save(
                new AuthTokenDocument(
                        tokenDoc.id(),
                        tokenDoc.userId(),
                        tokenDoc.purpose(),
                        tokenDoc.tokenHash(),
                        tokenDoc.expiresAt(),
                        now,
                        tokenDoc.createdAt()));
    }

    private Set<UserRole> resolvePublicRoles(Set<UserRole> requested) {
        if (requested == null || requested.isEmpty()) {
            return EnumSet.of(UserRole.SEEKER, UserRole.OWNER, UserRole.TENANT);
        }
        Set<UserRole> allowed = EnumSet.noneOf(UserRole.class);
        for (UserRole role : requested) {
            if (!role.isPublicSelfAssignable()) {
                throw new BadRequestException(
                        "INVALID_ROLE", "Role " + role + " cannot be self-assigned.");
            }
            allowed.add(role);
        }
        return allowed;
    }
}
