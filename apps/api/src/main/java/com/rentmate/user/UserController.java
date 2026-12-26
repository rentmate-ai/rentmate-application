package com.rentmate.user;

import com.rentmate.auth.AuthDtos.ActionAckResponse;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.user.UserDtos.UpdatePreferencesRequest;
import com.rentmate.user.UserDtos.UpdateProfileRequest;
import com.rentmate.user.UserDtos.UserPreferencesDto;
import com.rentmate.user.UserDtos.UserProfileDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public ApiResponse<UserProfileDto> me(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        return ApiResponse.ok(userService.getProfile(principal.userId()), requestId(request));
    }

    @PatchMapping
    public ApiResponse<UserProfileDto> updateProfile(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody UpdateProfileRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                userService.updateProfile(principal.userId(), req), requestId(request));
    }

    @GetMapping("/preferences")
    public ApiResponse<UserPreferencesDto> preferences(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        return ApiResponse.ok(userService.getPreferences(principal.userId()), requestId(request));
    }

    @PutMapping("/preferences")
    public ApiResponse<UserPreferencesDto> replacePreferences(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody UpdatePreferencesRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                userService.replacePreferences(principal.userId(), req), requestId(request));
    }

    @GetMapping("/export")
    public ApiResponse<java.util.Map<String, Object>> exportData(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        return ApiResponse.ok(userService.exportUserData(principal.userId()), requestId(request));
    }

    @DeleteMapping
    public ApiResponse<ActionAckResponse> deleteAccount(
            @AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest request) {
        userService.deleteAccount(principal.userId());
        return ApiResponse.ok(new ActionAckResponse("Account deleted."), requestId(request));
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
