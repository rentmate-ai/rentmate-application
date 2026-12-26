package com.rentmate.review;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.common.exception.ResourceNotFoundException;
import com.rentmate.listing.ListingService;
import com.rentmate.review.ReviewDtos.CreateReviewRequest;
import com.rentmate.review.ReviewDtos.ListingReviewsResponse;
import com.rentmate.review.ReviewDtos.ReviewItemDto;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class ReviewService {

    public static final String STATUS_VISIBLE = "VISIBLE";
    public static final String STATUS_HIDDEN = "HIDDEN";

    private final ListingReviewRepository reviewRepository;
    private final ListingService listingService;
    private final UserRepository userRepository;
    private final AuditService auditService;

    public ReviewService(
            ListingReviewRepository reviewRepository,
            ListingService listingService,
            UserRepository userRepository,
            AuditService auditService) {
        this.reviewRepository = reviewRepository;
        this.listingService = listingService;
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    public ListingReviewsResponse listForListing(String listingId) {
        listingService.loadNonDeletedListing(listingId);
        List<ListingReviewDocument> docs =
                reviewRepository.findByListingIdAndStatusOrderByCreatedAtDesc(
                        listingId, STATUS_VISIBLE);
        List<Integer> ratings =
                docs.stream().map(ListingReviewDocument::getRating).filter(r -> r != null).toList();
        Double avg =
                ratings.isEmpty()
                        ? null
                        : Math.round(
                                        ratings.stream().mapToInt(Integer::intValue).average().orElse(0)
                                                * 10.0)
                                / 10.0;
        List<ReviewItemDto> items = docs.stream().map(this::toDto).toList();
        return new ListingReviewsResponse(avg, ratings.size(), items.size(), items);
    }

    public ReviewItemDto createForListing(
            String listingId, AuthenticatedUser principal, CreateReviewRequest req) {
        listingService.loadNonDeletedListing(listingId);
        String authorName =
                userRepository
                        .findById(principal.userId())
                        .map(UserDocument::getDisplayName)
                        .filter(n -> n != null && !n.isBlank())
                        .orElse("RentMate Member");

        Instant now = Instant.now();
        ListingReviewDocument doc = new ListingReviewDocument();
        doc.setId(UUID.randomUUID().toString());
        doc.setListingId(listingId);
        doc.setAuthorUserId(principal.userId());
        doc.setAuthorDisplayName(authorName);
        doc.setRating(req.rating());
        doc.setComment(req.comment().trim());
        doc.setStatus(STATUS_VISIBLE);
        doc.setCreatedAt(now);
        doc.setUpdatedAt(now);
        reviewRepository.save(doc);

        auditService.record(
                principal.userId(),
                "REVIEW_CREATED",
                "LISTING_REVIEW",
                doc.getId(),
                Map.of("listingId", listingId));
        return toDto(doc);
    }

    public void deleteReview(String reviewId, AuthenticatedUser principal) {
        ListingReviewDocument doc =
                reviewRepository
                        .findById(reviewId)
                        .orElseThrow(() -> new ResourceNotFoundException("Review not found."));
        if (!principal.isAdmin() && !principal.userId().equals(doc.getAuthorUserId())) {
            throw new ForbiddenException("You can only delete your own review or comment.");
        }
        doc.setStatus(STATUS_HIDDEN);
        doc.setUpdatedAt(Instant.now());
        reviewRepository.save(doc);
        auditService.record(
                principal.userId(),
                principal.isAdmin() ? "ADMIN_REVIEW_DELETED" : "REVIEW_DELETED",
                "LISTING_REVIEW",
                reviewId,
                Map.of("listingId", doc.getListingId()));
    }

    public ReviewItemDto toDto(ListingReviewDocument doc) {
        return new ReviewItemDto(
                doc.getId(),
                doc.getListingId(),
                doc.getAuthorUserId(),
                doc.getAuthorDisplayName(),
                doc.getRating(),
                doc.getComment(),
                doc.getCreatedAt());
    }
}
