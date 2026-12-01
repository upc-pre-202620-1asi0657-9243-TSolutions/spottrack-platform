package com.spottrack.platform.maintenance.domain.model.valueobjects;

import java.time.DayOfWeek;

/** Occupancy (0-100) of one weekday/hour slot of the opening hours. */
public record SlotOccupancy(DayOfWeek day, int hour, double occupancyRate) {
}
