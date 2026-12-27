package com.rentmate.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rentmate.common.exception.UnauthorizedException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class HttpGoogleTokenVerifier implements GoogleTokenVerifier {

    private static final Set<String> VALID_ISSUERS =
            Set.of("accounts.google.com", "https://accounts.google.com");

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public HttpGoogleTokenVerifier(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Override
    public GoogleIdentity verifyIdToken(String idToken, String expectedClientId) {
        if (idToken == null || idToken.isBlank()) {
            throw new UnauthorizedException("INVALID_GOOGLE_TOKEN", "Missing Google credential.");
        }
        try {
            String url =
                    "https://oauth2.googleapis.com/tokeninfo?id_token="
                            + URLEncoder.encode(idToken.trim(), StandardCharsets.UTF_8);
            HttpRequest request =
                    HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofSeconds(6))
                            .GET()
                            .build();
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new UnauthorizedException(
                        "INVALID_GOOGLE_TOKEN", "Google rejected the sign-in token.");
            }
            return parseAndValidate(objectMapper.readTree(response.body()), expectedClientId);
        } catch (UnauthorizedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new UnauthorizedException(
                    "GOOGLE_VERIFICATION_FAILED", "Could not verify Google sign-in token.");
        }
    }

    static GoogleIdentity parseAndValidate(JsonNode root, String expectedClientId) {
        String aud = root.path("aud").asText("").trim();
        if (expectedClientId != null
                && !expectedClientId.isBlank()
                && !expectedClientId.equals(aud)) {
            throw new UnauthorizedException(
                    "GOOGLE_AUDIENCE_MISMATCH",
                    "Google token was not issued for this RentMate AI client.");
        }

        String iss = root.path("iss").asText("").trim();
        if (!iss.isEmpty() && !VALID_ISSUERS.contains(iss)) {
            throw new UnauthorizedException("INVALID_GOOGLE_ISSUER", "Invalid Google token issuer.");
        }

        long exp = root.path("exp").asLong(0L);
        if (exp > 0 && exp <= Instant.now().getEpochSecond()) {
            throw new UnauthorizedException("EXPIRED_GOOGLE_TOKEN", "Google sign-in token expired.");
        }

        String verified = root.path("email_verified").asText("").trim().toLowerCase(Locale.ROOT);
        if (!"true".equals(verified)) {
            throw new UnauthorizedException(
                    "GOOGLE_EMAIL_UNVERIFIED", "Google account email must be verified.");
        }

        String email = root.path("email").asText("").trim().toLowerCase(Locale.ROOT);
        if (email.isBlank()) {
            throw new UnauthorizedException(
                    "GOOGLE_EMAIL_MISSING", "Google account email was not shared.");
        }

        String sub = root.path("sub").asText("").trim();
        String name = root.path("name").asText("").trim();
        if (name.isBlank()) {
            name = email.split("@", 2)[0];
        }
        String picture = root.path("picture").asText(null);
        return new GoogleIdentity(sub, email, name, picture);
    }
}
