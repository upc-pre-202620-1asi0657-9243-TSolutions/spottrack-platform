package com.spottrack.platform.maintenance.domain.model.valueobjects;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeakHoursTest {

    private static List<SlotOccupancy> mondayHours(double... rates) {
        var slots = new ArrayList<SlotOccupancy>();
        for (var i = 0; i < rates.length; i++) {
            slots.add(new SlotOccupancy(DayOfWeek.MONDAY, 6 + i, rates[i]));
        }
        return slots;
    }

    @Test
    void cutsAtTheCeilingOfTwentyPercentOfTheSlots() {
        // 10 slots -> position 2: the two busiest are peak.
        var peak = PeakHours.fromHistory(mondayHours(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), 20);

        assertEquals(2, peak.peakSlotCount());
        assertTrue(peak.isPeak(DayOfWeek.MONDAY, 15));
        assertTrue(peak.isPeak(DayOfWeek.MONDAY, 14));
        assertFalse(peak.isPeak(DayOfWeek.MONDAY, 13));
        assertEquals(9, peak.cutoff());
        assertEquals(DemandSource.HISTORY, peak.source());
    }

    @Test
    void roundsThePositionUp() {
        // 11 slots x 20 % = 2.2 -> position 3.
        var peak = PeakHours.fromHistory(mondayHours(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11), 20);

        assertEquals(3, peak.peakSlotCount());
        assertEquals(9, peak.cutoff());
    }

    @Test
    void anExactMultipleDoesNotRoundUpAnExtraSlot() {
        // 15 slots x 20 % = 3 exactly (a double product would give 3.0000000000000004).
        var peak = PeakHours.fromHistory(mondayHours(IntStream.rangeClosed(1, 15).asDoubleStream().toArray()), 20);

        assertEquals(3, peak.peakSlotCount());
    }

    @Test
    void tiesWithTheCutAreAllPeak() {
        // Position 2 holds a 9; every slot at 9 is peak even though that exceeds the 20 %.
        var peak = PeakHours.fromHistory(mondayHours(1, 2, 3, 4, 5, 9, 9, 9, 10, 1), 20);

        assertEquals(4, peak.peakSlotCount());
        assertTrue(peak.isPeak(DayOfWeek.MONDAY, 11));
        assertTrue(peak.isPeak(DayOfWeek.MONDAY, 12));
        assertTrue(peak.isPeak(DayOfWeek.MONDAY, 13));
        assertTrue(peak.isPeak(DayOfWeek.MONDAY, 14));
    }

    @Test
    void zeroOccupancyIsNeverPeakEvenWhenTheCutIsZero() {
        // Only 1 of 10 slots has demand; the cut (position 2) is 0 so only the busy slot counts.
        var peak = PeakHours.fromHistory(mondayHours(0, 0, 0, 5, 0, 0, 0, 0, 0, 0), 20);

        assertEquals(1, peak.peakSlotCount());
        assertTrue(peak.isPeak(DayOfWeek.MONDAY, 9));
        assertEquals(0, peak.cutoff());
    }

    @Test
    void anAllZeroHistoryHasNoPeak() {
        var peak = PeakHours.fromHistory(mondayHours(0, 0, 0, 0, 0), 20);

        assertEquals(0, peak.peakSlotCount());
        assertEquals(5, peak.slotCount());
    }

    @Test
    void whenEverySlotIsEqualAndPositiveEverySlotIsPeak() {
        var peak = PeakHours.fromHistory(mondayHours(4, 4, 4, 4, 4), 20);

        assertEquals(5, peak.peakSlotCount());
        assertEquals(1.0, peak.peakSlotCount() / (double) peak.slotCount());
    }

    @Test
    void anEmptyHistoryHasNoPeak() {
        var peak = PeakHours.fromHistory(List.of(), 20);

        assertEquals(0, peak.peakSlotCount());
        assertEquals(0, peak.slotCount());
    }

    @Test
    void aSingleSlotIsItsOwnCut() {
        var peak = PeakHours.fromHistory(mondayHours(3), 20);

        assertEquals(1, peak.peakSlotCount());
    }

    @Test
    void aHundredPercentMakesEveryBusySlotPeak() {
        var peak = PeakHours.fromHistory(mondayHours(0, 1, 2, 3), 100);

        assertEquals(3, peak.peakSlotCount());
        assertFalse(peak.isPeak(DayOfWeek.MONDAY, 6));
    }

    @Test
    void slotsAreSeparatedByWeekdayNotJustByHour() {
        var peak = PeakHours.fromHistory(List.of(
                new SlotOccupancy(DayOfWeek.MONDAY, 18, 8),
                new SlotOccupancy(DayOfWeek.TUESDAY, 18, 1),
                new SlotOccupancy(DayOfWeek.WEDNESDAY, 18, 1),
                new SlotOccupancy(DayOfWeek.THURSDAY, 18, 1),
                new SlotOccupancy(DayOfWeek.FRIDAY, 18, 1)), 20);

        assertTrue(peak.isPeak(DayOfWeek.MONDAY, 18));
        assertFalse(peak.isPeak(DayOfWeek.TUESDAY, 18));
    }

    @Test
    void thePercentileMustBeBetweenZeroExclusiveAndAHundred() {
        assertThrows(IllegalArgumentException.class, () -> PeakHours.fromHistory(mondayHours(1), 0));
        assertThrows(IllegalArgumentException.class, () -> PeakHours.fromHistory(mondayHours(1), 101));
        assertThrows(IllegalArgumentException.class, () -> PeakHours.fromHistory(mondayHours(1), Double.NaN));
    }

    @Test
    void theFallbackMarksTheConfiguredRangesOnEveryDayInsideTheOpeningHours() {
        var peak = PeakHours.fromFallback(List.of(new HourRange(6, 9), new HourRange(18, 21)), 6, 22);

        assertEquals(DemandSource.FALLBACK, peak.source());
        for (var day : DayOfWeek.values()) {
            assertTrue(peak.isPeak(day, 6));
            assertTrue(peak.isPeak(day, 8));
            assertFalse(peak.isPeak(day, 9));
            assertTrue(peak.isPeak(day, 18));
            assertTrue(peak.isPeak(day, 20));
            assertFalse(peak.isPeak(day, 21));
        }
        assertEquals(7 * 6, peak.peakSlotCount());
        assertEquals(7 * 16, peak.slotCount());
    }

    @Test
    void theFallbackIgnoresHoursOutsideTheOpeningHours() {
        var peak = PeakHours.fromFallback(List.of(new HourRange(4, 9)), 6, 22);

        assertFalse(peak.isPeak(DayOfWeek.MONDAY, 5));
        assertTrue(peak.isPeak(DayOfWeek.MONDAY, 6));
    }
}
