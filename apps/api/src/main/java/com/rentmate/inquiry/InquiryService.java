package com.rentmate.inquiry;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingEnums.ContactVisibility;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingService;
import com.rentmate.notification.NotificationDocument;
import com.rentmate.notification.NotificationRepository;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class InquiryService {

    public record InquiryResponse(
            InquiryDocument inquiry,
            String revealedContactEmail,
            String contactPolicy) {}

    public record InquiryHistoryView(
            List<InquiryDocument> sent, List<InquiryDocument> received) {}

    private final InquiryRepository inquiryRepository;
    private final BlockedUserRepository blockedUserRepository;
    private final ListingService listingService;
    private final UserRepository userRepository;
    private final NotificationRepository notificationRepository;
    private final AuditService auditService;

    public InquiryService(
            InquiryRepository inquiryRepository,
            BlockedUserRepository blockedUserRepository,
            ListingService listingService,
            UserRepository userRepository,
            NotificationRepository notificationRepository,
            AuditService auditService) {
        this.inquiryRepository = inquiryRepository;
        this.blockedUserRepository = blockedUserRepository;
        this.listingService = listingService;
        this.userRepository = userRepository;
        this.notificationRepository = notificationRepository;
        this.auditService = auditService;
    }

    public InquiryResponse createInquiry(
            String listingId, AuthenticatedUser sender, String message) {
        ListingDocument listing = listingService.loadNonDeletedListing(listingId);
        if (listing.getStatus() != ListingStatus.ACTIVE) {
            throw new BadRequestException(
                    "LISTING_UNAVAILABLE", "Inquiries can only be sent to active listings.");
        }
        if (listing.getOwnerUserId() != null && listing.getOwnerUserId().equals(sender.userId())) {
            throw new BadRequestException("SELF_INQUIRY", "You cannot send an inquiry to your own listing.");
        }
        if (listing.getOwnerUserId() != null
                && blockedUserRepository.existsByUserIdAndBlockedUserId(
                        listing.getOwnerUserId(), sender.userId())) {
            throw new ForbiddenException("You cannot contact this listing owner.");
        }

        UserDocument senderDoc = userRepository.findById(sender.userId()).orElse(null);
        String senderName = senderDoc != null ? senderDoc.getDisplayName() : "RentMate Member";
        Instant now = Instant.now();

        InquiryDocument inquiry = new InquiryDocument();
        inquiry.setId(UUID.randomUUID().toString());
        inquiry.setListingId(listingId);
        inquiry.setListingTitle(listing.getTitle());
        inquiry.setOwnerUserId(listing.getOwnerUserId());
        inquiry.setSenderUserId(sender.userId());
        inquiry.setSenderDisplayName(senderName);
        inquiry.setMessage(message.trim());
        inquiry.setStatus("SENT");
        inquiry.setCreatedAt(now);
        inquiryRepository.save(inquiry);

        if (listing.getOwnerUserId() != null) {
            NotificationDocument notif = new NotificationDocument();
            notif.setId(UUID.randomUUID().toString());
            notif.setUserId(listing.getOwnerUserId());
            notif.setNotificationType("INQUIRY_RECEIVED");
            notif.setChannel("IN_APP");
            notif.setStatus("UNREAD");
            notif.setDeduplicationKey("inquiry:" + inquiry.getId());
            notif.setPayload(
                    Map.of(
                            "inquiryId", inquiry.getId(),
                            "listingId", listingId,
                            "listingTitle", listing.getTitle(),
                            "senderName", senderName));
            notif.setSentAt(now);
            notif.setCreatedAt(now);
            notificationRepository.save(notif);
        }

        String revealedEmail = null;
        if (listing.getContactVisibility() == ContactVisibility.AUTHENTICATED_USERS
                && listing.getOwnerUserId() != null) {
            revealedEmail =
                    userRepository
                            .findById(listing.getOwnerUserId())
                            .map(UserDocument::getEmail)
                            .orElse(null);
        }

        auditService.record(
                sender.userId(),
                "INQUIRY_CREATED",
                "LISTING",
                listingId,
                Map.of("inquiryId", inquiry.getId()));

        return new InquiryResponse(
                inquiry,
                revealedEmail,
                listing.getContactVisibility() != null
                        ? listing.getContactVisibility().name()
                        : ContactVisibility.INQUIRY_ONLY.name());
    }

    public InquiryHistoryView getUserInquiries(String userId) {
        return new InquiryHistoryView(
                inquiryRepository.findBySenderUserIdOrderByCreatedAtDesc(userId),
                inquiryRepository.findByOwnerUserIdOrderByCreatedAtDesc(userId));
    }

    public List<BlockedUserDocument> listBlockedUsers(String userId) {
        return blockedUserRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    public BlockedUserDocument blockUser(String userId, String targetUserId) {
        if (userId.equals(targetUserId)) {
            throw new BadRequestException("INVALID_BLOCK", "Cannot block yourself.");
        }
        return blockedUserRepository
                .findByUserIdAndBlockedUserId(userId, targetUserId)
                .orElseGet(
                        () ->
                                blockedUserRepository.save(
                                        new BlockedUserDocument(
                                                UUID.randomUUID().toString(),
                                                userId,
                                                targetUserId,
                                                Instant.now())));
    }

    public void unblockUser(String userId, String targetUserId) {
        blockedUserRepository
                .findByUserIdAndBlockedUserId(userId, targetUserId)
                .ifPresent(blockedUserRepository::delete);
    }
}
