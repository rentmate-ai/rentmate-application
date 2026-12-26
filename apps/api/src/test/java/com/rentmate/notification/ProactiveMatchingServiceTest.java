package com.rentmate.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rentmate.favorite.SavedSearchDocument;
import com.rentmate.favorite.SavedSearchRepository;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDocument.LocationSnapshot;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingRepository;
import com.rentmate.search.SearchDtos.SearchFilter;
import com.rentmate.search.SearchDtos.SearchSort;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;

class ProactiveMatchingServiceTest {

    @Test
    void createsAtMostOneDeduplicatedNotificationPerSavedSearchAndRespectsPreferences() {
        SavedSearchRepository savedRepo = mock(SavedSearchRepository.class);
        ListingRepository listingRepo = mock(ListingRepository.class);
        NotificationRepository notifRepo = mock(NotificationRepository.class);
        NotificationPreferenceRepository prefRepo = mock(NotificationPreferenceRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        EmailService emailService = mock(EmailService.class);

        Map<String, NotificationDocument> notifByDedupe = new ConcurrentHashMap<>();
        when(notifRepo.save(any()))
                .thenAnswer(
                        inv -> {
                            NotificationDocument d = inv.getArgument(0);
                            notifByDedupe.put(d.getDeduplicationKey(), d);
                            return d;
                        });
        when(notifRepo.findByDeduplicationKey(any()))
                .thenAnswer(inv -> Optional.ofNullable(notifByDedupe.get(inv.<String>getArgument(0))));

        ListingDocument listing = new ListingDocument();
        listing.setId("list-1");
        listing.setOwnerUserId("owner-1");
        listing.setTitle("Furnished room in Gachibowli");
        listing.setStatus(ListingStatus.ACTIVE);
        listing.setListingType(ListingType.PRIVATE_ROOM);
        listing.setCurrency("INR");
        listing.setRentMinor(1400000L);
        listing.setLocationSnapshot(
                new LocationSnapshot("IN", "Telangana", "Hyderabad", "Gachibowli", "500032", null));
        when(listingRepo.findById("list-1")).thenReturn(Optional.of(listing));

        SavedSearchDocument search = new SavedSearchDocument();
        search.setId("ss-1");
        search.setUserId("seeker-1");
        search.setName("Hyderabad Rooms");
        search.setNotificationEnabled(true);
        search.setFilters(
                new SearchFilter(
                        null,
                        "IN",
                        "Hyderabad",
                        List.of("Gachibowli"),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        List.of(ListingType.PRIVATE_ROOM),
                        null,
                        "INR",
                        null,
                        1500000L,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        SearchSort.RELEVANCE));
        when(savedRepo.findAll()).thenReturn(List.of(search));

        UserDocument seeker = new UserDocument();
        seeker.setId("seeker-1");
        seeker.setEmail("seeker@example.com");
        when(userRepo.findById("seeker-1")).thenReturn(Optional.of(seeker));

        ProactiveMatchingService service =
                new ProactiveMatchingService(
                        savedRepo,
                        listingRepo,
                        notifRepo,
                        prefRepo,
                        userRepo,
                        emailService,
                        "http://localhost:3000");

        int first = service.matchSavedSearchesForListing("list-1");
        int second = service.matchSavedSearchesForListing("list-1");

        assertThat(first).isEqualTo(1);
        assertThat(second).isEqualTo(0);
        assertThat(notifByDedupe).hasSize(1);
        verify(emailService, times(1)).sendAlertEmail(any(), any(), any());
    }

    @Test
    void matchesCustomKeywordsInTitleDescriptionAndRegionalAttributes() {
        ProactiveMatchingService service =
                new ProactiveMatchingService(
                        mock(SavedSearchRepository.class),
                        mock(ListingRepository.class),
                        mock(NotificationRepository.class),
                        mock(NotificationPreferenceRepository.class),
                        mock(UserRepository.class),
                        mock(EmailService.class),
                        "http://localhost:3000");

        ListingDocument prestige = new ListingDocument();
        prestige.setId("l-prestige");
        prestige.setStatus(ListingStatus.ACTIVE);
        prestige.setListingType(ListingType.REPLACEMENT);
        prestige.setTitle("Male Flatmate Replacement in Prestige High Fields");
        prestige.setDescription("Preoccupied 3.5 BHK with attached bath and gym");
        prestige.setCurrency("INR");
        prestige.setRentMinor(2166600L);
        prestige.setLocationSnapshot(
                new LocationSnapshot("IN", "Telangana", "Hyderabad", "Financial District", "500032", null));
        prestige.setRegionalAttributes(Map.of("bhk", "3.5BHK", "tenantPreference", "MALE"));

        SearchFilter alertWithKeywords =
                new SearchFilter(
                        "Prestige High Fields male",
                        "IN",
                        "Hyderabad",
                        List.of("Financial District"),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        List.of(ListingType.REPLACEMENT),
                        null,
                        "INR",
                        null,
                        2500000L,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        SearchSort.NEWEST);

        assertThat(service.matchesFilter(prestige, alertWithKeywords)).isTrue();

        ListingDocument otherSociety = new ListingDocument();
        otherSociety.setId("l-other");
        otherSociety.setStatus(ListingStatus.ACTIVE);
        otherSociety.setListingType(ListingType.REPLACEMENT);
        otherSociety.setTitle("Female Replacement in My Home Avatar");
        otherSociety.setDescription("Preoccupied 3 BHK");
        otherSociety.setCurrency("INR");
        otherSociety.setRentMinor(2000000L);
        otherSociety.setLocationSnapshot(
                new LocationSnapshot("IN", "Telangana", "Hyderabad", "Financial District", "500032", null));

        assertThat(service.matchesFilter(otherSociety, alertWithKeywords)).isFalse();
    }
}
