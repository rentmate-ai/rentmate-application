package com.rentmate.favorite;

import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.favorite.FavoriteAndSavedSearchDtos.CreateSavedSearchRequest;
import com.rentmate.favorite.FavoriteAndSavedSearchDtos.SavedSearchDto;
import com.rentmate.favorite.FavoriteAndSavedSearchDtos.UpdateSavedSearchRequest;
import com.rentmate.search.SearchDtos.SearchResultsDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/saved-searches")
public class SavedSearchController {

    private final SavedSearchService savedSearchService;

    public SavedSearchController(SavedSearchService savedSearchService) {
        this.savedSearchService = savedSearchService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SavedSearchDto> create(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody CreateSavedSearchRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                savedSearchService.create(principal.userId(), req), requestId(request));
    }

    @GetMapping
    public ApiResponse<List<SavedSearchDto>> list(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        return ApiResponse.ok(savedSearchService.list(principal.userId()), requestId(request));
    }

    @PatchMapping("/{id}")
    public ApiResponse<SavedSearchDto> update(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String id,
            @Valid @RequestBody UpdateSavedSearchRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                savedSearchService.update(principal.userId(), id, req), requestId(request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String id) {
        savedSearchService.delete(principal.userId(), id);
    }

    @PostMapping("/{id}/test")
    public ApiResponse<SearchResultsDto> previewMatches(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String id,
            @RequestParam(defaultValue = "20") int limit,
            HttpServletRequest request) {
        return ApiResponse.ok(
                savedSearchService.previewMatches(principal.userId(), id, limit), requestId(request));
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
