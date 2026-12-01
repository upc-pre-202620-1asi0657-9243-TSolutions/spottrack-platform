package com.spottrack.platform.maintenance.domain.model.valueobjects;

public record MaintenanceBlockId(String uuid) {
    public MaintenanceBlockId {
        if (uuid == null || uuid.isBlank()) {
            throw new IllegalArgumentException("blockId must not be null or blank");
        }
    }
}
