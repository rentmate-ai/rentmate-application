package com.rentmate.recommendation;

import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.listing.ListingEnums.FurnishingStatus;
import com.rentmate.listing.ListingEnums.OccupancyType;
import com.rentmate.recommendation.ReplacementMatchingService.ReplacementMatchDto;
import com.rentmate.recommendation.ReplacementMatchingService.ReplacementMatchRequest;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/matches")
public class ReplacementMatchingController {

    private final ReplacementMatchingService replacementMatchingService;

    public ReplacementMatchingController(ReplacementMatchingService replacementMatchingService) {
        this.replacementMatchingService = replacementMatchingService;
    }

    @GetMapping("/replacements")
    public ApiResponse<List<ReplacementMatchDto>> matchReplacements(
            @RequestParam(defaultValue = "IN") String country,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String locality,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) Long maxRentMinor,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate moveInDate,
            @RequestParam(required = false) OccupancyType occupancyType,
            @RequestParam(required = false) FurnishingStatus furnishing,
            @RequestParam(required = false) List<String> amenities,
            @RequestParam(required = false) String petPolicy,
            @RequestParam(defaultValue = "20") int limit,
            HttpServletRequest request) {
        ReplacementMatchRequest req =
                new ReplacementMatchRequest(
                        country,
                        city,
                        locality,
                        currency,
                        maxRentMinor,
                        moveInDate,
                        occupancyType,
                        furnishing,
                        amenities,
                        petPolicy);
        return ApiResponse.ok(
                replacementMatchingService.findMatches(req, limit), requestId(request));
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
