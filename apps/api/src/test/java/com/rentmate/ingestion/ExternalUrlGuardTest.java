package com.rentmate.ingestion;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rentmate.common.exception.BadRequestException;
import org.junit.jupiter.api.Test;

class ExternalUrlGuardTest {

    private final ExternalUrlGuard guard = new ExternalUrlGuard();

    @Test
    void blocksUnsafeSchemesAndPrivateHosts() {
        assertThatThrownBy(() -> guard.validateSafeUrl("file:///etc/passwd"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> guard.validateSafeUrl("http://localhost:8080/feed.json"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> guard.validateSafeUrl("http://127.0.0.1/feed.json"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> guard.validateSafeUrl("http://169.254.169.254/latest/meta-data/"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void allowsHttpsPublicFeedUrls() {
        var uri = guard.validateSafeUrl("https://feeds.example.com/rentals.json");
        org.assertj.core.api.Assertions.assertThat(uri.getHost()).isEqualTo("feeds.example.com");
    }
}
