package com.spottrack.platform.analytics.application.internal.queryservices;

import com.spottrack.platform.analytics.domain.model.aggregates.UsageSession;
import com.spottrack.platform.analytics.domain.model.queries.GetUsageHeatmapQuery;
import com.spottrack.platform.analytics.domain.model.valueobjects.DailyUsage;
import com.spottrack.platform.analytics.domain.model.valueobjects.DayHourOccupancy;
import com.spottrack.platform.analytics.domain.model.valueobjects.EquipmentUsage;
import com.spottrack.platform.analytics.domain.model.valueobjects.HourlyOccupancy;
import com.spottrack.platform.analytics.domain.repositories.UsageSessionRepository;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.monitoring.interfaces.acl.MonitoringContextFacade;
import com.spottrack.platform.monitoring.interfaces.acl.OpenUsageSnapshot;
import com.spottrack.platform.shared.application.time.GymClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UsageAnalyticsQueryServiceImplTest {

    private static final LocalDate DAY = LocalDate.of(2026, 1, 5);

    private final List<UsageSession> sessions = new ArrayList<>();
    private final List<OpenUsageSnapshot> openUsage = new ArrayList<>();
    private final GymContextFacade gymContextFacade = mock(GymContextFacade.class);
    private final MonitoringContextFacade monitoringContextFacade = mock(MonitoringContextFacade.class);
    private UsageAnalyticsQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        UsageSessionRepository repository = new InMemoryUsageSessionRepository(sessions);
        service = serviceWith(repository, ZoneId.systemDefault());
        when(gymContextFacade.findEquipmentSnapshotsByGymId("gym")).thenReturn(List.of(
                equipment("A", EquipmentStatus.AVAILABLE),
                equipment("B", EquipmentStatus.OCCUPIED),
                equipment("C", EquipmentStatus.DECOMMISSIONED)));
        when(monitoringContextFacade.findOpenUsage(any())).thenAnswer(invocation -> {
            Collection<String> ids = invocation.getArgument(0);
            return openUsage.stream().filter(o -> ids.contains(o.equipmentId())).toList();
        });
    }

    private UsageAnalyticsQueryServiceImpl serviceWith(UsageSessionRepository repository, ZoneId storageZone) {
        var gymClock = new GymClock(ZoneId.of("America/Lima"), Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC),
                () -> storageZone);
        return new UsageAnalyticsQueryServiceImpl(repository, gymContextFacade, monitoringContextFacade, gymClock, 6, 22);
    }

    @Test
    void computesOccupancyHeatAndPeakFromSessionHistory() {
        session("A", DAY.atTime(8, 0), DAY.atTime(9, 0));
        session("B", DAY.atTime(8, 30), DAY.atTime(9, 30));
        session("A", DAY.atTime(23, 0), DAY.atTime(23, 30)); // after closing: usage, not occupancy
        session("B", DAY.minusDays(1).atTime(10, 0), DAY.minusDays(1).atTime(11, 0)); // previous window

        var heatmap = service.handle(new GetUsageHeatmapQuery("gym", null, DAY, DAY));

        assertEquals(2, heatmap.equipmentCount(), "decommissioned equipment is left out");
        // 120 open-hour minutes / (2 machines × 16 h × 60 min)
        assertEquals(6.3, heatmap.occupancyRate());
        assertEquals(3.1, heatmap.previousOccupancyRate());
        assertEquals(8, heatmap.peakHour());
        assertEquals(75.0, heatmap.peakOccupancyRate());
        assertEquals(new HourlyOccupancy(9, 25.0), heatmap.hourly().get(3));
        assertEquals(16, heatmap.hourly().size());

        var a = usageOf(heatmap.equipment(), "A");
        var b = usageOf(heatmap.equipment(), "B");
        assertEquals(90.0, a.activeMinutes());
        assertEquals(2, a.sessionCount());
        // 60 of its 90 minutes fall inside opening hours: 60 / 960 opening minutes
        assertEquals(6.3, a.utilizationRate(), "minutes after closing never inflate the utilization");
        assertEquals(1.0, a.heat());
        assertEquals(0.667, b.heat());
    }

    @Test
    void emptyHistoryHasNoPeakAndColdHeat() {
        var heatmap = service.handle(new GetUsageHeatmapQuery("gym", null, DAY, DAY));

        assertEquals(0.0, heatmap.occupancyRate());
        assertNull(heatmap.peakHour());
        heatmap.equipment().forEach(e -> assertEquals(0.0, e.heat()));
    }

    @Test
    void splitsUsageByDayOfWeekForTheWindowAndTheOneBefore() {
        var monday = DAY; // 2026-01-05 is a Monday
        session("A", monday.atTime(8, 0), monday.atTime(9, 0));
        session("A", monday.plusDays(2).atTime(10, 0), monday.plusDays(2).atTime(10, 30));
        session("B", monday.plusDays(4).atTime(23, 30), monday.plusDays(5).atTime(0, 15)); // crosses midnight
        session("B", monday.minusDays(7).atTime(8, 0), monday.minusDays(7).atTime(8, 45)); // previous week

        var heatmap = service.handle(new GetUsageHeatmapQuery("gym", null, monday, monday.plusDays(6)));

        assertEquals(7, heatmap.daily().size());
        assertEquals(new DailyUsage(DayOfWeek.MONDAY, 60.0, 45.0), heatmap.daily().get(0));
        assertEquals(new DailyUsage(DayOfWeek.TUESDAY, 0.0, 0.0), heatmap.daily().get(1));
        assertEquals(new DailyUsage(DayOfWeek.WEDNESDAY, 30.0, 0.0), heatmap.daily().get(2));
        assertEquals(new DailyUsage(DayOfWeek.FRIDAY, 30.0, 0.0), heatmap.daily().get(4));
        assertEquals(new DailyUsage(DayOfWeek.SATURDAY, 15.0, 0.0), heatmap.daily().get(5));
        assertEquals(0, heatmap.inactiveEquipmentCount());
        assertEquals(1, heatmap.previousInactiveEquipmentCount(), "A had no use the week before");
    }

    @Test
    void splitsOccupancyByDayOfWeekAndHour() {
        var monday = DAY; // 2026-01-05 is a Monday
        session("A", monday.atTime(18, 0), monday.atTime(19, 0));
        session("B", monday.atTime(18, 0), monday.atTime(18, 30));
        session("A", monday.plusDays(2).atTime(7, 0), monday.plusDays(2).atTime(7, 15));
        session("B", monday.plusDays(2).atTime(23, 0), monday.plusDays(2).atTime(23, 30)); // after closing

        var heatmap = service.handle(new GetUsageHeatmapQuery("gym", null, monday, monday.plusDays(6)));

        assertEquals(7 * 16, heatmap.hourlyByDay().size(), "every weekday x opening hour of a past week");
        // 90 minutes of 2 machines x 60 minutes
        assertEquals(new DayHourOccupancy(DayOfWeek.MONDAY, 18, 75.0), slot(heatmap.hourlyByDay(), DayOfWeek.MONDAY, 18));
        assertEquals(new DayHourOccupancy(DayOfWeek.WEDNESDAY, 7, 12.5), slot(heatmap.hourlyByDay(), DayOfWeek.WEDNESDAY, 7));
        assertEquals(0.0, slot(heatmap.hourlyByDay(), DayOfWeek.TUESDAY, 18).occupancyRate());
        assertTrue(heatmap.hourlyByDay().stream().noneMatch(o -> o.hour() >= 22), "closed hours are left out");
    }

    @Test
    void hourlyByDayLeavesOutWeekdaysTheWindowNeverReached() {
        session("A", DAY.atTime(8, 0), DAY.atTime(9, 0));

        var heatmap = service.handle(new GetUsageHeatmapQuery("gym", null, DAY, DAY));

        assertEquals(16, heatmap.hourlyByDay().size());
        assertTrue(heatmap.hourlyByDay().stream().allMatch(o -> DayOfWeek.MONDAY.equals(o.dayOfWeek())));
        assertEquals(50.0, slot(heatmap.hourlyByDay(), DayOfWeek.MONDAY, 8).occupancyRate());
    }

    @Test
    void equipmentWithoutHistoryCountsAsInactiveInBothWindows() {
        var heatmap = service.handle(new GetUsageHeatmapQuery("gym", null, DAY, DAY));

        assertEquals(2, heatmap.inactiveEquipmentCount(), "decommissioned equipment is left out");
        assertEquals(2, heatmap.previousInactiveEquipmentCount());
        heatmap.daily().forEach(d -> {
            assertEquals(0.0, d.activeMinutes());
            assertEquals(0.0, d.previousActiveMinutes());
        });
    }

    @Test
    void bucketsUtcStoredSessionsOnTheGymWallClockCrossingMidnightAndWeekday() {
        var utc = serviceWith(new InMemoryUsageSessionRepository(sessions), ZoneId.of("UTC"));
        // Stored as UTC wall clock: Tuesday 2026-01-06 01:00-02:00 = Monday 2026-01-05 20:00-21:00 in Lima.
        session("A", LocalDateTime.of(2026, 1, 6, 1, 0), LocalDateTime.of(2026, 1, 6, 2, 0));
        session("B", LocalDateTime.of(2026, 1, 6, 1, 0), LocalDateTime.of(2026, 1, 6, 1, 30));

        var heatmap = utc.handle(new GetUsageHeatmapQuery("gym", null, DAY, DAY));

        assertEquals(75.0, slot(heatmap.hourlyByDay(), DayOfWeek.MONDAY, 20).occupancyRate(),
                "the evening falls on Monday 20:00 of the gym, not on Tuesday 01:00");
        assertEquals(1, heatmap.hourlyByDay().stream().filter(o -> o.occupancyRate() > 0).count());
        assertEquals(20, heatmap.peakHour());
        assertEquals(new DailyUsage(DayOfWeek.MONDAY, 90.0, 0.0), heatmap.daily().get(0));
        assertEquals(new DailyUsage(DayOfWeek.TUESDAY, 0.0, 0.0), heatmap.daily().get(1));
    }

    @Test
    void theSameSessionsStoredInLimaWallClockGiveTheSameHeatmap() {
        var utcSessions = new ArrayList<UsageSession>();
        var limaSessions = new ArrayList<UsageSession>();
        utcSessions.add(new UsageSession(null, "A", LocalDateTime.of(2026, 1, 6, 1, 0), LocalDateTime.of(2026, 1, 6, 2, 0)));
        limaSessions.add(new UsageSession(null, "A", LocalDateTime.of(2026, 1, 5, 20, 0), LocalDateTime.of(2026, 1, 5, 21, 0)));

        var fromUtc = serviceWith(new InMemoryUsageSessionRepository(utcSessions), ZoneId.of("UTC"))
                .handle(new GetUsageHeatmapQuery("gym", null, DAY, DAY));
        var fromLima = serviceWith(new InMemoryUsageSessionRepository(limaSessions), ZoneId.of("America/Lima"))
                .handle(new GetUsageHeatmapQuery("gym", null, DAY, DAY));

        assertEquals(fromLima.hourlyByDay(), fromUtc.hourlyByDay());
        assertEquals(fromLima.hourly(), fromUtc.hourly());
        assertEquals(fromLima.daily(), fromUtc.daily());
        assertEquals(fromLima.occupancyRate(), fromUtc.occupancyRate());
    }

    @Test
    void theWindowIsAGymDayEvenWhenTheStorageDayDiffers() {
        var utc = serviceWith(new InMemoryUsageSessionRepository(sessions), ZoneId.of("UTC"));
        // Sunday 2026-01-04 20:30-21:00 in Lima is Monday 2026-01-05 01:30-02:00 UTC: outside the Monday window in the gym.
        session("A", LocalDateTime.of(2026, 1, 5, 1, 30), LocalDateTime.of(2026, 1, 5, 2, 0));

        var heatmap = utc.handle(new GetUsageHeatmapQuery("gym", null, DAY, DAY));

        assertEquals(0.0, heatmap.occupancyRate());
        assertTrue(heatmap.hourlyByDay().stream().allMatch(o -> o.occupancyRate() == 0.0));
    }

    // The fixed clock reads 2026-12-01T12:00Z: 07:00 of Tuesday 2026-12-01 in Lima.
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

    @Test
    void countsUseInProgressInTheHourItIsHappening() {
        var utc = serviceWith(new InMemoryUsageSessionRepository(sessions), ZoneId.of("UTC"));
        // Open since 11:20 UTC (06:20 in Lima), reported up to now by the monitoring context.
        openUsage.add(new OpenUsageSnapshot("t-live", "A", LocalDateTime.of(2026, 12, 1, 11, 20), LocalDateTime.of(2026, 12, 1, 12, 0)));

        var heatmap = utc.handle(new GetUsageHeatmapQuery("gym", null, TODAY, TODAY));

        // 40 minutes of 2 machines x 60 minutes of the 06:00 slot
        assertEquals(new HourlyOccupancy(6, 33.3), heatmap.hourly().get(0));
        assertEquals(33.3, slot(heatmap.hourlyByDay(), DayOfWeek.TUESDAY, 6).occupancyRate());
        assertEquals(6, heatmap.peakHour());
        var a = usageOf(heatmap.equipment(), "A");
        assertEquals(40.0, a.activeMinutes());
        assertEquals(1, a.sessionCount());
        assertEquals(1, heatmap.inactiveEquipmentCount());
    }

    @Test
    void useInProgressNeverCountsPastNow() {
        var utc = serviceWith(new InMemoryUsageSessionRepository(sessions), ZoneId.of("UTC"));
        // A window announced past the present only counts up to now (07:00 in Lima).
        openUsage.add(new OpenUsageSnapshot("t-live", "A", LocalDateTime.of(2026, 12, 1, 11, 30), LocalDateTime.of(2026, 12, 1, 12, 20)));

        var heatmap = utc.handle(new GetUsageHeatmapQuery("gym", null, TODAY, TODAY));

        assertEquals(30.0, usageOf(heatmap.equipment(), "A").activeMinutes());
        assertTrue(heatmap.hourlyByDay().stream().noneMatch(o -> o.hour() == 7 && o.occupancyRate() > 0));
    }

    @Test
    void useAlreadyRecordedAsASessionIsNotCountedTwice() {
        var utc = serviceWith(new InMemoryUsageSessionRepository(sessions), ZoneId.of("UTC"));
        var start = LocalDateTime.of(2026, 12, 1, 11, 20);
        var end = LocalDateTime.of(2026, 12, 1, 11, 50);
        sessions.add(new UsageSession("t-1", "A", start, end));
        openUsage.add(new OpenUsageSnapshot("t-1", "A", start, end));
        openUsage.add(new OpenUsageSnapshot("t-2", "C", start, end)); // decommissioned: out of scope

        var heatmap = utc.handle(new GetUsageHeatmapQuery("gym", null, TODAY, TODAY));

        var a = usageOf(heatmap.equipment(), "A");
        assertEquals(30.0, a.activeMinutes());
        assertEquals(1, a.sessionCount());
        assertEquals(25.0, heatmap.hourly().get(0).occupancyRate());
    }

    @Test
    void useInProgressIsLeftOutOfAPastWindow() {
        var utc = serviceWith(new InMemoryUsageSessionRepository(sessions), ZoneId.of("UTC"));
        openUsage.add(new OpenUsageSnapshot("t-live", "A", LocalDateTime.of(2026, 12, 1, 11, 20), LocalDateTime.of(2026, 12, 1, 12, 0)));

        var heatmap = utc.handle(new GetUsageHeatmapQuery("gym", null, DAY, DAY));

        assertEquals(0.0, usageOf(heatmap.equipment(), "A").activeMinutes());
        assertEquals(0.0, heatmap.occupancyRate());
    }

    private void session(String equipmentId, LocalDateTime start, LocalDateTime end) {
        sessions.add(new UsageSession(null, equipmentId, start, end));
    }

    private static EquipmentSnapshot equipment(String id, EquipmentStatus status) {
        return new EquipmentSnapshot(id, null, null, status, "zone");
    }

    private static DayHourOccupancy slot(List<DayHourOccupancy> slots, DayOfWeek day, int hour) {
        return slots.stream().filter(o -> day.equals(o.dayOfWeek()) && o.hour() == hour).findFirst().orElseThrow();
    }

    private static EquipmentUsage usageOf(List<EquipmentUsage> usage, String equipmentId) {
        return usage.stream().filter(u -> u.equipmentId().equals(equipmentId)).findFirst().orElseThrow();
    }

    private record InMemoryUsageSessionRepository(List<UsageSession> sessions) implements UsageSessionRepository {
        public UsageSession save(UsageSession usageSession) { sessions.add(usageSession); return usageSession; }
        public List<UsageSession> saveAll(List<UsageSession> usageSessions) { sessions.addAll(usageSessions); return usageSessions; }
        public boolean existsByEquipmentId(String equipmentId) {
            return sessions.stream().anyMatch(s -> s.getEquipmentId().equals(equipmentId));
        }
        public List<UsageSession> findOverlapping(Collection<String> equipmentIds, LocalDateTime from, LocalDateTime to) {
            return sessions.stream()
                    .filter(s -> equipmentIds.contains(s.getEquipmentId()))
                    .filter(s -> s.getStartedAt().isBefore(to) && s.getEndedAt().isAfter(from))
                    .toList();
        }
    }
}
