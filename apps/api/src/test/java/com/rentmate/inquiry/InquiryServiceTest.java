package com.rentmate.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingEnums.ContactVisibility;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingService;
import com.rentmate.notification.EmailService;
import com.rentmate.notification.NotificationPreferenceDocument;
import com.rentmate.notification.NotificationPreferenceRepository;
import com.rentmate.notification.NotificationRepository;
import com.rentmate.notification.UserPresenceService;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import com.rentmate.user.UserRole;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class InquiryServiceTest {

    @Test
    void enforcesBlockedUsersSelfInquiryAndContactVisibility() {
        InquiryRepository inquiryRepo = mock(InquiryRepository.class);
        BlockedUserRepository blockedRepo = mock(BlockedUserRepository.class);
        ListingService listingService = mock(ListingService.class);
        UserRepository userRepo = mock(UserRepository.class);
        NotificationRepository notifRepo = mock(NotificationRepository.class);
        AuditService auditService = mock(AuditService.class);

        when(inquiryRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(notifRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ListingDocument listing = new ListingDocument();
        listing.setId("l1");
        listing.setTitle("Sunny room");
        listing.setOwnerUserId("owner-1");
        listing.setStatus(ListingStatus.ACTIVE);
        listing.setContactVisibility(ContactVisibility.INQUIRY_ONLY);
        when(listingService.loadNonDeletedListing("l1")).thenReturn(listing);

        UserDocument ownerDoc = new UserDocument();
        ownerDoc.setId("owner-1");
        ownerDoc.setEmail("owner@example.com");
        when(userRepo.findById("owner-1")).thenReturn(Optional.of(ownerDoc));

        InquiryService service =
                new InquiryService(
                        inquiryRepo, blockedRepo, listingService, userRepo, notifRepo, auditService);

        AuthenticatedUser ownerPrincipal =
                new AuthenticatedUser("owner-1", "owner@example.com", Set.of(UserRole.OWNER));
        AuthenticatedUser seekerPrincipal =
                new AuthenticatedUser("seeker-1", "seeker@example.com", Set.of(UserRole.SEEKER));

        assertThatThrownBy(() -> service.createInquiry("l1", ownerPrincipal, "Hi"))
                .isInstanceOf(BadRequestException.class);

        when(blockedRepo.existsByUserIdAndBlockedUserId("owner-1", "seeker-1")).thenReturn(true);
        assertThatThrownBy(() -> service.createInquiry("l1", seekerPrincipal, "Interested"))
                .isInstanceOf(ForbiddenException.class);

        when(blockedRepo.existsByUserIdAndBlockedUserId("owner-1", "seeker-1")).thenReturn(false);
        InquiryService.InquiryResponse maskedResp =
                service.createInquiry("l1", seekerPrincipal, "Is this available?");
        assertThat(maskedResp.revealedContactEmail()).isNull();

        listing.setContactVisibility(ContactVisibility.AUTHENTICATED_USERS);
        InquiryService.InquiryResponse revealedResp =
                service.createInquiry("l1", seekerPrincipal, "Can I visit?");
        assertThat(revealedResp.revealedContactEmail()).isEqualTo("owner@example.com");
    }

    @Test
    void twoWayChatWithOwnerAndSeekerPersistsAndListsThreads() {
        InquiryRepository inquiryRepo = mock(InquiryRepository.class);
        BlockedUserRepository blockedRepo = mock(BlockedUserRepository.class);
        ListingService listingService = mock(ListingService.class);
        UserRepository userRepo = mock(UserRepository.class);
        NotificationRepository notifRepo = mock(NotificationRepository.class);
        AuditService auditService = mock(AuditService.class);
        ListingChatMessageRepository chatRepo = mock(ListingChatMessageRepository.class);

        java.util.List<ListingChatMessageDocument> savedMessages = new java.util.ArrayList<>();
        when(chatRepo.save(any())).thenAnswer(inv -> {
            ListingChatMessageDocument doc = inv.getArgument(0);
            savedMessages.add(doc);
            return doc;
        });
        when(chatRepo.findByThreadIdOrderByCreatedAtAsc(any())).thenAnswer(inv -> List.copyOf(savedMessages));
        when(chatRepo.findByOwnerUserIdOrSeekerUserIdOrderByCreatedAtDesc("owner-1", "owner-1"))
                .thenAnswer(inv -> List.copyOf(savedMessages));

        ListingDocument listing = new ListingDocument();
        listing.setId("l1");
        listing.setTitle("2BHK in Kondapur");
        listing.setOwnerUserId("owner-1");
        listing.setStatus(ListingStatus.ACTIVE);
        when(listingService.loadNonDeletedListing("l1")).thenReturn(listing);

        UserDocument ownerDoc = new UserDocument();
        ownerDoc.setId("owner-1");
        ownerDoc.setDisplayName("Owner Raj");
        UserDocument seekerDoc = new UserDocument();
        seekerDoc.setId("seeker-1");
        seekerDoc.setDisplayName("Seeker Priya");
        when(userRepo.findById("owner-1")).thenReturn(Optional.of(ownerDoc));
        when(userRepo.findById("seeker-1")).thenReturn(Optional.of(seekerDoc));

        InquiryService service =
                new InquiryService(
                        inquiryRepo, blockedRepo, listingService, userRepo, notifRepo, auditService);
        service.setChatMessageRepository(chatRepo);

        AuthenticatedUser seeker =
                new AuthenticatedUser("seeker-1", "seeker@example.com", Set.of(UserRole.SEEKER));
        AuthenticatedUser owner =
                new AuthenticatedUser("owner-1", "owner@example.com", Set.of(UserRole.OWNER));

        var afterSeeker = service.sendListingChatMessage("l1", seeker, "Hi, can I visit tomorrow?", null);
        assertThat(afterSeeker.messages()).hasSize(1);
        assertThat(afterSeeker.messages().get(0).senderDisplayName()).isEqualTo("Seeker Priya");
        assertThat(service.countUnreadChats("owner-1")).isEqualTo(1L);

        var afterOwner = service.sendListingChatMessage("l1", owner, "Yes, 5 PM works!", "seeker-1");
        assertThat(afterOwner.messages()).hasSize(2);
        assertThat(afterOwner.messages().get(1).body()).isEqualTo("Yes, 5 PM works!");

        var ownerInbox = service.listMyChats("owner-1");
        assertThat(ownerInbox).hasSize(1);
        assertThat(ownerInbox.get(0).seekerDisplayName()).isEqualTo("Seeker Priya");
    }

    @Test
    void sendsEmailAlertsOnInquiryAndChatWhileRespectingEmailPreference() {
        InquiryRepository inquiryRepo = mock(InquiryRepository.class);
        BlockedUserRepository blockedRepo = mock(BlockedUserRepository.class);
        ListingService listingService = mock(ListingService.class);
        UserRepository userRepo = mock(UserRepository.class);
        NotificationRepository notifRepo = mock(NotificationRepository.class);
        AuditService auditService = mock(AuditService.class);
        ListingChatMessageRepository chatRepo = mock(ListingChatMessageRepository.class);
        EmailService emailService = mock(EmailService.class);
        NotificationPreferenceRepository prefRepo = mock(NotificationPreferenceRepository.class);

        when(inquiryRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(notifRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(chatRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(chatRepo.findByThreadIdOrderByCreatedAtAsc(any())).thenReturn(List.of());

        ListingDocument listing = new ListingDocument();
        listing.setId("l1");
        listing.setTitle("Furnished 3BHK Golf Edge");
        listing.setOwnerUserId("owner-1");
        listing.setStatus(ListingStatus.ACTIVE);
        when(listingService.loadNonDeletedListing("l1")).thenReturn(listing);

        UserDocument ownerDoc = new UserDocument();
        ownerDoc.setId("owner-1");
        ownerDoc.setEmail("owner@example.com");
        ownerDoc.setDisplayName("Owner Raj");
        UserDocument seekerDoc = new UserDocument();
        seekerDoc.setId("seeker-1");
        seekerDoc.setEmail("seeker@example.com");
        seekerDoc.setDisplayName("Seeker Priya");
        when(userRepo.findById("owner-1")).thenReturn(Optional.of(ownerDoc));
        when(userRepo.findById("seeker-1")).thenReturn(Optional.of(seekerDoc));

        NotificationPreferenceDocument ownerEnabled = new NotificationPreferenceDocument();
        ownerEnabled.setUserId("owner-1");
        ownerEnabled.setEmailEnabled(true);
        NotificationPreferenceDocument seekerOptedOut = new NotificationPreferenceDocument();
        seekerOptedOut.setUserId("seeker-1");
        seekerOptedOut.setEmailEnabled(false);

        when(prefRepo.findById("owner-1")).thenReturn(Optional.of(ownerEnabled));
        when(prefRepo.findById("seeker-1")).thenReturn(Optional.of(seekerOptedOut));

        InquiryService service =
                new InquiryService(
                        inquiryRepo, blockedRepo, listingService, userRepo, notifRepo, auditService);
        service.setChatMessageRepository(chatRepo);
        service.setEmailService(emailService);
        service.setNotificationPreferenceRepository(prefRepo);
        service.setAppBaseUrl("https://rentmateai.vercel.app/");

        AuthenticatedUser seeker =
                new AuthenticatedUser("seeker-1", "seeker@example.com", Set.of(UserRole.SEEKER));
        AuthenticatedUser owner =
                new AuthenticatedUser("owner-1", "owner@example.com", Set.of(UserRole.OWNER));

        service.createInquiry("l1", seeker, "Interested in visiting this weekend.");
        verify(emailService)
                .sendAlertEmail(
                        eq("owner@example.com"),
                        contains("New inquiry for"),
                        contains("https://rentmateai.vercel.app/inquiries"));

        service.sendListingChatMessage("l1", seeker, "Is parking covered?", null);
        verify(emailService)
                .sendAlertEmail(
                        eq("owner@example.com"),
                        contains("New message from Seeker Priya"),
                        contains("Is parking covered?"));

        service.sendListingChatMessage("l1", owner, "Yes, covered stilt parking.", "seeker-1");
        verify(emailService, never()).sendAlertEmail(eq("seeker@example.com"), any(), any());
    }

    @Test
    void skipsEmailWhenReceiverIsOnlineOnWebsiteAndStillCreatesPushNotification() {
        InquiryRepository inquiryRepo = mock(InquiryRepository.class);
        BlockedUserRepository blockedRepo = mock(BlockedUserRepository.class);
        ListingService listingService = mock(ListingService.class);
        UserRepository userRepo = mock(UserRepository.class);
        NotificationRepository notifRepo = mock(NotificationRepository.class);
        AuditService auditService = mock(AuditService.class);
        ListingChatMessageRepository chatRepo = mock(ListingChatMessageRepository.class);
        EmailService emailService = mock(EmailService.class);
        UserPresenceService presenceService = mock(UserPresenceService.class);

        when(inquiryRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(notifRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(chatRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(chatRepo.findByThreadIdOrderByCreatedAtAsc(any())).thenReturn(List.of());

        ListingDocument listing = new ListingDocument();
        listing.setId("l1");
        listing.setTitle("Studio in Indiranagar");
        listing.setOwnerUserId("owner-1");
        listing.setStatus(ListingStatus.ACTIVE);
        when(listingService.loadNonDeletedListing("l1")).thenReturn(listing);

        UserDocument ownerDoc = new UserDocument();
        ownerDoc.setId("owner-1");
        ownerDoc.setEmail("owner@example.com");
        ownerDoc.setDisplayName("Owner Raj");
        when(userRepo.findById("owner-1")).thenReturn(Optional.of(ownerDoc));
        when(presenceService.isUserOnline("owner-1")).thenReturn(true);

        InquiryService service =
                new InquiryService(
                        inquiryRepo, blockedRepo, listingService, userRepo, notifRepo, auditService);
        service.setChatMessageRepository(chatRepo);
        service.setEmailService(emailService);
        service.setUserPresenceService(presenceService);

        AuthenticatedUser seeker =
                new AuthenticatedUser("seeker-1", "seeker@example.com", Set.of(UserRole.SEEKER));

        service.createInquiry("l1", seeker, "Are utilities included?");
        service.sendListingChatMessage("l1", seeker, "Can I check the room today?", null);

        verify(presenceService, times(2)).markActive("seeker-1");
        verify(emailService, never()).sendAlertEmail(any(), any(), any());
    }
}
