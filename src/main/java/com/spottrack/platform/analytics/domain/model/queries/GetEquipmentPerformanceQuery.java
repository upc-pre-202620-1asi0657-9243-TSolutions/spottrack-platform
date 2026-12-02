package com.spottrack.platform.analytics.domain.model.queries;

import java.time.LocalDate;

/** Usage, investment and maintenance figures of every machine of a gym over the days from..to (both inclusive). */
public record GetEquipmentPerformanceQuery(String gymId, LocalDate from, LocalDate to) {
    public GetEquipmentPerformanceQuery {
        if (gymId == null || gymId.isBlank()) {
            throw new IllegalArgumentException("gymId is required");
        }
        if (from == null || to == null || to.isBefore(from)) {
            throw new IllegalArgumentException("from must be on or before to");
        }
    }
}
