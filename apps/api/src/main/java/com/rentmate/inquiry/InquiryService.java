package com.rentmate.inquiry;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingEnums.ContactVisibility;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingService;
import com.rentmate.notification.EmailService;
import com.rentmate.notification.NotificationDocument;
import com.rentmate.notification.NotificationPreferenceDocument;
import com.rentmate.notification.NotificationPreferenceRepository;
import com.rentmate.notification.NotificationRepository;
import com.rentmate.notification.UserPresenceService;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import com.rentmate.user.UserStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class InquiryService {

    public record InquiryResponse(
            InquiryDocument inquiry,
            String revealedContactEmail,
            String contactPolicy) {}

    public record InquiryHistoryView(
            List<InquiryDocument> sent, List<InquiryDocument> received) {}

    public record ChatMessageDto(
            String id,
            String threadId,
            String listingId,
            String senderUserId,
            String senderDisplayName,
            String body,
            Instant createdAt) {}

    public record ChatThreadView(
            String threadId,
            String listingId,
            String listingTitle,
            String ownerUserId,
            String ownerDisplayName,
            String seekerUserId,
            String seekerDisplayName,
            long unreadCount,
            String lastMessagePreview,
            Instant lastMessageAt,
            List<ChatMessageDto> messages) {}

    private final InquiryRepository inquiryRepository;
    private final BlockedUserRepository blockedUserRepository;
    private final ListingService listingService;
    private final UserRepository userRepository;
    private final NotificationRepository notificationRepository;
    private final AuditService auditService;
    private ListingChatMessageRepository chatMessageRepository;
    private EmailService emailService;
    private NotificationPreferenceRepository notificationPreferenceRepository;
    private UserPresenceService userPresenceService;
    private String appBaseUrl = "http://localhost:3000";

    @Autowired(required = false)
    public void setChatMessageRepository(ListingChatMessageRepository chatMessageRepository) {
        this.chatMessageRepository = chatMessageRepository;
    }

    @Autowired(required = false)
    public void setEmailService(EmailService emailService) {
        this.emailService = emailService;
    }

    @Autowired(required = false)
    public void setNotificationPreferenceRepository(
            NotificationPreferenceRepository notificationPreferenceRepository) {
        this.notificationPreferenceRepository = notificationPreferenceRepository;
    }

    @Autowired(required = false)
    public void setUserPresenceService(UserPresenceService userPresenceService) {
        this.userPresenceService = userPresenceService;
    }

    @Autowired(required = false)
    public void setAppBaseUrl(
            @Value("${rentmate.app-base-url:http://localhost:3000}") String appBaseUrl) {
        if (appBaseUrl != null && !appBaseUrl.isBlank()) {
            this.appBaseUrl = appBaseUrl.trim().replaceAll("/+$", "");
        }
    }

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
        if (userPresenceService != null) {
            userPresenceService.markActive(sender.userId());
        }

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

        if (chatMessageRepository != null && listing.getOwnerUserId() != null) {
            ListingChatMessageDocument chatMsg = new ListingChatMessageDocument();
            chatMsg.setId(UUID.randomUUID().toString());
            chatMsg.setThreadId(threadId(listingId, sender.userId(), listing.getOwnerUserId()));
            chatMsg.setListingId(listingId);
            chatMsg.setListingTitle(listing.getTitle());
            chatMsg.setOwnerUserId(listing.getOwnerUserId());
            chatMsg.setSeekerUserId(sender.userId());
            chatMsg.setSenderUserId(sender.userId());
            chatMsg.setSenderDisplayName(senderName);
            chatMsg.setBody(message.trim());
            chatMsg.setReadByRecipient(false);
            chatMsg.setCreatedAt(now);
            chatMessageRepository.save(chatMsg);
        }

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
                            "senderName", senderName,
                            "messagePreview", previewSnippet(message)));
            notif.setSentAt(now);
            notif.setCreatedAt(now);
            notificationRepository.save(notif);

            notifyRecipientByEmail(
                    listing.getOwnerUserId(),
                    "New inquiry for \"" + listing.getTitle() + "\"",
                    senderName
                            + " sent a message about your listing \""
                            + listing.getTitle()
                            + "\":\n\n\""
                            + previewSnippet(message)
                            + "\"\n\nView and reply on RentMate AI:\n"
                            + appBaseUrl
                            + "/inquiries");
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

    public ChatThreadView getListingChat(
            String listingId, AuthenticatedUser viewer, String requestedSeekerUserId) {
        ListingDocument listing = listingService.loadNonDeletedListing(listingId);
        String ownerId = listing.getOwnerUserId();
        if (ownerId == null || ownerId.isBlank()) {
            throw new BadRequestException(
                    "NO_OWNER_ACCOUNT", "This imported post does not have a direct owner chat account.");
        }

        boolean viewerIsOwner = ownerId.equals(viewer.userId());
        String seekerId =
                viewerIsOwner && requestedSeekerUserId != null && !requestedSeekerUserId.isBlank()
                        ? requestedSeekerUserId.trim()
                        : viewer.userId();

        if (viewerIsOwner && seekerId.equals(ownerId)) {
            throw new BadRequestException(
                    "SEEKER_REQUIRED", "Select a seeker conversation from Messages to reply.");
        }

        String tid = threadId(listingId, seekerId, ownerId);
        List<ListingChatMessageDocument> docs =
                chatMessageRepository != null
                        ? chatMessageRepository.findByThreadIdOrderByCreatedAtAsc(tid)
                        : List.of();

        // Mark unread messages directed at viewer as read
        if (chatMessageRepository != null) {
            List<ListingChatMessageDocument> toUpdate = new ArrayList<>();
            for (ListingChatMessageDocument d : docs) {
                if (!d.isReadByRecipient() && !viewer.userId().equals(d.getSenderUserId())) {
                    d.setReadByRecipient(true);
                    toUpdate.add(d);
                }
            }
            if (!toUpdate.isEmpty()) {
                chatMessageRepository.saveAll(toUpdate);
            }
        }

        return buildThreadView(tid, listingId, listing.getTitle(), ownerId, seekerId, viewer.userId(), docs);
    }

    public ChatThreadView sendListingChatMessage(
            String listingId,
            AuthenticatedUser sender,
            String body,
            String requestedSeekerUserId) {
        ListingDocument listing = listingService.loadNonDeletedListing(listingId);
        if (listing.getStatus() != ListingStatus.ACTIVE) {
            throw new BadRequestException(
                    "LISTING_UNAVAILABLE", "Chat is only available on active listings.");
        }
        String ownerId = listing.getOwnerUserId();
        if (ownerId == null || ownerId.isBlank()) {
            throw new BadRequestException(
                    "NO_OWNER_ACCOUNT", "This post does not have an owner account on RentMate.");
        }

        boolean senderIsOwner = ownerId.equals(sender.userId());
        String seekerId;
        String recipientId;
        if (senderIsOwner) {
            if (requestedSeekerUserId == null || requestedSeekerUserId.isBlank()) {
                throw new BadRequestException(
                        "SEEKER_REQUIRED", "Target seeker user ID is required to reply.");
            }
            seekerId = requestedSeekerUserId.trim();
            if (seekerId.equals(ownerId)) {
                throw new BadRequestException("SELF_CHAT", "You cannot chat with yourself.");
            }
            recipientId = seekerId;
        } else {
            seekerId = sender.userId();
            recipientId = ownerId;
        }

        if (blockedUserRepository.existsByUserIdAndBlockedUserId(recipientId, sender.userId())) {
            throw new ForbiddenException("You cannot send messages to this user.");
        }

        UserDocument senderDoc = userRepository.findById(sender.userId()).orElse(null);
        String senderName =
                senderDoc != null && senderDoc.getDisplayName() != null
                        ? senderDoc.getDisplayName()
                        : "RentMate Member";
        Instant now = Instant.now();
        String tid = threadId(listingId, seekerId, ownerId);
        if (userPresenceService != null) {
            userPresenceService.markActive(sender.userId());
        }

        if (chatMessageRepository != null) {
            ListingChatMessageDocument doc = new ListingChatMessageDocument();
            doc.setId(UUID.randomUUID().toString());
            doc.setThreadId(tid);
            doc.setListingId(listingId);
            doc.setListingTitle(listing.getTitle());
            doc.setOwnerUserId(ownerId);
            doc.setSeekerUserId(seekerId);
            doc.setSenderUserId(sender.userId());
            doc.setSenderDisplayName(senderName);
            doc.setBody(body.trim());
            doc.setReadByRecipient(false);
            doc.setCreatedAt(now);
            chatMessageRepository.save(doc);
        }

        NotificationDocument notif = new NotificationDocument();
        notif.setId(UUID.randomUUID().toString());
        notif.setUserId(recipientId);
        notif.setNotificationType("CHAT_MESSAGE_RECEIVED");
        notif.setChannel("IN_APP");
        notif.setStatus("UNREAD");
        notif.setDeduplicationKey("chat:" + tid + ":" + now.toEpochMilli());
        notif.setPayload(
                Map.of(
                        "threadId", tid,
                        "listingId", listingId,
                        "listingTitle", listing.getTitle(),
                        "senderName", senderName,
                        "messagePreview", previewSnippet(body)));
        notif.setSentAt(now);
        notif.setCreatedAt(now);
        notificationRepository.save(notif);

        notifyRecipientByEmail(
                recipientId,
                "New message from " + senderName + " on \"" + listing.getTitle() + "\"",
                senderName
                        + " sent you a message regarding \""
                        + listing.getTitle()
                        + "\":\n\n\""
                        + previewSnippet(body)
                        + "\"\n\nOpen chat & reply:\n"
                        + appBaseUrl
                        + "/inquiries");

        auditService.record(
                sender.userId(),
                "CHAT_MESSAGE_SENT",
                "LISTING",
                listingId,
                Map.of("threadId", tid));

        List<ListingChatMessageDocument> docs =
                chatMessageRepository != null
                        ? chatMessageRepository.findByThreadIdOrderByCreatedAtAsc(tid)
                        : List.of();
        return buildThreadView(tid, listingId, listing.getTitle(), ownerId, seekerId, sender.userId(), docs);
    }

    public long countUnreadChats(String userId) {
        if (chatMessageRepository == null || userId == null || userId.isBlank()) {
            return 0L;
        }
        return chatMessageRepository
                .findByOwnerUserIdOrSeekerUserIdOrderByCreatedAtDesc(userId, userId)
                .stream()
                .filter(m -> !m.isReadByRecipient() && !userId.equals(m.getSenderUserId()))
                .count();
    }

    public List<ChatThreadView> listMyChats(String userId) {
        if (chatMessageRepository == null) {
            return List.of();
        }
        List<ListingChatMessageDocument> all =
                chatMessageRepository.findByOwnerUserIdOrSeekerUserIdOrderByCreatedAtDesc(userId, userId);

        Map<String, List<ListingChatMessageDocument>> grouped = new LinkedHashMap<>();
        for (ListingChatMessageDocument m : all) {
            grouped.computeIfAbsent(m.getThreadId(), k -> new ArrayList<>()).add(m);
        }

        List<ChatThreadView> views = new ArrayList<>();
        for (Map.Entry<String, List<ListingChatMessageDocument>> entry : grouped.entrySet()) {
            List<ListingChatMessageDocument> descList = entry.getValue();
            List<ListingChatMessageDocument> ascList = new ArrayList<>(descList);
            ascList.sort((a, b) -> a.getCreatedAt().compareTo(b.getCreatedAt()));
            ListingChatMessageDocument latest = descList.get(0);
            views.add(
                    buildThreadView(
                            entry.getKey(),
                            latest.getListingId(),
                            latest.getListingTitle(),
                            latest.getOwnerUserId(),
                            latest.getSeekerUserId(),
                            userId,
                            ascList));
        }
        return views;
    }

    private ChatThreadView buildThreadView(
            String threadId,
            String listingId,
            String listingTitle,
            String ownerId,
            String seekerId,
            String viewerId,
            List<ListingChatMessageDocument> docs) {
        String ownerName =
                userRepository
                        .findById(ownerId)
                        .map(UserDocument::getDisplayName)
                        .orElse("Listing Owner");
        String seekerName =
                userRepository
                        .findById(seekerId)
                        .map(UserDocument::getDisplayName)
                        .orElse("Seeker");

        long unread =
                docs.stream()
                        .filter(d -> !d.isReadByRecipient() && !viewerId.equals(d.getSenderUserId()))
                        .count();
        ListingChatMessageDocument last = docs.isEmpty() ? null : docs.get(docs.size() - 1);
        List<ChatMessageDto> msgDtos =
                docs.stream()
                        .map(
                                d ->
                                        new ChatMessageDto(
                                                d.getId(),
                                                d.getThreadId(),
                                                d.getListingId(),
                                                d.getSenderUserId(),
                                                d.getSenderDisplayName(),
                                                d.getBody(),
                                                d.getCreatedAt()))
                        .toList();

        return new ChatThreadView(
                threadId,
                listingId,
                listingTitle,
                ownerId,
                ownerName,
                seekerId,
                seekerName,
                unread,
                last != null ? last.getBody() : null,
                last != null ? last.getCreatedAt() : null,
                msgDtos);
    }

    public static String threadId(String listingId, String seekerUserId, String ownerUserId) {
        return listingId + ":" + seekerUserId + ":" + ownerUserId;
    }

    private void notifyRecipientByEmail(
            String recipientUserId, String subject, String messageBody) {
        if (emailService == null || recipientUserId == null || recipientUserId.isBlank()) {
            return;
        }
        if (userPresenceService != null && userPresenceService.isUserOnline(recipientUserId)) {
            return;
        }
        if (notificationPreferenceRepository != null) {
            boolean emailEnabled =
                    notificationPreferenceRepository
                            .findById(recipientUserId)
                            .map(NotificationPreferenceDocument::isEmailEnabled)
                            .orElse(true);
            if (!emailEnabled) {
                return;
            }
        }
        userRepository
                .findById(recipientUserId)
                .filter(
                        u ->
                                u.getStatus() != UserStatus.SUSPENDED
                                        && u.getStatus() != UserStatus.DELETED
                                        && u.getDeletedAt() == null)
                .filter(
                        u ->
                                u.getEmail() != null
                                        && !u.getEmail().isBlank()
                                        && u.getEmail().contains("@"))
                .ifPresent(
                        user -> {
                            String recipientName =
                                    user.getDisplayName() != null && !user.getDisplayName().isBlank()
                                            ? user.getDisplayName()
                                            : "there";
                            emailService.sendAlertEmail(
                                    user.getEmail(),
                                    subject,
                                    "Hi " + recipientName + ",\n\n" + messageBody);
                        });
    }

    private static String previewSnippet(String text) {
        if (text == null) {
            return "";
        }
        String clean = text.trim();
        return clean.length() > 500 ? clean.substring(0, 500) + "..." : clean;
    }
}
