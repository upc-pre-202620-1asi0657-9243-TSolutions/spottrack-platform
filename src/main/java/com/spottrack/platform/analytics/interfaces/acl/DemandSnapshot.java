package com.spottrack.platform.analytics.interfaces.acl;

import java.time.DayOfWeek;
import java.util.List;

/**
 * Read-only view of how busy a branch (or a gym) has been, for contexts that schedule work around the demand.
 * Days and hours are the gym's wall clock.
 *
 * @param slots        occupancy of every weekday/opening hour whose capacity elapsed in the period
 * @param sessionCount sessions behind the figures
 * @param openingHour  first open hour of the day
 * @param closingHour  hour at which the gym closes (exclusive)
 */
public record DemandSnapshot(List<Slot> slots, int sessionCount, int openingHour, int closingHour) {

    /** @param occupancyRate 0-100 */
    public record Slot(DayOfWeek day, int hour, double occupancyRate) {
    }

    public DemandSnapshot {
        slots = List.copyOf(slots);
    }
}
