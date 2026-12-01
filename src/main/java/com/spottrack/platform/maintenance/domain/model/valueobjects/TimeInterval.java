package com.spottrack.platform.maintenance.domain.model.valueobjects;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

/** A half-open interval [start, end) on the gym's wall clock. */
public record TimeInterval(LocalDateTime start, LocalDateTime end) {

    public TimeInterval {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
    }

    public boolean overlaps(TimeInterval other) {
        return start.isBefore(other.end) && other.start.isBefore(end);
    }

    public Duration duration() {
        return Duration.between(start, end);
    }
}
