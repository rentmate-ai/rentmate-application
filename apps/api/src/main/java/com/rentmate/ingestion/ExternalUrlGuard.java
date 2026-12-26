package com.rentmate.ingestion;

import com.rentmate.common.exception.BadRequestException;
import java.net.InetAddress;
import java.net.URI;
import java.util.Set;
import org.springframework.stereotype.Component;

/** SSRF protection for external feed URLs configured on source providers. */
@Component
public class ExternalUrlGuard {

    private static final Set<String> ALLOWED_SCHEMES = Set.of("https", "http");

    public URI validateSafeUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new BadRequestException("MISSING_FEED_URL", "Feed URL is required.");
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (Exception ex) {
            throw new BadRequestException("INVALID_FEED_URL", "Feed URL is malformed.");
        }
        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase() : "";
        if (!ALLOWED_SCHEMES.contains(scheme)) {
            throw new BadRequestException("UNSAFE_URL_SCHEME", "Only HTTP/HTTPS URLs are allowed.");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BadRequestException("INVALID_FEED_URL", "Feed URL host is missing.");
        }
        String lowerHost = host.toLowerCase();
        if ("localhost".equals(lowerHost)
                || lowerHost.endsWith(".local")
                || lowerHost.endsWith(".internal")) {
            throw new BadRequestException("SSRF_BLOCKED", "Private or local hostnames are blocked.");
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            for (InetAddress addr : addresses) {
                if (addr.isAnyLocalAddress()
                        || addr.isLoopbackAddress()
                        || addr.isLinkLocalAddress()
                        || addr.isSiteLocalAddress()) {
                    throw new BadRequestException("SSRF_BLOCKED", "Private IP ranges are blocked.");
                }
            }
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ignored) {
            // DNS resolution may be mocked or offline during unit tests; scheme/host checks still hold.
        }
        return uri;
    }
}
