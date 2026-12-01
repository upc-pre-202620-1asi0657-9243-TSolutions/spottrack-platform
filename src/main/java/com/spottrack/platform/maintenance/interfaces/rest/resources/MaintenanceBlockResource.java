package com.spottrack.platform.maintenance.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "A preventive maintenance block. Start and end are the gym's wall clock in the given time zone.")
public record MaintenanceBlockResource(
        @Schema(description = "Block identifier (UUID)") String blockId,
        @Schema(description = "Equipment identifier (UUID)") String equipmentId,
        @Schema(description = "Start, gym wall clock", example = "2026-12-08T10:00:00") LocalDateTime start,
        @Schema(description = "End, gym wall clock", example = "2026-12-08T11:00:00") LocalDateTime end,
        @Schema(description = "Time zone of start and end", example = "America/Lima") String timeZone,
        @Schema(description = "Free-text reason, may be null") String reason,
        @Schema(description = "SCHEDULED, ACTIVE, COMPLETED, CANCELLED or EXPIRED", example = "SCHEDULED") String status,
        @Schema(description = "True while the block is the one that left the equipment in MAINTENANCE") boolean causedUnavailability
) {}
