package com.spottrack.platform.maintenance.domain.model.valueobjects;

public record SparePartId(String uuid) {
    public SparePartId {
        if (uuid == null || uuid.isBlank()) {
            throw new IllegalArgumentException("sparePartId must not be null or blank");
        }
    }
}
