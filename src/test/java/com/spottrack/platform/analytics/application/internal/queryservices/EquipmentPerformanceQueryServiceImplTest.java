package com.spottrack.platform.analytics.application.internal.queryservices;

import com.spottrack.platform.analytics.application.queryservices.UsageAnalyticsQueryService;
import com.spottrack.platform.analytics.domain.model.queries.GetEquipmentPerformanceQuery;
import com.spottrack.platform.analytics.domain.model.queries.GetUsageHeatmapQuery;
import com.spottrack.platform.analytics.domain.model.valueobjects.CurrencyAmount;
import com.spottrack.platform.analytics.domain.model.valueobjects.EquipmentPerformance;
import com.spottrack.platform.analytics.domain.model.valueobjects.EquipmentUsage;
import com.spottrack.platform.analytics.domain.model.valueobjects.UsageClassification;
import com.spottrack.platform.analytics.domain.model.valueobjects.UsageHeatmap;
import com.spottrack.platform.gym.interfaces.acl.BranchSnapshot;
import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.gym.interfaces.acl.ZoneSnapshot;
import com.spottrack.platform.maintenance.interfaces.acl.MaintenanceActivitySnapshot;
import com.spottrack.platform.maintenance.interfaces.acl.MaintenanceActivitySnapshot.Completion;
import com.spottrack.platform.maintenance.interfaces.acl.MaintenanceActivitySnapshot.PartUsage;
import com.spottrack.platform.maintenance.interfaces.acl.MaintenanceActivitySnapshot.Ticket;
import com.spottrack.platform.maintenance.interfaces.acl.MaintenanceContextFacade;
import com.spottrack.platform.shared.application.time.GymClock;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import com.spottrack.platform.shared.domain.model.valueobjects.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EquipmentPerformanceQueryServiceImplTest {

    private static final LocalDate FROM = LocalDate.of(2026, 11, 1);
    private static final LocalDate TO = LocalDate.of(2026, 11, 30);
    private static final GymClock GYM_CLOCK = new GymClock(ZoneId.of("America/Lima"),
            Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC), () -> ZoneOffset.UTC);

    private UsageAnalyticsQueryService usageService;
    private GymContextFacade gymContextFacade;
    private MaintenanceContextFacade maintenanceContextFacade;
    private EquipmentPerformanceQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        usageService = mock(UsageAnalyticsQueryService.class);
        gymContextFacade = mock(GymContextFacade.class);
        maintenanceContextFacade = mock(MaintenanceContextFacade.class);
        service = new EquipmentPerformanceQueryServiceImpl(usageService, gymContextFacade, maintenanceContextFacade,
                GYM_CLOCK, 20, 50);

        when(usageService.handle(argThat((GetUsageHeatmapQuery q) -> q != null && q.from().equals(FROM))))
                .thenReturn(heatmap(FROM, TO, List.of(
                        usage("bike", "z-cardio", 1200, 30, 4.2),
                        usage("rack", "z-weights", 0, 0, 0),
                        usage("tread", "z-cardio", 6000, 90, 62.5))));
        when(usageService.handle(argThat((GetUsageHeatmapQuery q) -> q != null && q.from().equals(LocalDate.of(2026, 10, 2)))))
                .thenReturn(heatmap(LocalDate.of(2026, 10, 2), LocalDate.of(2026, 10, 31), List.of(
                        usage("bike", "z-cardio", 600, 15, 2.1),
                        usage("rack", "z-weights", 0, 0, 0),
                        usage("tread", "z-cardio", 6000, 90, 62.5))));
        when(gymContextFacade.findEquipmentSnapshotsByGymId("gym-1")).thenReturn(List.of(
                snapshot("bike", "Bicicleta", new Money(new BigDecimal("1200"), "USD")),
                snapshot("rack", "Rack", null),
                snapshot("tread", "Cinta", new Money(new BigDecimal("4800.5"), "USD"))));
        when(gymContextFacade.findZoneSnapshotsByGymId("gym-1")).thenReturn(List.of(
                new ZoneSnapshot("z-cardio", "b-1", "Cardio"), new ZoneSnapshot("z-weights", "b-1", "Pesas")));
        when(gymContextFacade.findBranchSnapshotsByGymId("gym-1")).thenReturn(List.of(
                new BranchSnapshot("b-1", "gym-1", "Miraflores", null)));
        when(gymContextFacade.findGymName("gym-1")).thenReturn(Optional.of("Gym Lima"));

        // Window: Nov 1 00:00 to Dec 1 00:00 in Lima = 05:00Z on both ends.
        when(maintenanceContextFacade.findMaintenanceActivity(any())).thenReturn(new MaintenanceActivitySnapshot(
                List.of(new Ticket("t-1", "tread", "CORRECTIVE", true, Instant.parse("2026-11-10T15:00:00Z")),
                        new Ticket("t-2", "tread", "PREVENTIVE", false, Instant.parse("2026-10-20T15:00:00Z")),
                        new Ticket("t-3", "rack", "CORRECTIVE", true, Instant.parse("2026-09-01T15:00:00Z"))),
                List.of(new Completion("t-1", "tread", "CORRECTIVE", new BigDecimal("150.00"), Instant.parse("2026-11-12T15:00:00Z")),
                        new Completion("t-2", "tread", "PREVENTIVE", new BigDecimal("50.00"), Instant.parse("2026-11-30T23:00:00Z")),
                        new Completion("t-3", "rack", "CORRECTIVE", new BigDecimal("999.00"), Instant.parse("2026-11-01T04:59:00Z"))),
                List.of(new PartUsage("t-1", "tread", 2, Instant.parse("2026-11-11T15:00:00Z")),
                        new PartUsage("t-3", "rack", 5, Instant.parse("2026-09-01T16:00:00Z")))));
    }

    @Test
    void combinesRealUsageInvestmentAndMaintenancePerMachine() {
        var report = service.handle(new GetEquipmentPerformanceQuery("gym-1", FROM, TO));

        assertEquals("Gym Lima", report.gymName());
        var tread = row(report.equipment(), "tread");
        assertEquals("Cinta", tread.equipmentName());
        assertEquals("Miraflores", tread.branchName());
        assertEquals("Cardio", tread.zoneName(), "zones are named, not shown as UUIDs");
        assertEquals(UsageClassification.SATURATED, tread.classification());
        assertEquals(new CurrencyAmount("USD", new BigDecimal("4800.50")), tread.purchasePrice());
        assertEquals(new BigDecimal("150.00"), tread.correctiveCost());
        assertEquals(new BigDecimal("50.00"), tread.preventiveCost(), "6 pm in Lima on the last day is still inside the window");
        assertEquals(new BigDecimal("200.00"), tread.maintenanceCost());
        assertEquals(2, tread.completedMaintenances());
        assertEquals(2, tread.sparePartUnits());
        assertEquals(1, tread.ticketsOpened(), "t-2 was opened before the window");
        assertEquals(1, tread.openTickets());
        // 200 over 100 hours of use
        assertEquals(new BigDecimal("2.00"), tread.maintenanceCostPerUsageHour());
        assertEquals(0.0, tread.usageChangePercent());
    }

    @Test
    void anUnusedMachineIsUnderusedAndHasNoCostPerHour() {
        var report = service.handle(new GetEquipmentPerformanceQuery("gym-1", FROM, TO));

        var rack = row(report.equipment(), "rack");
        assertEquals(UsageClassification.UNDERUSED, rack.classification());
        assertNull(rack.maintenanceCostPerUsageHour());
        assertNull(rack.usageChangePercent(), "no use in the previous window to compare with");
        assertNull(rack.purchasePrice());
        assertEquals(new BigDecimal("0.00"), rack.maintenanceCost(), "a log closed one minute before the window is left out");
        assertEquals(0, rack.sparePartUnits());
        assertEquals("rack", report.equipment().getFirst().equipmentId(), "least used first");
    }

    @Test
    void totalsAddTheMachinesUpAndKeepPurchaseValuePerCurrency() {
        var totals = service.handle(new GetEquipmentPerformanceQuery("gym-1", FROM, TO)).totals();

        assertEquals(3, totals.equipmentCount());
        assertEquals(7200.0, totals.usageMinutes());
        assertEquals(6600.0, totals.previousUsageMinutes());
        assertEquals(9.1, totals.usageChangePercent());
        assertEquals(2, totals.underusedCount());
        assertEquals(1, totals.saturatedCount());
        assertEquals(1, totals.unusedCount());
        assertEquals(List.of(new CurrencyAmount("USD", new BigDecimal("6000.50"))), totals.purchaseValue());
        assertEquals(new BigDecimal("200.00"), totals.maintenanceCost());
        assertEquals(new BigDecimal("1.67"), totals.maintenanceCostPerUsageHour());
        assertEquals(1, totals.openTickets());
    }

    @Test
    void thePreviousWindowHasTheSameLengthAndEndsTheDayBeforeFrom() {
        service.handle(new GetEquipmentPerformanceQuery("gym-1", FROM, TO));

        var captor = ArgumentCaptor.forClass(GetUsageHeatmapQuery.class);
        verify(usageService, times(2)).handle(captor.capture());
        var previous = captor.getAllValues().get(1);
        assertEquals(LocalDate.of(2026, 10, 2), previous.from());
        assertEquals(LocalDate.of(2026, 10, 31), previous.to());
    }

    @Test
    void rejectsInconsistentThresholds() {
        assertThrows(IllegalArgumentException.class, () -> new EquipmentPerformanceQueryServiceImpl(
                usageService, gymContextFacade, maintenanceContextFacade, GYM_CLOCK, 60, 50));
    }

    private static EquipmentPerformance row(List<EquipmentPerformance> rows, String id) {
        return rows.stream().filter(r -> r.equipmentId().equals(id)).findFirst().orElseThrow();
    }

    private static UsageHeatmap heatmap(LocalDate from, LocalDate to, List<EquipmentUsage> equipment) {
        return new UsageHeatmap(from, to, 6, 22, equipment.size(), 0, 0, null, 0, List.of(), equipment, List.of(), 0, 0, List.of());
    }

    private static EquipmentUsage usage(String id, String zoneId, double minutes, int sessions, double utilization) {
        return new EquipmentUsage(id, zoneId, minutes, sessions, utilization, 0);
    }

    private static EquipmentSnapshot snapshot(String id, String name, Money price) {
        return new EquipmentSnapshot(id, name, "M-1", EquipmentStatus.AVAILABLE, null, null, price);
    }
}
