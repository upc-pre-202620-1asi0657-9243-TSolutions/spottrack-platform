package com.spottrack.platform.analytics.application.acl;

import com.spottrack.platform.analytics.application.queryservices.UsageAnalyticsQueryService;
import com.spottrack.platform.analytics.domain.model.queries.GetUsageHeatmapQuery;
import com.spottrack.platform.analytics.domain.model.valueobjects.DayHourOccupancy;
import com.spottrack.platform.analytics.domain.model.valueobjects.EquipmentUsage;
import com.spottrack.platform.analytics.domain.model.valueobjects.UsageHeatmap;
import com.spottrack.platform.analytics.interfaces.acl.DemandSnapshot;
import com.spottrack.platform.shared.application.time.GymClock;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnalyticsContextFacadeImplTest {

    // 2026-12-08 02:00 UTC is still Monday 2026-12-07 21:00 in Lima.
    private final GymClock clock = new GymClock(ZoneId.of("America/Lima"),
            Clock.fixed(Instant.parse("2026-12-08T02:00:00Z"), ZoneOffset.UTC), ZoneId::systemDefault);
    private final UsageAnalyticsQueryService heatmaps = mock(UsageAnalyticsQueryService.class);
    private final AnalyticsContextFacadeImpl facade = new AnalyticsContextFacadeImpl(heatmaps, clock);

    @Test
    void readsTheLastFullWeeksEndingYesterdayOnTheGymClock() {
        var heatmap = new UsageHeatmap(LocalDate.of(2026, 11, 9), LocalDate.of(2026, 12, 6), 6, 22, 2, 0, 0, null, 0,
                List.of(), List.of(new EquipmentUsage("a", "z", 0, 20, 0, 0), new EquipmentUsage("b", "z", 0, 15, 0, 0)),
                List.of(), 0, 0, List.of(new DayHourOccupancy(DayOfWeek.MONDAY, 18, 42.5)));
        when(heatmaps.handle(new GetUsageHeatmapQuery("gym-1", "branch-1", LocalDate.of(2026, 11, 9), LocalDate.of(2026, 12, 6))))
                .thenReturn(heatmap);

        var demand = facade.fetchDemand("gym-1", "branch-1", 4);

        assertEquals(35, demand.sessionCount());
        assertEquals(6, demand.openingHour());
        assertEquals(22, demand.closingHour());
        assertEquals(List.of(new DemandSnapshot.Slot(DayOfWeek.MONDAY, 18, 42.5)), demand.slots());
    }

    @Test
    void aBranchlessQueryIsScopedToTheGym() {
        when(heatmaps.handle(org.mockito.ArgumentMatchers.any())).thenReturn(new UsageHeatmap(LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 6), 6, 22, 0, 0, 0, null, 0, List.of(), List.of(), List.of(), 0, 0, List.of()));

        facade.fetchDemand("gym-1", null, 1);

        var query = ArgumentCaptor.forClass(GetUsageHeatmapQuery.class);
        verify(heatmaps).handle(query.capture());
        assertEquals(null, query.getValue().branchId());
        assertEquals(LocalDate.of(2026, 11, 30), query.getValue().from());
        assertEquals(LocalDate.of(2026, 12, 6), query.getValue().to());
    }

    @Test
    void atLeastOneWeekIsRequired() {
        assertThrows(IllegalArgumentException.class, () -> facade.fetchDemand("gym-1", null, 0));
    }
}
