package com.spottrack.platform.maintenance.domain.model.valueobjects;

/** Where the peak hours of a decision came from. */
public enum DemandSource {
    /** The branch's own usage history of the last weeks. */
    HISTORY,
    /** The configured fixed ranges, used when the history is too thin to say anything. */
    FALLBACK
}
