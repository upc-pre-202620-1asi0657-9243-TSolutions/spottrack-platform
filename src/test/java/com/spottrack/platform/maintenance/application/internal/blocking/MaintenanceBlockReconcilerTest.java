package com.spottrack.platform.maintenance.application.internal.blocking;

import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockStatus;
import com.spottrack.platform.maintenance.domain.repositories.TechnicalTicketRepository;
import com.spottrack.platform.shared.application.time.GymClock;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MaintenanceBlockReconcilerTest {

    private static final String EQUIPMENT = "eq-1";
    private static final Instant START = Instant.parse("2026-12-08T15:00:00Z");
    private static final Instant END = Instant.parse("2026-12-08T16:00:00Z");

    private final InMemoryMaintenanceBlockRepository blocks = new InMemoryMaintenanceBlockRepository();
    private final GymContextFacade gym = mock(GymContextFacade.class);
    private final TechnicalTicketRepository tickets = mock(TechnicalTicketRepository.class);
    private final BlockTransitionGuard guard = new BlockTransitionGuard();
    private MaintenanceBlockReconciler reconciler;
    private EquipmentStatus status;

    @BeforeEach
    void setUp() {
        var clock = new GymClock(ZoneId.of("America/Lima"), Clock.fixed(START, ZoneOffset.UTC), ZoneId::systemDefault);
        reconciler = new MaintenanceBlockReconciler(blocks, new BlockEquipmentGateway(gym, tickets, guard), guard, clock);
        status = EquipmentStatus.AVAILABLE;
        when(gym.findEquipmentSnapshotById(EQUIPMENT)).thenAnswer(i ->
                Optional.of(new EquipmentSnapshot(EQUIPMENT, "Press", null, status, "zone-1")));
    }

    private MaintenanceBlock scheduled() {
        return blocks.save(new MaintenanceBlock(EQUIPMENT, 1L, "oil", START, END));
    }

    private MaintenanceBlock active(boolean owning) {
        var block = scheduled();
        block.activate(owning);
        return blocks.save(block);
    }

    private MaintenanceBlock reload(MaintenanceBlock block) {
        return blocks.findById(block.getBlockId()).orElseThrow();
    }

    @Test
    void aWindowThatHasNotStartedChangesNothing() {
        var block = scheduled();

        reconciler.reconcileAt(START.minusSeconds(1));

        assertEquals(MaintenanceBlockStatus.SCHEDULED, reload(block).getStatus());
        verify(gym, never()).updateEquipmentStatus(any(), any());
    }

    @Test
    void whenTheWindowStartsAnAvailableMachineIsBlockedAndTheBlockOwnsIt() {
        var block = scheduled();

        reconciler.reconcileAt(START);

        assertEquals(MaintenanceBlockStatus.ACTIVE, reload(block).getStatus());
        assertTrue(reload(block).isCausedUnavailability());
        verify(gym).updateEquipmentStatus(EQUIPMENT, EquipmentStatus.MAINTENANCE);
    }

    @Test
    void theBlocksOwnStatusChangeIsMarkedSoItIsNotMistakenForAnOutsideChange() {
        var seen = new boolean[1];
        org.mockito.Mockito.doAnswer(i -> { seen[0] = guard.isBlockTransition(); return null; })
                .when(gym).updateEquipmentStatus(EQUIPMENT, EquipmentStatus.MAINTENANCE);
        scheduled();

        reconciler.reconcileAt(START);

        assertTrue(seen[0]);
        assertFalse(guard.isBlockTransition());
    }

    @Test
    void anOccupiedMachineIsNotBlockedUntilItIsFree() {
        var block = scheduled();
        status = EquipmentStatus.OCCUPIED;

        reconciler.reconcileAt(START.plusSeconds(60));
        assertEquals(MaintenanceBlockStatus.SCHEDULED, reload(block).getStatus());
        verify(gym, never()).updateEquipmentStatus(any(), any());

        status = EquipmentStatus.AVAILABLE;
        reconciler.reconcileAt(START.plusSeconds(600));
        assertEquals(MaintenanceBlockStatus.ACTIVE, reload(block).getStatus());
        verify(gym).updateEquipmentStatus(EQUIPMENT, EquipmentStatus.MAINTENANCE);
    }

    @Test
    void aReservedMachineWaitsAndTheBlockExpiresIfItIsNeverFreed() {
        var block = scheduled();
        status = EquipmentStatus.RESERVED;

        reconciler.reconcileAt(START.plusSeconds(60));
        assertEquals(MaintenanceBlockStatus.SCHEDULED, reload(block).getStatus());

        reconciler.reconcileAt(END);
        assertEquals(MaintenanceBlockStatus.EXPIRED, reload(block).getStatus());
        verify(gym, never()).updateEquipmentStatus(any(), any());
    }

    @Test
    void aMachineAlreadyInMaintenanceIsHeldButNotOwned() {
        var block = scheduled();
        status = EquipmentStatus.MAINTENANCE;

        reconciler.reconcileAt(START);

        assertEquals(MaintenanceBlockStatus.ACTIVE, reload(block).getStatus());
        assertFalse(reload(block).isCausedUnavailability());
        verify(gym, never()).updateEquipmentStatus(any(), any());
    }

    @Test
    void anOutOfServiceMachineIsNeverTouched() {
        var block = scheduled();
        status = EquipmentStatus.OUT_OF_SERVICE;

        reconciler.reconcileAt(START);
        reconciler.reconcileAt(END.minusSeconds(1));
        reconciler.reconcileAt(END);

        assertEquals(MaintenanceBlockStatus.COMPLETED, reload(block).getStatus());
        assertFalse(reload(block).isCausedUnavailability());
        verify(gym, never()).updateEquipmentStatus(any(), any());
    }

    @Test
    void anOpenTicketOwnsTheStatusSoTheBlockOnlyHoldsTheWindow() {
        var block = scheduled();
        when(tickets.hasOpenTicketForEquipment(EQUIPMENT)).thenReturn(true);

        reconciler.reconcileAt(START);

        assertEquals(MaintenanceBlockStatus.ACTIVE, reload(block).getStatus());
        assertFalse(reload(block).isCausedUnavailability());
        verify(gym, never()).updateEquipmentStatus(any(), any());
    }

    @Test
    void afterTheTicketResolvesAnActiveBlockBlocksAgainWhileTheWindowIsCurrent() {
        var block = active(false);
        when(tickets.hasOpenTicketForEquipment(EQUIPMENT)).thenReturn(true);
        reconciler.reconcileAt(START.plusSeconds(60));
        verify(gym, never()).updateEquipmentStatus(any(), any());

        when(tickets.hasOpenTicketForEquipment(EQUIPMENT)).thenReturn(false);
        status = EquipmentStatus.AVAILABLE;
        reconciler.reconcileAt(START.plusSeconds(120));

        verify(gym).updateEquipmentStatus(EQUIPMENT, EquipmentStatus.MAINTENANCE);
        assertTrue(reload(block).isCausedUnavailability());
    }

    @Test
    void aManualChangeToAvailableIsBlockedAgainOnTheNextRun() {
        var block = active(true);
        block.revokeOwnership();
        blocks.save(block);
        status = EquipmentStatus.AVAILABLE;

        reconciler.reconcileAt(START.plusSeconds(60));

        verify(gym).updateEquipmentStatus(EQUIPMENT, EquipmentStatus.MAINTENANCE);
        assertTrue(reload(block).isCausedUnavailability());
    }

    @Test
    void whenTheOwningBlockEndsTheMachineIsGivenBack() {
        var block = active(true);
        status = EquipmentStatus.MAINTENANCE;

        reconciler.reconcileAt(END);

        verify(gym).updateEquipmentStatus(EQUIPMENT, EquipmentStatus.AVAILABLE);
        assertEquals(MaintenanceBlockStatus.COMPLETED, reload(block).getStatus());
    }

    @Test
    void anActiveBlockWhoseWindowPassedWhileTheBackendWasOffIsClosedAndReleasedOnStartup() {
        var block = active(true);
        status = EquipmentStatus.MAINTENANCE;

        reconciler.reconcileAt(END.plusSeconds(3600 * 5));

        verify(gym).updateEquipmentStatus(EQUIPMENT, EquipmentStatus.AVAILABLE);
        assertEquals(MaintenanceBlockStatus.COMPLETED, reload(block).getStatus());
    }

    @Test
    void aScheduledBlockWhoseWindowPassedWhileTheBackendWasOffNeverActivates() {
        var block = scheduled();

        reconciler.reconcileAt(END.plusSeconds(3600 * 5));

        assertEquals(MaintenanceBlockStatus.EXPIRED, reload(block).getStatus());
        verify(gym, never()).updateEquipmentStatus(any(), any());
    }

    @Test
    void endingDoesNotReleaseWhenTheBlockNoLongerOwnsTheUnavailability() {
        var block = active(false);
        status = EquipmentStatus.MAINTENANCE;

        reconciler.reconcileAt(END);

        verify(gym, never()).updateEquipmentStatus(any(), any());
        assertEquals(MaintenanceBlockStatus.COMPLETED, reload(block).getStatus());
    }

    @Test
    void endingDoesNotReleaseWhileATicketIsOpen() {
        active(true);
        status = EquipmentStatus.MAINTENANCE;
        when(tickets.hasOpenTicketForEquipment(EQUIPMENT)).thenReturn(true);

        reconciler.reconcileAt(END);

        verify(gym, never()).updateEquipmentStatus(any(), any());
    }

    @Test
    void endingDoesNotReleaseAMachineThatIsNoLongerInMaintenance() {
        active(true);
        status = EquipmentStatus.OUT_OF_SERVICE;

        reconciler.reconcileAt(END);

        verify(gym, never()).updateEquipmentStatus(eq(EQUIPMENT), any());
    }

    @Test
    void aDecommissionedMachineExpiresTheBlockWithoutTouchingIt() {
        var block = scheduled();
        status = EquipmentStatus.DECOMMISSIONED;

        reconciler.reconcileAt(START);

        assertEquals(MaintenanceBlockStatus.EXPIRED, reload(block).getStatus());
        verify(gym, never()).updateEquipmentStatus(any(), any());
    }

    @Test
    void oneFailingBlockDoesNotStopTheOthers() {
        var broken = new MaintenanceBlock("eq-broken", 1L, null, START, END);
        blocks.save(broken);
        when(gym.findEquipmentSnapshotById("eq-broken")).thenThrow(new IllegalStateException("boom"));
        var healthy = scheduled();

        reconciler.reconcileAt(START);

        assertEquals(MaintenanceBlockStatus.ACTIVE, reload(healthy).getStatus());
    }
}
