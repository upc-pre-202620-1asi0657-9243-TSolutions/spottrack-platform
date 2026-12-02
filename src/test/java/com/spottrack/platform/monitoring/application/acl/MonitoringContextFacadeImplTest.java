package com.spottrack.platform.monitoring.application.acl;

import com.spottrack.platform.monitoring.domain.model.aggregates.SessionTracker;
import com.spottrack.platform.monitoring.domain.repositories.SessionTrackerRepository;
import com.spottrack.platform.monitoring.interfaces.acl.OpenUsageSnapshot;
import com.spottrack.platform.shared.application.time.GymClock;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MonitoringContextFacadeImplTest {

    // Storage zone UTC: the fixed clock reads 12:00 in storage time.
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 12, 0);

    private final SessionTrackerRepository repository = mock(SessionTrackerRepository.class);
    private final MonitoringContextFacadeImpl facade = new MonitoringContextFacadeImpl(repository,
            new GymClock(ZoneId.of("America/Lima"), Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC),
                    () -> ZoneId.of("UTC")));

    @Test
    void reportsOpenUseUpToTheEndOfItsActivityNeverPastNow() {
        when(repository.findAll()).thenReturn(List.of(
                tracker("future-window", "A", NOW.minusMinutes(20), NOW.minusMinutes(5), NOW.plusMinutes(10)),
                tracker("elapsed-window", "B", NOW.minusMinutes(30), NOW.minusMinutes(12), NOW.minusMinutes(8)),
                tracker("signal-after-window", "A", NOW.minusMinutes(40), NOW.minusMinutes(2), NOW.minusMinutes(10))));

        var open = facade.findOpenUsage(List.of("A", "B"));

        assertEquals(List.of(
                new OpenUsageSnapshot("future-window", "A", NOW.minusMinutes(20), NOW),
                new OpenUsageSnapshot("elapsed-window", "B", NOW.minusMinutes(30), NOW.minusMinutes(8)),
                new OpenUsageSnapshot("signal-after-window", "A", NOW.minusMinutes(40), NOW.minusMinutes(2))), open);
    }

    @Test
    void leavesOutTrackersWithoutMotionAndOtherEquipment() {
        when(repository.findAll()).thenReturn(List.of(
                tracker("no-motion", "A", null, null, null),
                tracker("other-equipment", "Z", NOW.minusMinutes(20), NOW.minusMinutes(5), null)));

        assertTrue(facade.findOpenUsage(List.of("A", "B")).isEmpty());
        assertTrue(facade.findOpenUsage(List.of()).isEmpty());
    }

    private static SessionTracker tracker(String id, String equipmentId, LocalDateTime firstActivityAt,
                                          LocalDateTime lastActivityAt, LocalDateTime activeUntil) {
        return new SessionTracker(1L, id, equipmentId, null, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT,
                true, false, firstActivityAt, lastActivityAt, activeUntil, NOW.minusHours(1));
    }
}
