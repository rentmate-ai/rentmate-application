package com.rentmate.listing;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rentmate.auth.JwtAuthenticationFilter;
import com.rentmate.auth.JwtService;
import com.rentmate.auth.SecurityConfig;
import com.rentmate.moderation.AdminModerationController;
import com.rentmate.moderation.ModerationService;
import com.rentmate.user.UserRole;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        controllers = {ListingController.class, AdminModerationController.class},
        properties = {"rentmate.mongo.enabled=false", "mongock.enabled=false"})
@Import({
    SecurityConfig.class,
    JwtService.class,
    JwtAuthenticationFilter.class,
    ListingsSecurityWebTest.Mocks.class
})
class ListingsSecurityWebTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private ListingService listingService;

    @Test
    void unauthenticatedPostListingReturns401Envelope() throws Exception {
        mockMvc
                .perform(
                        post("/api/v1/listings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void publicGetListingsAllowedWithoutAuth() throws Exception {
        when(listingService.listPublicActive(anyInt())).thenReturn(List.of());
        mockMvc
                .perform(get("/api/v1/listings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    void nonAdminCannotAccessAdminReviewQueue() throws Exception {
        String seekerToken =
                jwtService.issueAccessToken("user-1", "seeker@example.com", Set.of(UserRole.SEEKER));

        mockMvc
                .perform(
                        get("/api/v1/admin/listings/review-queue")
                                .header("Authorization", "Bearer " + seekerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Configuration
    static class Mocks {
        @Bean
        ListingService listingService() {
            return mock(ListingService.class);
        }

        @Bean
        ModerationService moderationService() {
            return mock(ModerationService.class);
        }

        @Bean
        ListingController listingController(ListingService listingService) {
            return new ListingController(listingService);
        }

        @Bean
        AdminModerationController adminModerationController(ModerationService moderationService) {
            return new AdminModerationController(moderationService);
        }
    }
}
