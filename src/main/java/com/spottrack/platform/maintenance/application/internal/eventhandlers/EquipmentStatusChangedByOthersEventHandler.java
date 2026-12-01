package com.spottrack.platform.maintenance.application.internal.eventhandlers;

import com.spottrack.platform.gym.interfaces.events.EquipmentStatusUpdatedIntegrationEvent;
import com.spottrack.platform.maintenance.application.internal.blocking.BlockTransitionGuard;
import com.spottrack.platform.maintenance.domain.repositories.MaintenanceBlockRepository;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * An ACTIVE block that put the equipment into MAINTENANCE owns that unavailability, which is what lets it give
 * the equipment back when it ends. Any status update the block did not make itself (an admin, a ticket, a
 * reservation...) takes that ownership away, <em>including an update to the status it already had</em>: the gym
 * publishes an event for every {@code updateStatus} call, with the previous status, so an admin setting
 * MAINTENANCE on equipment the block already holds in MAINTENANCE is detected here even though the status itself
 * did not change.
 *
 * <p>It uses only the event and one atomic UPDATE, so it needs no lock and cannot deadlock with the reconciler.</p>
 */
@Component
public class EquipmentStatusChangedByOthersEventHandler {

    private final MaintenanceBlockRepository blockRepository;
    private final BlockTransitionGuard guard;

    public EquipmentStatusChangedByOthersEventHandler(MaintenanceBlockRepository blockRepository,
                                                      BlockTransitionGuard guard) {
        this.blockRepository = blockRepository;
        this.guard = guard;
    }

    @EventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void on(EquipmentStatusUpdatedIntegrationEvent event) {
        if (guard.isBlockTransition()) return;
        blockRepository.revokeOwnershipOfActiveBlocks(event.equipmentId());
    }
}
