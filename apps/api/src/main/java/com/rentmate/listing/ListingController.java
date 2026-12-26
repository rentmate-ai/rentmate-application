package com.rentmate.listing;

import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.listing.ListingDtos.CompleteImageRequest;
import com.rentmate.listing.ListingDtos.CreateListingRequest;
import com.rentmate.listing.ListingDtos.ListingDetailDto;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.listing.ListingDtos.PresignImageRequest;
import com.rentmate.listing.ListingDtos.PresignImageResponse;
import com.rentmate.listing.ListingDtos.ReorderImagesRequest;
import com.rentmate.listing.ListingDtos.UpdateListingRequest;
import com.rentmate.common.exception.BadRequestException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
public class ListingController {

    private final ListingService listingService;

    public ListingController(ListingService listingService) {
        this.listingService = listingService;
    }

    @PostMapping("/listings")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ListingDetailDto> createDraft(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody CreateListingRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(listingService.createDraft(principal, req), requestId(request));
    }

    @GetMapping("/listings")
    public ApiResponse<List<ListingSummaryDto>> listActive(
            @RequestParam(defaultValue = "20") int limit, HttpServletRequest request) {
        return ApiResponse.ok(listingService.listPublicActive(limit), requestId(request));
    }

    @GetMapping("/users/me/listings")
    public ApiResponse<List<ListingSummaryDto>> myListings(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        return ApiResponse.ok(listingService.listMyListings(principal.userId()), requestId(request));
    }

    @GetMapping("/listings/{listingId}")
    public ApiResponse<ListingDetailDto> detail(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest request) {
        return ApiResponse.ok(
                listingService.getListingDetail(listingId, principal), requestId(request));
    }

    @PatchMapping("/listings/{listingId}")
    public ApiResponse<ListingDetailDto> update(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody UpdateListingRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                listingService.updateListing(listingId, principal, req), requestId(request));
    }

    @DeleteMapping("/listings/{listingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        listingService.softDelete(listingId, principal);
    }

    @PostMapping("/listings/{listingId}/publish")
    public ApiResponse<ListingDetailDto> publish(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest request) {
        return ApiResponse.ok(listingService.publish(listingId, principal), requestId(request));
    }

    @PostMapping("/listings/{listingId}/pause")
    public ApiResponse<ListingDetailDto> pause(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest request) {
        return ApiResponse.ok(listingService.pause(listingId, principal), requestId(request));
    }

    @PostMapping({"/listings/{listingId}/mark-rented", "/listings/{listingId}/mark-occupied"})
    public ApiResponse<ListingDetailDto> markRented(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest request) {
        return ApiResponse.ok(listingService.markRented(listingId, principal), requestId(request));
    }

    @PostMapping("/listings/{listingId}/confirm-availability")
    public ApiResponse<ListingDetailDto> confirmAvailability(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest request) {
        return ApiResponse.ok(
                listingService.confirmAvailability(listingId, principal), requestId(request));
    }

    @PostMapping("/listings/{listingId}/images/presign")
    public ApiResponse<PresignImageResponse> presignImage(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody PresignImageRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                listingService.presignImageUpload(listingId, principal, req), requestId(request));
    }

    @PostMapping("/listings/{listingId}/images/complete")
    public ApiResponse<ListingDetailDto> completeImage(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody CompleteImageRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                listingService.completeImageUpload(listingId, principal, req), requestId(request));
    }

    @PostMapping(
            value = "/listings/{listingId}/images/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ListingDetailDto> uploadImageDirect(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @RequestParam("file") MultipartFile file,
            HttpServletRequest request) {
        try {
            return ApiResponse.ok(
                    listingService.uploadImageDirect(
                            listingId, principal, file.getContentType(), file.getBytes()),
                    requestId(request));
        } catch (IOException ex) {
            throw new BadRequestException("UPLOAD_READ_FAILED", "Could not read uploaded image.");
        }
    }

    @PatchMapping("/listings/{listingId}/images/reorder")
    public ApiResponse<ListingDetailDto> reorderImages(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody ReorderImagesRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                listingService.reorderImages(listingId, principal, req), requestId(request));
    }

    @DeleteMapping("/listings/{listingId}/images/{imageId}")
    public ApiResponse<ListingDetailDto> deleteImage(
            @PathVariable String listingId,
            @PathVariable String imageId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest request) {
        return ApiResponse.ok(
                listingService.deleteImage(listingId, imageId, principal), requestId(request));
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
