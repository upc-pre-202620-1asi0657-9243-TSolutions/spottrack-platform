package com.spottrack.platform.maintenance.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "422 body when the requested block touches the branch's peak hours, with up to three valley "
        + "intervals of the same length to choose from.")
public record PeakHoursBlockedResource(
        @Schema(example = "MAINTENANCE_BLOCK_PEAK_HOURS") String code,
        @Schema(description = "Human-readable explanation") String message,
        @Schema(description = "Warning to show to the administrator") String warning,
        @Schema(description = "Where the peak hours come from: HISTORY (branch demand of the last weeks) or FALLBACK "
                + "(fixed ranges, used when the branch has too few sessions)", example = "HISTORY") String demandSource,
        @Schema(description = "Time zone of every date-time in this body", example = "America/Lima") String timeZone,
        @Schema(description = "The peak slots the requested interval touches") List<PeakSlot> peakSlots,
        @Schema(description = "Up to three alternative intervals, chronological") List<Alternative> alternatives
) {
    public record PeakSlot(@Schema(example = "MONDAY") String dayOfWeek, @Schema(example = "18") int hour) {}

    public record Alternative(@Schema(example = "2026-12-08T09:00:00") LocalDateTime start,
                              @Schema(example = "2026-12-08T10:00:00") LocalDateTime end) {}
}
