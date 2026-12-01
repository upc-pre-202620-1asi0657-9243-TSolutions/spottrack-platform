package com.spottrack.platform.maintenance.domain.model.valueobjects;

/** What came out of asking for the restock alert of a spare part. Only CREATED marks the part as alerted. */
public enum LowStockAlertOutcome {
    CREATED,
    NOT_PENDING,
    MUTED_BY_ADMIN,
    NO_ADMIN
}
