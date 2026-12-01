package com.spottrack.platform.maintenance.application.internal.commandservices;

import com.spottrack.platform.analytics.interfaces.acl.AnalyticsContextFacade;
import com.spottrack.platform.analytics.interfaces.acl.DemandSnapshot;
import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.maintenance.application.commandServices.BlockScheduleFailure;
import com.spottrack.platform.maintenance.application.internal.blocking.BlockEquipmentGateway;
import com.spottrack.platform.maintenance.application.internal.blocking.BlockTransitionGuard;
import com.spottrack.platform.maintenance.application.internal.blocking.InMemoryMaintenanceBlockRepository;
import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.commands.CancelMaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.commands.ScheduleMaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.valueobjects.DemandSource;
import com.spottrack.platform.maintenance.domain.model.valueobjects.HourRange;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockStatus;
import com.spottrack.platform.maintenance.domain.repositories.TechnicalTicketRepository;
import com.spottrack.platform.maintenance.domain.services.MaintenanceBlockingPolicy;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.application.time.GymClock;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MaintenanceBlockCommandServiceImplTest {

    private static final String EQUIPMENT = "eq-1";
    // 2026-12-07 (Monday) 05:00 in Lima.
    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    private final InMemoryMaintenanceBlockRepository blocks = new InMemoryMaintenanceBlockRepository();
    private final GymContextFacade gym = mock(GymContextFacade.class);
    private final AnalyticsContextFacade analytics = mock(AnalyticsContextFacade.class);
    private final TechnicalTicketRepository tickets = mock(TechnicalTicketRepository.class);
    private final BlockTransitionGuard guard = new BlockTransitionGuard();
    private MaintenanceBlockCommandServiceImpl service;
    private EquipmentStatus status;

    @BeforeEach
    void setUp() {
        var clock = new GymClock(ZoneId.of("America/Lima"), Clock.fixed(NOW, ZoneOffset.UTC), ZoneId::systemDefault);
        var policy = new MaintenanceBlockingPolicy(new MaintenanceBlockingPolicy.Settings(
                20, 30, List.of(new HourRange(6, 9), new HourRange(18, 21)), 3, 7, 30));
        service = new MaintenanceBlockCommandServiceImpl(blocks, policy, gym, analytics,
                new BlockEquipmentGateway(gym, tickets, guard), guard, clock, 4);
        status = EquipmentStatus.AVAILABLE;
        when(gym.findEquipmentSnapshotById(EQUIPMENT)).thenAnswer(i ->
                Optional.of(new EquipmentSnapshot(EQUIPMENT, "Press", null, status, "zone-1")));
        when(gym.resolveGymIdForEquipment(EQUIPMENT)).thenReturn(Optional.of("gym-1"));
        when(gym.resolveBranchIdForEquipment(EQUIPMENT)).thenReturn(Optional.of("branch-1"));
        demandWithFewSessions();
    }

    private void demandWithFewSessions() {
        when(analytics.fetchDemand("gym-1", "branch-1", 4)).thenReturn(new DemandSnapshot(List.of(), 5, 6, 22));
    }

    private static ScheduleMaintenanceBlock block(int day, int hour, int endHour) {
        return new ScheduleMaintenanceBlock(EQUIPMENT, 7L, LocalDateTime.of(2026, 12, day, hour, 0),
                LocalDateTime.of(2026, 12, day, endHour, 0), "oil");
    }

    private BlockScheduleFailure failureOf(Result<MaintenanceBlock, BlockScheduleFailure> result) {
        return assertInstanceOf(Result.Failure.class, result) instanceof Result.Failure<?, ?> f
                ? (BlockScheduleFailure) f.error() : null;
    }

    private String errorCodeOf(Result<MaintenanceBlock, BlockScheduleFailure> result) {
        return ((BlockScheduleFailure.Rejected) failureOf(result)).error().code();
    }

    @Test
    void aValleyIntervalIsStoredAsInstantsOfTheGymClock() {
        var result = service.handle(block(8, 10, 11));

        var saved = assertInstanceOf(Result.Success.class, result);
        var stored = (MaintenanceBlock) saved.value();
        assertEquals(Instant.parse("2026-12-08T15:00:00Z"), stored.getStartsAt());
        assertEquals(Instant.parse("2026-12-08T16:00:00Z"), stored.getEndsAt());
        assertEquals(MaintenanceBlockStatus.SCHEDULED, stored.getStatus());
        assertEquals(7L, stored.getScheduledByAdminUserId());
        assertEquals(1, blocks.findAllOpen().size());
    }

    @Test
    void anIntervalEndingBeforeItStartsIsAValidationError() {
        var result = service.handle(block(8, 11, 10));

        assertEquals("VALIDATION_ERROR", errorCodeOf(result));
    }

    @Test
    void anIntervalInThePastIsAValidationError() {
        var result = service.handle(new ScheduleMaintenanceBlock(EQUIPMENT, 7L,
                LocalDateTime.of(2026, 12, 7, 4, 0), LocalDateTime.of(2026, 12, 7, 4, 30), null));

        assertEquals("VALIDATION_ERROR", errorCodeOf(result));
    }

    @Test
    void anIntervalOutsideTheOpeningHoursIsAValidationError() {
        assertEquals("VALIDATION_ERROR", errorCodeOf(service.handle(block(8, 21, 23))));
        assertEquals("VALIDATION_ERROR", errorCodeOf(service.handle(
                new ScheduleMaintenanceBlock(EQUIPMENT, 7L, LocalDateTime.of(2026, 12, 8, 21, 0),
                        LocalDateTime.of(2026, 12, 9, 7, 0), null))));
    }

    @Test
    void anUnknownEquipmentIsNotFound() {
        when(gym.findEquipmentSnapshotById(EQUIPMENT)).thenReturn(Optional.empty());

        assertEquals("EQUIPMENT_NOT_FOUND", errorCodeOf(service.handle(block(8, 10, 11))));
    }

    @Test
    void aDecommissionedEquipmentCannotBeBlocked() {
        status = EquipmentStatus.DECOMMISSIONED;

        assertEquals("BUSINESS_RULE_VIOLATION", errorCodeOf(service.handle(block(8, 10, 11))));
    }

    @Test
    void overlappingAnOpenBlockOfTheSameEquipmentIsAConflict() {
        service.handle(block(8, 10, 12));

        assertEquals("MAINTENANCEBLOCK_CONFLICT", errorCodeOf(service.handle(block(8, 11, 13))));
    }

    @Test
    void touchingBlocksDoNotOverlap() {
        service.handle(block(8, 10, 12));

        assertTrue(service.handle(block(8, 12, 13)).isSuccess());
    }

    @Test
    void aCancelledBlockNoLongerBlocksItsSlot() {
        var first = (MaintenanceBlock) ((Result.Success<?, ?>) service.handle(block(8, 10, 12))).value();
        service.handle(new CancelMaintenanceBlock(first.getBlockId().uuid()));

        assertTrue(service.handle(block(8, 10, 12)).isSuccess());
    }

    @Test
    void aPeakIntervalIsRefusedWithTheFallbackSourceAndAlternativesOnTheSameDay() {
        var result = service.handle(block(8, 18, 19));

        var peak = assertInstanceOf(BlockScheduleFailure.PeakHoursTouched.class, failureOf(result));
        assertEquals(DemandSource.FALLBACK, peak.demandSource());
        assertEquals(List.of(new com.spottrack.platform.maintenance.domain.model.valueobjects.PeakHours.Slot(DayOfWeek.TUESDAY, 18)),
                peak.peakSlots());
        assertEquals(3, peak.alternatives().size());
        assertEquals(LocalDateTime.of(2026, 12, 8, 9, 0), peak.alternatives().get(0).start());
        assertEquals(60, peak.alternatives().get(0).duration().toMinutes());
        assertTrue(blocks.findAllOpen().isEmpty());
    }

    @Test
    void historyDecidesWhenThereAreEnoughSessions() {
        var slots = new ArrayList<DemandSnapshot.Slot>();
        for (var d : DayOfWeek.values()) {
            for (var h = 6; h < 22; h++) slots.add(new DemandSnapshot.Slot(d, h, d == DayOfWeek.TUESDAY && h == 10 ? 80 : 0));
        }
        when(analytics.fetchDemand("gym-1", "branch-1", 4)).thenReturn(new DemandSnapshot(slots, 400, 6, 22));

        var evening = service.handle(block(8, 18, 19));
        var busyMorning = service.handle(block(8, 10, 11));

        assertTrue(evening.isSuccess(), "18h is no longer peak: the branch's history says 10h is");
        var peak = assertInstanceOf(BlockScheduleFailure.PeakHoursTouched.class, failureOf(busyMorning));
        assertEquals(DemandSource.HISTORY, peak.demandSource());
    }

    @Test
    void alternativesSkipWhatAnotherBlockAlreadyTakes() {
        service.handle(block(8, 9, 12));

        var peak = assertInstanceOf(BlockScheduleFailure.PeakHoursTouched.class,
                failureOf(service.handle(block(8, 18, 19))));

        assertEquals(LocalDateTime.of(2026, 12, 8, 12, 0), peak.alternatives().get(0).start());
    }

    @Test
    void aBranchlessEquipmentFallsBackToTheWholeGym() {
        when(gym.resolveBranchIdForEquipment(EQUIPMENT)).thenReturn(Optional.empty());
        when(analytics.fetchDemand("gym-1", null, 4)).thenReturn(new DemandSnapshot(List.of(), 0, 6, 22));

        assertTrue(service.handle(block(8, 10, 11)).isSuccess());
    }

    @Test
    void cancellingAScheduledBlockDoesNotTouchTheEquipment() {
        var saved = (MaintenanceBlock) ((Result.Success<?, ?>) service.handle(block(8, 10, 11))).value();

        var result = service.handle(new CancelMaintenanceBlock(saved.getBlockId().uuid()));

        assertEquals(MaintenanceBlockStatus.CANCELLED, ((Result.Success<MaintenanceBlock, ?>) result).value().getStatus());
        verify(gym, never()).updateEquipmentStatus(any(), any());
    }

    @Test
    void cancellingAnActiveOwningBlockReleasesTheEquipmentLikeItsEndWould() {
        var active = blocks.save(new MaintenanceBlock(EQUIPMENT, 7L, null, NOW, NOW.plusSeconds(3600)));
        active.activate(true);
        blocks.save(active);
        status = EquipmentStatus.MAINTENANCE;

        var result = service.handle(new CancelMaintenanceBlock(active.getBlockId().uuid()));

        assertTrue(result.isSuccess());
        verify(gym).updateEquipmentStatus(EQUIPMENT, EquipmentStatus.AVAILABLE);
    }

    @Test
    void cancellingAnActiveBlockThatDoesNotOwnTheUnavailabilityLeavesTheEquipmentAlone() {
        var active = blocks.save(new MaintenanceBlock(EQUIPMENT, 7L, null, NOW, NOW.plusSeconds(3600)));
        active.activate(false);
        blocks.save(active);
        status = EquipmentStatus.MAINTENANCE;

        service.handle(new CancelMaintenanceBlock(active.getBlockId().uuid()));

        verify(gym, never()).updateEquipmentStatus(any(), any());
    }

    @Test
    void cancellingAnActiveBlockWithAnOpenTicketLeavesTheEquipmentAlone() {
        var active = blocks.save(new MaintenanceBlock(EQUIPMENT, 7L, null, NOW, NOW.plusSeconds(3600)));
        active.activate(true);
        blocks.save(active);
        status = EquipmentStatus.MAINTENANCE;
        when(tickets.hasOpenTicketForEquipment(EQUIPMENT)).thenReturn(true);

        service.handle(new CancelMaintenanceBlock(active.getBlockId().uuid()));

        verify(gym, never()).updateEquipmentStatus(any(), any());
    }

    @Test
    void anEndedOrCancelledBlockCannotBeCancelledAgain() {
        var saved = (MaintenanceBlock) ((Result.Success<?, ?>) service.handle(block(8, 10, 11))).value();
        service.handle(new CancelMaintenanceBlock(saved.getBlockId().uuid()));

        var again = service.handle(new CancelMaintenanceBlock(saved.getBlockId().uuid()));

        assertEquals("MAINTENANCEBLOCK_CONFLICT", ((Result.Failure<?, com.spottrack.platform.shared.application.result.ApplicationError>) again).error().code());
    }

    @Test
    void cancellingAnUnknownBlockIsNotFound() {
        var result = service.handle(new CancelMaintenanceBlock("nope"));

        assertEquals("MAINTENANCEBLOCK_NOT_FOUND", ((Result.Failure<?, com.spottrack.platform.shared.application.result.ApplicationError>) result).error().code());
    }
}
