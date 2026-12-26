package com.rentmate.review;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.review.ReviewDtos.CreateAppFeedbackRequest;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import com.rentmate.user.UserRole;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AppFeedbackServiceTest {

    @Test
    void createsListsFiltersAndModeratesAppFeedback() {
        AppFeedbackRepository repo = mock(AppFeedbackRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        AuditService auditService = mock(AuditService.class);
        AppFeedbackService service = new AppFeedbackService(repo, userRepo, auditService);

        UserDocument user = new UserDocument();
        user.setId("u-1");
        user.setDisplayName("Karthik");
        when(userRepo.findById("u-1")).thenReturn(Optional.of(user));
        when(repo.save(any(AppFeedbackDocument.class))).thenAnswer(i -> i.getArgument(0));

        AuthenticatedUser seeker = new AuthenticatedUser("u-1", "k@example.com", Set.of(UserRole.SEEKER));
        var created =
                service.create(
                        seeker,
                        new CreateAppFeedbackRequest(
                                5, "SEARCH_AI", "Great nearby search", "Landmark search works smoothly."));

        assertEquals("Karthik", created.authorDisplayName());
        assertEquals("SEARCH_AI", created.category());
        assertEquals(5, created.rating());

        AppFeedbackDocument d1 = new AppFeedbackDocument();
        d1.setId("fb-1");
        d1.setAuthorUserId("u-1");
        d1.setAuthorDisplayName("Karthik");
        d1.setCategory("SEARCH_AI");
        d1.setRating(5);
        d1.setTitle("Great nearby search");
        d1.setComment("Landmark search works smoothly.");
        d1.setStatus(ReviewService.STATUS_VISIBLE);
        d1.setCreatedAt(Instant.now());

        AppFeedbackDocument d2 = new AppFeedbackDocument();
        d2.setId("fb-2");
        d2.setAuthorUserId("u-2");
        d2.setAuthorDisplayName("Meera");
        d2.setCategory("FEATURE_REQUEST");
        d2.setRating(4);
        d2.setComment("Please add metro station filters.");
        d2.setStatus(ReviewService.STATUS_VISIBLE);
        d2.setCreatedAt(Instant.now());

        when(repo.findByStatusOrderByCreatedAtDesc(ReviewService.STATUS_VISIBLE))
                .thenReturn(List.of(d1, d2));

        var all = service.listVisible(null);
        assertEquals(4.5, all.averageRating());
        assertEquals(2, all.items().size());

        var filtered = service.listVisible("FEATURE_REQUEST");
        assertEquals(1, filtered.items().size());
        assertEquals("Meera", filtered.items().get(0).authorDisplayName());

        when(repo.findById("fb-2")).thenReturn(Optional.of(d2));
        assertThrows(ForbiddenException.class, () -> service.deleteFeedback("fb-2", seeker));

        AuthenticatedUser admin = new AuthenticatedUser("admin-1", "admin@example.com", Set.of(UserRole.ADMIN));
        service.deleteFeedback("fb-2", admin);
        assertEquals(ReviewService.STATUS_HIDDEN, d2.getStatus());
    }
}
