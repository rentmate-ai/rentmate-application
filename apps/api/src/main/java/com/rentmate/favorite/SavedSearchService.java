package com.rentmate.favorite;

import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.common.exception.ResourceNotFoundException;
import com.rentmate.favorite.FavoriteAndSavedSearchDtos.CreateSavedSearchRequest;
import com.rentmate.favorite.FavoriteAndSavedSearchDtos.SavedSearchDto;
import com.rentmate.favorite.FavoriteAndSavedSearchDtos.UpdateSavedSearchRequest;
import com.rentmate.search.SearchDtos.SearchFilter;
import com.rentmate.search.SearchDtos.SearchResultsDto;
import com.rentmate.search.SearchService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class SavedSearchService {

    private final SavedSearchRepository repository;
    private final SearchService searchService;

    public SavedSearchService(SavedSearchRepository repository, SearchService searchService) {
        this.repository = repository;
        this.searchService = searchService;
    }

    public SavedSearchDto create(String userId, CreateSavedSearchRequest req) {
        SearchFilter validated = searchService.normalizeAndValidate(req.filters());
        Instant now = Instant.now();
        SavedSearchDocument doc = new SavedSearchDocument();
        doc.setId(UUID.randomUUID().toString());
        doc.setUserId(userId);
        doc.setName(req.name().trim());
        doc.setCustomPrompt(trimToNull(req.customPrompt()));
        doc.setFilters(validated);
        doc.setNotificationEnabled(req.notificationEnabled());
        doc.setCreatedAt(now);
        doc.setUpdatedAt(now);
        repository.save(doc);
        return toDto(doc);
    }

    public List<SavedSearchDto> list(String userId) {
        return repository.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .map(this::toDto)
                .toList();
    }

    public SavedSearchDto update(String userId, String id, UpdateSavedSearchRequest req) {
        SavedSearchDocument doc = loadOwned(userId, id);
        if (req.name() != null && !req.name().isBlank()) {
            doc.setName(req.name().trim());
        }
        if (req.customPrompt() != null) {
            doc.setCustomPrompt(trimToNull(req.customPrompt()));
        }
        if (req.filters() != null) {
            doc.setFilters(searchService.normalizeAndValidate(req.filters()));
        }
        if (req.notificationEnabled() != null) {
            doc.setNotificationEnabled(req.notificationEnabled());
        }
        doc.setUpdatedAt(Instant.now());
        repository.save(doc);
        return toDto(doc);
    }

    public void delete(String userId, String id) {
        SavedSearchDocument doc = loadOwned(userId, id);
        repository.delete(doc);
    }

    public SearchResultsDto previewMatches(String userId, String id, int limit) {
        SavedSearchDocument doc = loadOwned(userId, id);
        return searchService.searchListings(doc.getFilters(), null, limit).results();
    }

    private SavedSearchDocument loadOwned(String userId, String id) {
        SavedSearchDocument doc =
                repository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Saved search not found."));
        if (!userId.equals(doc.getUserId())) {
            throw new ForbiddenException("You do not own this saved search.");
        }
        return doc;
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private SavedSearchDto toDto(SavedSearchDocument doc) {
        return new SavedSearchDto(
                doc.getId(),
                doc.getName(),
                doc.getCustomPrompt(),
                doc.getFilters(),
                doc.isNotificationEnabled(),
                doc.getLastMatchedAt(),
                doc.getCreatedAt(),
                doc.getUpdatedAt());
    }
}
