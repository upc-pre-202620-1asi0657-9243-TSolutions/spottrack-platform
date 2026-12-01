package com.spottrack.platform.maintenance.application.internal.eventhandlers;

import com.spottrack.platform.gym.interfaces.events.EquipmentStatusUpdatedIntegrationEvent;
import com.spottrack.platform.maintenance.application.internal.blocking.BlockTransitionGuard;
import com.spottrack.platform.maintenance.application.internal.blocking.InMemoryMaintenanceBlockRepository;
import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EquipmentStatusChangedByOthersEventHandlerTest {

    private final InMemoryMaintenanceBlockRepository blocks = new InMemoryMaintenanceBlockRepository();
    private final BlockTransitionGuard guard = new BlockTransitionGuard();
    private final EquipmentStatusChangedByOthersEventHandler handler =
            new EquipmentStatusChangedByOthersEventHandler(blocks, guard);

    private MaintenanceBlock activeOwning(String equipmentId) {
        var block = new MaintenanceBlock(equipmentId, 1L, null, Instant.parse("2026-12-08T15:00:00Z"),
                Instant.parse("2026-12-08T16:00:00Z"));
        block.activate(true);
        return blocks.save(block);
    }

    private boolean owns(MaintenanceBlock block) {
        return blocks.findById(block.getBlockId()).orElseThrow().isCausedUnavailability();
    }

    @Test
    void anOutsideChangeToTheSameMaintenanceStatusTheBlockAlreadyHoldsStillRevokesOwnership() {
        var block = activeOwning("eq-1");

        handler.on(new EquipmentStatusUpdatedIntegrationEvent("eq-1", EquipmentStatus.MAINTENANCE, EquipmentStatus.MAINTENANCE));

        assertFalse(owns(block));
    }

    @Test
    void anyOtherOutsideStatusChangeRevokesOwnershipToo() {
        var block = activeOwning("eq-1");

        handler.on(new EquipmentStatusUpdatedIntegrationEvent("eq-1", EquipmentStatus.AVAILABLE, EquipmentStatus.MAINTENANCE));

        assertFalse(owns(block));
    }

    @Test
    void theBlocksOwnChangeIsIgnored() {
        var block = activeOwning("eq-1");

        guard.runAsBlock(() -> handler.on(
                new EquipmentStatusUpdatedIntegrationEvent("eq-1", EquipmentStatus.MAINTENANCE, EquipmentStatus.AVAILABLE)));

        assertTrue(owns(block));
    }

    @Test
    void otherEquipmentIsNotAffected() {
        var block = activeOwning("eq-1");

        handler.on(new EquipmentStatusUpdatedIntegrationEvent("eq-2", EquipmentStatus.MAINTENANCE, EquipmentStatus.AVAILABLE));

        assertTrue(owns(block));
    }

    @Test
    void aScheduledBlockHasNothingToRevoke() {
        var scheduled = blocks.save(new MaintenanceBlock("eq-1", 1L, null, Instant.parse("2026-12-08T15:00:00Z"),
                Instant.parse("2026-12-08T16:00:00Z")));

        handler.on(new EquipmentStatusUpdatedIntegrationEvent("eq-1", EquipmentStatus.OCCUPIED, EquipmentStatus.AVAILABLE));

        assertFalse(owns(scheduled));
    }
}
