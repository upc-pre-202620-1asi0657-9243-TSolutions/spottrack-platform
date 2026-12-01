package com.spottrack.platform.maintenance.domain.model.valueobjects;

import java.util.List;

/**
 * What the policy needs to know about a branch's demand: the occupancy of every weekday/hour slot
 * (only slots that had capacity elapsed in the period), how many sessions back it, and the opening hours.
 */
public record DemandProfile(List<SlotOccupancy> slots, int sessionCount, int openingHour, int closingHour) {

    public DemandProfile {
        slots = List.copyOf(slots);
    }
}
