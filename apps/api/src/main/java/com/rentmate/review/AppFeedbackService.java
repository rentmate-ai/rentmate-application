package com.rentmate.review;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.common.exception.ResourceNotFoundException;
import com.rentmate.review.ReviewDtos.AppFeedbackItemDto;
import com.rentmate.review.ReviewDtos.AppFeedbackListResponse;
import com.rentmate.review.ReviewDtos.CreateAppFeedbackRequest;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AppFeedbackService {

    private static final Set<String> ALLOWED_CATEGORIES =
            Set.of("GENERAL", "FEATURE_REQUEST", "BUG_REPORT", "UI_UX", "SEARCH_AI");

    private final AppFeedbackRepository feedbackRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    public AppFeedbackService(
            AppFeedbackRepository feedbackRepository,
            UserRepository userRepository,
            AuditService auditService) {
        this.feedbackRepository = feedbackRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    public AppFeedbackListResponse listVisible(String category) {
        List<AppFeedbackDocument> allVisible =
                feedbackRepository.findByStatusOrderByCreatedAtDesc(ReviewService.STATUS_VISIBLE);

        List<Integer> ratings =
                allVisible.stream()
                        .map(AppFeedbackDocument::getRating)
                        .filter(r -> r != null)
                        .toList();
        Double avg =
                ratings.isEmpty()
                        ? null
                        : Math.round(
                                        ratings.stream().mapToInt(Integer::intValue).average().orElse(0)
                                                * 10.0)
                                / 10.0;

        String normalizedCategory =
                category != null && !category.isBlank()
                        ? category.trim().toUpperCase(Locale.ROOT)
                        : null;
        List<AppFeedbackItemDto> items =
                allVisible.stream()
                        .filter(
                                d ->
                                        normalizedCategory == null
                                                || normalizedCategory.equals(d.getCategory()))
                        .map(this::toDto)
                        .toList();

        return new AppFeedbackListResponse(avg, ratings.size(), allVisible.size(), items);
    }

    public AppFeedbackItemDto create(
            AuthenticatedUser principal, CreateAppFeedbackRequest req) {
        String authorName =
                userRepository
                        .findById(principal.userId())
                        .map(UserDocument::getDisplayName)
                        .filter(n -> n != null && !n.isBlank())
                        .orElse("RentMate User");

        String category =
                req.category() != null
                        ? req.category().trim().toUpperCase(Locale.ROOT)
                        : "GENERAL";
        if (!ALLOWED_CATEGORIES.contains(category)) {
            category = "GENERAL";
        }

        String title =
                req.title() != null && !req.title().isBlank() ? req.title().trim() : null;

        Instant now = Instant.now();
        AppFeedbackDocument doc = new AppFeedbackDocument();
        doc.setId(UUID.randomUUID().toString());
        doc.setAuthorUserId(principal.userId());
        doc.setAuthorDisplayName(authorName);
        doc.setCategory(category);
        doc.setRating(req.rating());
        doc.setTitle(title);
        doc.setComment(req.comment().trim());
        doc.setStatus(ReviewService.STATUS_VISIBLE);
        doc.setCreatedAt(now);
        doc.setUpdatedAt(now);
        feedbackRepository.save(doc);

        auditService.record(
                principal.userId(),
                "APP_FEEDBACK_CREATED",
                "APP_FEEDBACK",
                doc.getId(),
                Map.of("category", category));
        return toDto(doc);
    }

    public void deleteFeedback(String feedbackId, AuthenticatedUser principal) {
        AppFeedbackDocument doc =
                feedbackRepository
                        .findById(feedbackId)
                        .orElseThrow(() -> new ResourceNotFoundException("Feedback not found."));
        if (!principal.isAdmin() && !principal.userId().equals(doc.getAuthorUserId())) {
            throw new ForbiddenException("You can only delete your own feedback.");
        }
        doc.setStatus(ReviewService.STATUS_HIDDEN);
        doc.setUpdatedAt(Instant.now());
        feedbackRepository.save(doc);

        auditService.record(
                principal.userId(),
                "APP_FEEDBACK_DELETED",
                "APP_FEEDBACK",
                feedbackId,
                Map.of());
    }

    private AppFeedbackItemDto toDto(AppFeedbackDocument doc) {
        return new AppFeedbackItemDto(
                doc.getId(),
                doc.getAuthorUserId(),
                doc.getAuthorDisplayName(),
                doc.getRating(),
                doc.getCategory(),
                doc.getTitle(),
                doc.getComment(),
                doc.getCreatedAt());
    }
}
