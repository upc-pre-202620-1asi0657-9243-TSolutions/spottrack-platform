package com.spottrack.platform.maintenance.domain.model.valueobjects;

/** Hours of the day from {@code fromHour} (inclusive) to {@code toHour} (exclusive), e.g. 6-9 is 06:00-08:59. */
public record HourRange(int fromHour, int toHour) {

    public HourRange {
        if (fromHour < 0 || toHour > 24 || fromHour >= toHour) {
            throw new IllegalArgumentException("An hour range needs 0 <= from < to <= 24, got " + fromHour + "-" + toHour);
        }
    }

    public boolean contains(int hour) {
        return hour >= fromHour && hour < toHour;
    }
}
