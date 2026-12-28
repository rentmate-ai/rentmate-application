package com.rentmate.notification;

import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.common.exception.ResourceNotFoundException;
import com.rentmate.inquiry.ListingChatMessageDocument;
import com.rentmate.inquiry.ListingChatMessageRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class NotificationController {

    public record UpdateNotificationPrefsRequest(
            boolean inAppEnabled, boolean emailEnabled, boolean smsEnabled) {}

    public record LiveNotificationsResponse(
            long unreadNotifications,
            long unreadChats,
            List<NotificationDocument> recentUnread) {}

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private UserPresenceService userPresenceService;
    private ListingChatMessageRepository chatMessageRepository;

    @Autowired(required = false)
    public void setUserPresenceService(UserPresenceService userPresenceService) {
        this.userPresenceService = userPresenceService;
    }

    @Autowired(required = false)
    public void setChatMessageRepository(ListingChatMessageRepository chatMessageRepository) {
        this.chatMessageRepository = chatMessageRepository;
    }

    public NotificationController(
            NotificationRepository notificationRepository,
            NotificationPreferenceRepository preferenceRepository) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
    }

    @GetMapping("/notifications")
    public ApiResponse<List<NotificationDocument>> list(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        if (userPresenceService != null) {
            userPresenceService.markActive(principal.userId());
        }
        return ApiResponse.ok(
                notificationRepository.findTop50ByUserIdOrderByCreatedAtDesc(principal.userId()),
                requestId(request));
    }

    @GetMapping("/notifications/live")
    public ApiResponse<LiveNotificationsResponse> live(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        if (userPresenceService != null) {
            userPresenceService.markActive(principal.userId());
        }
        List<NotificationDocument> top =
                notificationRepository.findTop50ByUserIdOrderByCreatedAtDesc(principal.userId());
        List<NotificationDocument> unread =
                top.stream().filter(n -> "UNREAD".equalsIgnoreCase(n.getStatus())).toList();

        long unreadChats = 0L;
        if (chatMessageRepository != null) {
            unreadChats =
                    chatMessageRepository
                            .findByOwnerUserIdOrSeekerUserIdOrderByCreatedAtDesc(
                                    principal.userId(), principal.userId())
                            .stream()
                            .filter(
                                    (ListingChatMessageDocument m) ->
                                            !m.isReadByRecipient()
                                                    && !principal.userId().equals(m.getSenderUserId()))
                            .count();
        }

        return ApiResponse.ok(
                new LiveNotificationsResponse(
                        unread.size(),
                        unreadChats,
                        unread.stream().limit(10).toList()),
                requestId(request));
    }

    @PatchMapping("/notifications/{id}/read")
    public ApiResponse<NotificationDocument> markRead(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable String id,
            HttpServletRequest request) {
        NotificationDocument notif =
                notificationRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Notification not found."));
        if (!principal.userId().equals(notif.getUserId())) {
            throw new ForbiddenException("Cannot access another user's notification.");
        }
        notif.setStatus("READ");
        notif.setReadAt(Instant.now());
        notificationRepository.save(notif);
        return ApiResponse.ok(notif, requestId(request));
    }

    @GetMapping("/notification-preferences")
    public ApiResponse<NotificationPreferenceDocument> getPreferences(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        NotificationPreferenceDocument prefs =
                preferenceRepository
                        .findById(principal.userId())
                        .orElseGet(
                                () -> {
                                    NotificationPreferenceDocument def =
                                            new NotificationPreferenceDocument();
                                    def.setUserId(principal.userId());
                                    def.setInAppEnabled(true);
                                    def.setEmailEnabled(true);
                                    def.setSmsEnabled(false);
                                    def.setUpdatedAt(Instant.now());
                                    return def;
                                });
        return ApiResponse.ok(prefs, requestId(request));
    }

    @PutMapping("/notification-preferences")
    public ApiResponse<NotificationPreferenceDocument> updatePreferences(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody UpdateNotificationPrefsRequest req,
            HttpServletRequest request) {
        NotificationPreferenceDocument prefs = new NotificationPreferenceDocument();
        prefs.setUserId(principal.userId());
        prefs.setInAppEnabled(req.inAppEnabled());
        prefs.setEmailEnabled(req.emailEnabled());
        // SMS remains disabled until regional provider & consent onboarding is configured.
        prefs.setSmsEnabled(false);
        prefs.setUpdatedAt(Instant.now());
        preferenceRepository.save(prefs);
        return ApiResponse.ok(prefs, requestId(request));
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
