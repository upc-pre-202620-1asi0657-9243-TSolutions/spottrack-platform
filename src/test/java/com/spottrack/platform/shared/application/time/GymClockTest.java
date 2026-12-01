package com.spottrack.platform.shared.application.time;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GymClockTest {

    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    private static GymClock clock(String storageZone, Instant now) {
        return new GymClock(LIMA, Clock.fixed(now, ZoneOffset.UTC), () -> ZoneId.of(storageZone));
    }

    @ParameterizedTest(name = "storage zone {0}")
    @ValueSource(strings = {"UTC", "America/Lima", "Asia/Tokyo", "Europe/Madrid"})
    void aGymWallClockSurvivesTheTripThroughStorageInAnyJvmZone(String storageZone) {
        var gymClock = clock(storageZone, Instant.parse("2026-12-01T12:00:00Z"));
        var gym = LocalDateTime.of(2026, 12, 7, 18, 30);

        assertEquals(gym, gymClock.toGym(gymClock.toStorage(gym)));
    }

    @Test
    void utcStorageReadsFiveHoursEarlierOnTheLimaWallClock() {
        var gymClock = clock("UTC", Instant.parse("2026-12-01T12:00:00Z"));

        assertEquals(LocalDateTime.of(2026, 12, 1, 13, 0), gymClock.toGym(LocalDateTime.of(2026, 12, 1, 18, 0)));
        assertEquals(LocalDateTime.of(2026, 12, 1, 18, 0), gymClock.toStorage(LocalDateTime.of(2026, 12, 1, 13, 0)));
    }

    @Test
    void limaStorageIsTheIdentity() {
        var gymClock = clock("America/Lima", Instant.parse("2026-12-01T12:00:00Z"));
        var wall = LocalDateTime.of(2026, 12, 1, 18, 0);

        assertEquals(wall, gymClock.toGym(wall));
        assertEquals(wall, gymClock.toStorage(wall));
    }

    @Test
    void theStorageCrossingMidnightChangesTheDayAndTheWeekdayOnTheGymClock() {
        var gymClock = clock("UTC", Instant.parse("2026-12-01T12:00:00Z"));
        // 2026-12-07 is a Monday; 02:00 UTC is still Sunday 21:00 in Lima.
        var storedMondayEarlyUtc = LocalDateTime.of(2026, 12, 7, 2, 0);

        var gym = gymClock.toGym(storedMondayEarlyUtc);

        assertEquals(LocalDateTime.of(2026, 12, 6, 21, 0), gym);
        assertEquals(DayOfWeek.SUNDAY, gym.getDayOfWeek());
        assertEquals(DayOfWeek.MONDAY, storedMondayEarlyUtc.getDayOfWeek());
    }

    @Test
    void aGymEveningFallsOnTheNextStorageDayWhenTheJvmIsInUtc() {
        var gymClock = clock("UTC", Instant.parse("2026-12-01T12:00:00Z"));
        // Sunday 20:00 in Lima is Monday 01:00 UTC.
        var stored = gymClock.toStorage(LocalDateTime.of(2026, 12, 6, 20, 0));

        assertEquals(LocalDateTime.of(2026, 12, 7, 1, 0), stored);
        assertEquals(DayOfWeek.MONDAY, stored.getDayOfWeek());
    }

    @Test
    void todayIsTheGymDayNotTheStorageDay() {
        // 03:00 UTC on the 2nd is still 22:00 on the 1st in Lima.
        var gymClock = clock("UTC", Instant.parse("2026-12-02T03:00:00Z"));

        assertEquals(LocalDate.of(2026, 12, 1), gymClock.todayInGym());
        assertEquals(LocalDateTime.of(2026, 12, 1, 22, 0), gymClock.nowInGym());
    }

    @ParameterizedTest(name = "storage zone {0}")
    @ValueSource(strings = {"UTC", "America/Lima"})
    void instantsAndStorageValuesConvertBothWays(String storageZone) {
        var gymClock = clock(storageZone, Instant.parse("2026-12-01T12:00:00Z"));
        var instant = Instant.parse("2026-12-07T01:00:00Z");

        assertEquals(instant, gymClock.instantOfStorage(gymClock.storageOf(instant)));
        assertEquals(LocalDateTime.of(2026, 12, 6, 20, 0), gymClock.fromInstant(instant));
        assertEquals(instant, gymClock.toInstant(LocalDateTime.of(2026, 12, 6, 20, 0)));
    }

    @Test
    void anUnknownZoneFailsAtStartup() {
        assertThrows(Exception.class, () -> new GymClock("Not/AZone", Clock.systemUTC()));
    }

    @Test
    void theSpringConstructorFollowsTheJvmDefaultZoneAtCallTime() {
        var original = java.util.TimeZone.getDefault();
        try {
            var gymClock = new GymClock("America/Lima", Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC));
            var wall = LocalDateTime.of(2026, 12, 1, 18, 0);

            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
            assertEquals(LocalDateTime.of(2026, 12, 1, 23, 0), gymClock.toStorage(wall));

            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Lima"));
            assertEquals(wall, gymClock.toStorage(wall));
        } finally {
            java.util.TimeZone.setDefault(original);
        }
    }
}
