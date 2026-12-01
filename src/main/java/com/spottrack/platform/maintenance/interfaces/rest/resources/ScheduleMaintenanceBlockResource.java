package com.spottrack.platform.maintenance.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "Resource for scheduling a preventive maintenance block. Start and end are the gym's wall clock "
        + "(spottrack.time-zone, America/Lima by default) and must fall on the same day inside the opening hours.")
public record ScheduleMaintenanceBlockResource(
        @Schema(description = "Equipment identifier (UUID)", example = "3a9d6e10-2b4c-4f8e-a1d7-6c5b9e0f1a23")
        String equipmentId,
        @Schema(description = "Start, gym wall clock", example = "2026-12-08T10:00:00")
        LocalDateTime start,
        @Schema(description = "End, gym wall clock", example = "2026-12-08T11:00:00")
        LocalDateTime end,
        @Schema(description = "Optional free-text reason", example = "Lubricación y revisión de cables")
        String reason
) {}
