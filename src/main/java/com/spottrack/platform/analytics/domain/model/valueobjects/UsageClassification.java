package com.spottrack.platform.analytics.domain.model.valueobjects;

/** How busy a machine was compared with the configured low-demand and saturated utilization rates. */
public enum UsageClassification {
    UNDERUSED,
    BALANCED,
    SATURATED;

    /** Below {@code underusedRate} is UNDERUSED, at or above {@code saturatedRate} is SATURATED. */
    public static UsageClassification of(double utilizationRate, double underusedRate, double saturatedRate) {
        if (utilizationRate < underusedRate) return UNDERUSED;
        if (utilizationRate >= saturatedRate) return SATURATED;
        return BALANCED;
    }
}
