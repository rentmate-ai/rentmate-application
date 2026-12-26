package com.rentmate.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingEnums.ContactVisibility;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingService;
import com.rentmate.notification.NotificationRepository;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import com.rentmate.user.UserRole;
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
}
