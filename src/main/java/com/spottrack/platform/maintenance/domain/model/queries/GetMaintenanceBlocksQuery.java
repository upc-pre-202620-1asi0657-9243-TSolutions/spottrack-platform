package com.spottrack.platform.maintenance.domain.model.queries;

import java.time.LocalDate;

/** Blocks of one equipment overlapping the gym days from..to (both inclusive); either bound may be null. */
public record GetMaintenanceBlocksQuery(String equipmentId, LocalDate from, LocalDate to) {
    public GetMaintenanceBlocksQuery {
        if (equipmentId == null || equipmentId.isBlank()) {
            throw new IllegalArgumentException("equipmentId is required");
        }
        if (from != null && to != null && to.isBefore(from)) {
            throw new IllegalArgumentException("from must be on or before to");
        }
    }
}
