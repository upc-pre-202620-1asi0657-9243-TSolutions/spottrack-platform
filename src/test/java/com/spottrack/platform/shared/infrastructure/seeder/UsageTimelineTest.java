package com.spottrack.platform.shared.infrastructure.seeder;

import com.spottrack.platform.shared.application.time.GymClock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UsageTimelineTest {

    private static GymClock clockIn(String storageZone, String now) {
        return new GymClock(ZoneId.of("America/Lima"), Clock.fixed(Instant.parse(now), ZoneOffset.UTC), () -> ZoneId.of(storageZone));
    }

    @ParameterizedTest(name = "storage zone {0}")
    @ValueSource(strings = {"UTC", "America/Lima", "Asia/Tokyo"})
    void seededSessionsStayInsideOpeningHoursOnTheGymClockWhateverTheStorageZone(String storageZone) {
        var gymClock = clockIn(storageZone, "2026-12-01T12:00:00Z");
        var random = new Random(7);
        for (int i = 0; i < 2000; i++) {
            long seconds = 180 + random.nextInt(3600);
            var gymStart = UsageTimeline.start(UsageTimeline.recentDay(random, 30, gymClock), seconds, random);
            var storedStart = gymClock.toStorage(gymStart);
            var storedEnd = gymClock.toStorage(gymStart.plusSeconds(seconds));

            var start = gymClock.toGym(storedStart);
            var end = gymClock.toGym(storedEnd);
            assertEquals(gymStart, start);
            assertFalse(start.getHour() < 6, "starts at or after opening: " + start);
            assertFalse(end.isAfter(start.toLocalDate().atTime(22, 0)), "ends by closing: " + end);
        }
    }

    @ParameterizedTest(name = "storage zone {0}")
    @ValueSource(strings = {"UTC", "America/Lima"})
    void recentDayCountsFromTheGymDayNotTheStorageDay(String storageZone) {
        // 03:00 UTC on 12-02 is still 22:00 on 12-01 in Lima.
        var gymClock = clockIn(storageZone, "2026-12-02T03:00:00Z");
        var random = new Random(1);
        for (int i = 0; i < 200; i++) {
            var day = UsageTimeline.recentDay(random, 5, gymClock);
            assertFalse(day.isAfter(LocalDate.of(2026, 12, 1)));
            assertTrue(day.isAfter(LocalDate.of(2026, 11, 26)));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTC"})
    void anEveningSessionIsStoredOnTheNextDayWhenTheJvmIsInUtc(String storageZone) {
        var gymClock = clockIn(storageZone, "2026-12-01T12:00:00Z");

        assertEquals(LocalDateTime.of(2026, 12, 7, 1, 30), gymClock.toStorage(LocalDateTime.of(2026, 12, 6, 20, 30)));
    }
}
