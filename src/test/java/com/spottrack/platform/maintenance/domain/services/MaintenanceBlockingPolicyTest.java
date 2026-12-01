package com.spottrack.platform.maintenance.domain.services;

import com.spottrack.platform.maintenance.domain.model.valueobjects.DemandProfile;
import com.spottrack.platform.maintenance.domain.model.valueobjects.DemandSource;
import com.spottrack.platform.maintenance.domain.model.valueobjects.HourRange;
import com.spottrack.platform.maintenance.domain.model.valueobjects.PeakHours;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SlotOccupancy;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TimeInterval;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaintenanceBlockingPolicyTest {

    // 2026-12-07 is a Monday.
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 7, 5, 0);

    private final MaintenanceBlockingPolicy policy = new MaintenanceBlockingPolicy(new MaintenanceBlockingPolicy.Settings(
            20, 30, List.of(new HourRange(6, 9), new HourRange(18, 21)), 3, 7, 30));

    private static TimeInterval at(int day, int hour, int minute, int endHour, int endMinute) {
        return new TimeInterval(LocalDateTime.of(2026, 12, day, hour, minute), LocalDateTime.of(2026, 12, day, endHour, endMinute));
    }

    private static PeakHours onlyPeakAt(DayOfWeek day, int... hours) {
        var slots = new ArrayList<SlotOccupancy>();
        for (var d : DayOfWeek.values()) {
            for (var hour = 6; hour < 22; hour++) {
                final var h = hour;
                var peak = d == day && java.util.Arrays.stream(hours).anyMatch(x -> x == h);
                slots.add(new SlotOccupancy(d, h, peak ? 50 : 0));
            }
        }
        return PeakHours.fromHistory(slots, 100);
    }

    @Test
    void historyDecidesWhenThereAreEnoughSessions() {
        var slots = List.of(new SlotOccupancy(DayOfWeek.MONDAY, 18, 9), new SlotOccupancy(DayOfWeek.MONDAY, 10, 1),
                new SlotOccupancy(DayOfWeek.MONDAY, 11, 1), new SlotOccupancy(DayOfWeek.MONDAY, 12, 1),
                new SlotOccupancy(DayOfWeek.MONDAY, 13, 1));

        var peak = policy.peakHoursOf(new DemandProfile(slots, 30, 6, 22));

        assertEquals(DemandSource.HISTORY, peak.source());
        assertTrue(peak.isPeak(DayOfWeek.MONDAY, 18));
        assertFalse(peak.isPeak(DayOfWeek.MONDAY, 10));
    }

    @Test
    void theFallbackRangesApplyBelowTheSessionThreshold() {
        var slots = List.of(new SlotOccupancy(DayOfWeek.MONDAY, 12, 9));

        var peak = policy.peakHoursOf(new DemandProfile(slots, 29, 6, 22));

        assertEquals(DemandSource.FALLBACK, peak.source());
        assertTrue(peak.isPeak(DayOfWeek.MONDAY, 7));
        assertFalse(peak.isPeak(DayOfWeek.MONDAY, 12));
    }

    @Test
    void anIntervalTouchingAPeakHourOnlyBecauseItOverlapsIsPeak() {
        var peak = PeakHours.fromFallback(List.of(new HourRange(18, 21)), 6, 22);

        assertEquals(List.of(new PeakHours.Slot(DayOfWeek.MONDAY, 18)),
                policy.peakSlotsTouched(at(7, 17, 30, 18, 30), peak));
        assertTrue(policy.peakSlotsTouched(at(7, 16, 0, 18, 0), peak).isEmpty());
    }

    @Test
    void peakSlotsTouchedAreChronologicalAndWithoutDuplicates() {
        var peak = PeakHours.fromFallback(List.of(new HourRange(18, 21)), 6, 22);

        assertEquals(
                List.of(new PeakHours.Slot(DayOfWeek.MONDAY, 18), new PeakHours.Slot(DayOfWeek.MONDAY, 19)),
                policy.peakSlotsTouched(at(7, 18, 10, 19, 50), peak));
    }

    @Test
    void openingHoursAreInclusiveAtBothEnds() {
        assertTrue(policy.withinOpeningHours(at(7, 6, 0, 22, 0), 6, 22));
        assertFalse(policy.withinOpeningHours(at(7, 5, 59, 7, 0), 6, 22));
        assertFalse(policy.withinOpeningHours(at(7, 21, 0, 22, 1), 6, 22));
    }

    @Test
    void aGymOpenUntilMidnightAcceptsAnEndAtMidnight() {
        var untilMidnight = new TimeInterval(LocalDateTime.of(2026, 12, 7, 22, 0), LocalDateTime.of(2026, 12, 8, 0, 0));
        var pastMidnight = new TimeInterval(LocalDateTime.of(2026, 12, 7, 23, 0), LocalDateTime.of(2026, 12, 8, 0, 30));

        assertTrue(policy.withinOpeningHours(untilMidnight, 6, 24));
        assertFalse(policy.withinOpeningHours(pastMidnight, 6, 24));
    }

    @Test
    void anIntervalSpanningTwoDaysIsNeverWithinOpeningHours() {
        var overnight = new TimeInterval(LocalDateTime.of(2026, 12, 7, 21, 0), LocalDateTime.of(2026, 12, 8, 7, 0));

        assertFalse(policy.withinOpeningHours(overnight, 6, 22));
    }

    @Test
    void alternativesStayOnTheRequestedDayFirstAndAreChronological() {
        var peak = PeakHours.fromFallback(List.of(new HourRange(6, 9), new HourRange(18, 21)), 6, 22);

        var found = policy.alternatives(at(7, 18, 0, 19, 0), peak, 6, 22, NOW, i -> true);

        assertIterableEquals(List.of(at(7, 9, 0, 10, 0), at(7, 9, 30, 10, 30), at(7, 10, 0, 11, 0)), found);
    }

    @Test
    void whenTheDayRunsOutItContinuesTheFollowingDays() {
        // Only 21:00-22:00 is free on Monday (everything else peak); Tuesday is open all day outside the fallback.
        var peak = onlyPeakAt(DayOfWeek.MONDAY, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20);

        var found = policy.alternatives(at(7, 18, 0, 19, 0), peak, 6, 22, NOW, i -> true);

        assertEquals(at(7, 21, 0, 22, 0), found.get(0));
        assertEquals(LocalDateTime.of(2026, 12, 8, 6, 0), found.get(1).start());
        assertEquals(LocalDateTime.of(2026, 12, 8, 6, 30), found.get(2).start());
        assertEquals(3, found.size());
    }

    @Test
    void alternativesKeepTheRequestedDuration() {
        var peak = PeakHours.fromFallback(List.of(new HourRange(18, 21)), 6, 22);

        var found = policy.alternatives(at(7, 18, 0, 19, 30), peak, 6, 22, NOW, i -> true);

        found.forEach(i -> assertEquals(90, i.duration().toMinutes()));
    }

    @Test
    void alternativesNeverStartInThePastNorTouchPeak() {
        var peak = PeakHours.fromFallback(List.of(new HourRange(18, 21)), 6, 22);
        var now = LocalDateTime.of(2026, 12, 7, 12, 15);

        var found = policy.alternatives(at(7, 18, 0, 19, 0), peak, 6, 22, now, i -> true);

        assertEquals(LocalDateTime.of(2026, 12, 7, 12, 30), found.get(0).start());
        found.forEach(i -> assertTrue(policy.peakSlotsTouched(i, peak).isEmpty()));
        found.forEach(i -> assertFalse(i.start().isBefore(now)));
    }

    @Test
    void alternativesSkipWhatTheCallerSaysIsTaken() {
        var peak = PeakHours.fromFallback(List.of(new HourRange(18, 21)), 6, 22);
        var taken = at(7, 6, 0, 11, 0);

        var found = policy.alternatives(at(7, 18, 0, 19, 0), peak, 6, 22, NOW, i -> !i.overlaps(taken));

        assertEquals(LocalDateTime.of(2026, 12, 7, 11, 0), found.get(0).start());
    }

    @Test
    void thereAreNoAlternativesWhenEverySlotInTheWindowIsPeak() {
        var slots = new ArrayList<SlotOccupancy>();
        for (var d : DayOfWeek.values()) {
            for (var h = 6; h < 22; h++) slots.add(new SlotOccupancy(d, h, 5));
        }

        var found = policy.alternatives(at(7, 18, 0, 19, 0), PeakHours.fromHistory(slots, 20), 6, 22, NOW, i -> true);

        assertTrue(found.isEmpty());
    }

    @Test
    void anIntervalLongerThanTheOpeningDayHasNoAlternatives() {
        var peak = PeakHours.fromFallback(List.of(), 6, 22);

        var tooLong = new TimeInterval(LocalDateTime.of(2026, 12, 7, 6, 0), LocalDateTime.of(2026, 12, 7, 23, 0));

        assertTrue(policy.alternatives(tooLong, peak, 6, 22, NOW, i -> true).isEmpty());
    }

    @Test
    void settingsRejectAStepThatDoesNotDivideAnHour() {
        assertThrows(IllegalArgumentException.class,
                () -> new MaintenanceBlockingPolicy.Settings(20, 30, List.of(), 3, 7, 25));
        assertThrows(IllegalArgumentException.class,
                () -> new MaintenanceBlockingPolicy.Settings(20, 30, List.of(), -1, 7, 30));
    }
}
