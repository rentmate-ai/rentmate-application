package com.rentmate.inquiry;

import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.inquiry.InquiryService.ChatThreadView;
import com.rentmate.inquiry.InquiryService.InquiryHistoryView;
import com.rentmate.inquiry.InquiryService.InquiryResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class InquiryController {

    public record CreateInquiryRequest(@NotBlank @Size(min = 3, max = 1500) String message) {}

    public record SendChatMessageRequest(
            @NotBlank @Size(min = 1, max = 2000) String message, String seekerUserId) {}

    private final InquiryService inquiryService;

    public InquiryController(InquiryService inquiryService) {
        this.inquiryService = inquiryService;
    }

    @PostMapping("/listings/{listingId}/inquiries")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<InquiryResponse> createInquiry(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody CreateInquiryRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                inquiryService.createInquiry(listingId, principal, req.message()),
                requestId(request));
    }

    @GetMapping("/users/me/inquiries")
    public ApiResponse<InquiryHistoryView> myInquiries(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        return ApiResponse.ok(
                inquiryService.getUserInquiries(principal.userId()), requestId(request));
    }

    @GetMapping("/listings/{listingId}/chat")
    public ApiResponse<ChatThreadView> getListingChat(
            @PathVariable String listingId,
            @RequestParam(required = false) String seekerUserId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            HttpServletRequest request) {
        return ApiResponse.ok(
                inquiryService.getListingChat(listingId, principal, seekerUserId),
                requestId(request));
    }

    @PostMapping("/listings/{listingId}/chat")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ChatThreadView> sendListingChat(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody SendChatMessageRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                inquiryService.sendListingChatMessage(
                        listingId, principal, req.message(), req.seekerUserId()),
                requestId(request));
    }

    @GetMapping("/users/me/chats")
    public ApiResponse<List<ChatThreadView>> myChats(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        return ApiResponse.ok(inquiryService.listMyChats(principal.userId()), requestId(request));
    }

    @GetMapping("/users/me/chats/unread-count")
    public ApiResponse<java.util.Map<String, Long>> unreadChatsCount(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        return ApiResponse.ok(
                java.util.Map.of("unreadCount", inquiryService.countUnreadChats(principal.userId())),
                requestId(request));
    }

    @GetMapping("/users/me/blocked-users")
    public ApiResponse<List<BlockedUserDocument>> blockedUsers(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        return ApiResponse.ok(
                inquiryService.listBlockedUsers(principal.userId()), requestId(request));
    }

    @PostMapping("/users/me/blocked-users/{targetUserId}")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<BlockedUserDocument> blockUser(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String targetUserId,
            HttpServletRequest request) {
        return ApiResponse.ok(
                inquiryService.blockUser(principal.userId(), targetUserId), requestId(request));
    }

    @DeleteMapping("/users/me/blocked-users/{targetUserId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unblockUser(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String targetUserId) {
        inquiryService.unblockUser(principal.userId(), targetUserId);
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
