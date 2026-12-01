package com.spottrack.platform.maintenance.domain.model.commands;

import java.time.LocalDateTime;

/** Start and end are the gym's wall clock. */
public record ScheduleMaintenanceBlock(String equipmentId, Long adminUserId, LocalDateTime start, LocalDateTime end,
                                       String reason) {
}
