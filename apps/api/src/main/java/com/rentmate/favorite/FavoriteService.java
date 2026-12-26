package com.rentmate.favorite;

import com.rentmate.favorite.FavoriteAndSavedSearchDtos.FavoriteItemDto;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingRepository;
import com.rentmate.listing.ListingService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class FavoriteService {

    private final FavoriteRepository favoriteRepository;
    private final ListingRepository listingRepository;
    private final ListingService listingService;

    public FavoriteService(
            FavoriteRepository favoriteRepository,
            ListingRepository listingRepository,
            ListingService listingService) {
        this.favoriteRepository = favoriteRepository;
        this.listingRepository = listingRepository;
        this.listingService = listingService;
    }

    public FavoriteItemDto addFavorite(String userId, String listingId) {
        ListingDocument listing = listingService.loadNonDeletedListing(listingId);
        FavoriteDocument fav =
                favoriteRepository
                        .findByUserIdAndListingId(userId, listingId)
                        .orElseGet(
                                () ->
                                        favoriteRepository.save(
                                                new FavoriteDocument(
                                                        UUID.randomUUID().toString(),
                                                        userId,
                                                        listingId,
                                                        Instant.now())));
        return toFavoriteItem(fav, listing);
    }

    public void removeFavorite(String userId, String listingId) {
        favoriteRepository.deleteByUserIdAndListingId(userId, listingId);
    }

    public List<FavoriteItemDto> listFavorites(String userId) {
        List<FavoriteDocument> favs = favoriteRepository.findByUserIdOrderByCreatedAtDesc(userId);
        if (favs.isEmpty()) {
            return List.of();
        }
        List<String> listingIds = favs.stream().map(FavoriteDocument::listingId).toList();
        Map<String, ListingDocument> byId =
                listingRepository.findAllById(listingIds).stream()
                        .collect(Collectors.toMap(ListingDocument::getId, Function.identity()));

        return favs.stream().map(f -> toFavoriteItem(f, byId.get(f.listingId()))).toList();
    }

    private FavoriteItemDto toFavoriteItem(FavoriteDocument fav, ListingDocument listing) {
        boolean available =
                listing != null
                        && listing.getDeletedAt() == null
                        && listing.getStatus() == ListingStatus.ACTIVE;
        return new FavoriteItemDto(
                fav.id(),
                fav.listingId(),
                available,
                fav.createdAt(),
                listing != null ? listingService.toSummaryDto(listing) : null);
    }
}
