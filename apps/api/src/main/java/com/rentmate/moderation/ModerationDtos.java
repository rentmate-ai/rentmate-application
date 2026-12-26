package com.rentmate.moderation;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class ModerationDtos {

    private ModerationDtos() {}

    public record CreateReportRequest(
            String listingId,
            String reportedUserId,
            @NotNull ReportReason reason,
            @Size(max = 2000) String description) {}

    public record ReportDto(
            String id,
            String reporterUserId,
            String listingId,
            String reportedUserId,
            ReportReason reason,
            String description,
            ReportStatus status,
            String resolutionNote,
            String resolvedBy,
            Instant createdAt,
            Instant resolvedAt) {}

    public record ModerationDecisionRequest(@Size(max = 1000) String reason) {}

    public record ResolveReportRequest(
            @NotNull ReportStatus status, @Size(max = 1000) String resolutionNote) {}
}
