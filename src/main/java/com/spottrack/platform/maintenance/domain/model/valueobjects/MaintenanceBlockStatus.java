package com.spottrack.platform.maintenance.domain.model.valueobjects;

public enum MaintenanceBlockStatus {
    SCHEDULED,
    ACTIVE,
    COMPLETED,
    CANCELLED,
    EXPIRED;

    public boolean isOpen() {
        return this == SCHEDULED || this == ACTIVE;
    }
}
