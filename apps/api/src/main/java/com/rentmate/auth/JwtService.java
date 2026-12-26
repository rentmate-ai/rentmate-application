package com.rentmate.auth;

import com.rentmate.user.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final String issuer;
    private final long accessTtlSeconds;

    public JwtService(
            @Value("${rentmate.security.jwt-access-secret}") String secret,
            @Value("${rentmate.security.jwt-issuer:rentmate-ai}") String issuer,
            @Value("${rentmate.security.access-ttl-seconds:900}") long accessTtlSeconds) {
        this.signingKey = Keys.hmacShaKeyFor(derive256BitKey(secret));
        this.issuer = issuer;
        this.accessTtlSeconds = accessTtlSeconds;
    }

    public String issueAccessToken(String userId, String email, Set<UserRole> roles) {
        Instant now = Instant.now();
        List<String> roleNames = roles.stream().map(Enum::name).toList();
        return Jwts.builder()
                .issuer(issuer)
                .subject(userId)
                .claim("email", email)
                .claim("roles", roleNames)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(accessTtlSeconds)))
                .signWith(signingKey)
                .compact();
    }

    public AuthenticatedUser parseAndVerify(String token) {
        Claims claims =
                Jwts.parser()
                        .verifyWith(signingKey)
                        .requireIssuer(issuer)
                        .build()
                        .parseSignedClaims(token)
                        .getPayload();

        String userId = claims.getSubject();
        String email = claims.get("email", String.class);
        List<?> rawRoles = claims.get("roles", List.class);
        Set<UserRole> roles =
                rawRoles == null
                        ? Set.of()
                        : rawRoles.stream()
                                .map(Object::toString)
                                .map(UserRole::valueOf)
                                .collect(Collectors.toSet());
        return new AuthenticatedUser(userId, email, roles);
    }

    public long getAccessTtlSeconds() {
        return accessTtlSeconds;
    }

    private byte[] derive256BitKey(String secret) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(secret.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to initialize JWT signing key", ex);
        }
    }
}
