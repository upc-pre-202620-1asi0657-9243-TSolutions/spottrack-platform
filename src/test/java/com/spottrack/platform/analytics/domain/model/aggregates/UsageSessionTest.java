package com.spottrack.platform.analytics.domain.model.aggregates;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UsageSessionTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 11, 30, 8, 0);

    @Test
    void acceptsASessionOfUpToADay() {
        assertDoesNotThrow(() -> new UsageSession("tracker", "eq-1", START, START.plusHours(24)));
    }

    @Test
    void rejectsASessionLongerThanADay() {
        assertThrows(IllegalArgumentException.class,
                () -> new UsageSession("tracker", "eq-1", START, START.plusHours(24).plusSeconds(1)));
    }

    @Test
    void rejectsASessionThatEndsBeforeItStarts() {
        assertThrows(IllegalArgumentException.class,
                () -> new UsageSession("tracker", "eq-1", START, START.minusMinutes(1)));
    }
}
