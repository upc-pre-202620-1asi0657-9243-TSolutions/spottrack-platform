package com.spottrack.platform.analytics.interfaces.rest;

import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.time.GymClock;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Inclusive date window shared by every analytics endpoint. Missing bounds default to the last 7 days ending today
 * on the gym's clock (not the JVM's), so "today" is the same day the gym is living.
 */
record AnalyticsDateWindow(LocalDate start, LocalDate end) {

    static final int MAX_RANGE_DAYS = 366;
    static final int DEFAULT_DAYS = 7;

    static AnalyticsDateWindow of(LocalDate from, LocalDate to, GymClock gymClock) {
        var end = to != null ? to : gymClock.todayInGym();
        var start = from != null ? from : end.minusDays(DEFAULT_DAYS - 1);
        return new AnalyticsDateWindow(start, end);
    }

    boolean isValid() {
        return !end.isBefore(start) && ChronoUnit.DAYS.between(start, end) < MAX_RANGE_DAYS;
    }

    static ApplicationError invalidRange() {
        return ApplicationError.validationError(
                "dateRange", "from must be on or before to, spanning at most " + MAX_RANGE_DAYS + " days");
    }
}
