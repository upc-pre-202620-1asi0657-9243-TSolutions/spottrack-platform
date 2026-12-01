package com.spottrack.platform.maintenance.application.internal.blocking;

import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockStatus;
import com.spottrack.platform.maintenance.domain.repositories.MaintenanceBlockRepository;
import com.spottrack.platform.shared.application.time.GymClock;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Keeps the equipment consistent with the blocks: runs at startup and then every poll interval.
 *
 * <p>Because it looks at the clock rather than at events, a block whose window passed while the backend was off
 * is closed correctly on the next run: a SCHEDULED one expires without ever touching the equipment, an ACTIVE one
 * is completed under the usual release rules.</p>
 */
@Component
public class MaintenanceBlockReconciler {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceBlockReconciler.class);

    private final MaintenanceBlockRepository blockRepository;
    private final BlockEquipmentGateway equipment;
    private final BlockTransitionGuard guard;
    private final GymClock clock;

    public MaintenanceBlockReconciler(MaintenanceBlockRepository blockRepository, BlockEquipmentGateway equipment,
                                      BlockTransitionGuard guard, GymClock clock) {
        this.blockRepository = blockRepository;
        this.equipment = equipment;
        this.guard = guard;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        reconcileSafely();
    }

    @Scheduled(fixedDelayString = "${spottrack.maintenance.blocking.poll-millis:30000}",
            initialDelayString = "${spottrack.maintenance.blocking.poll-millis:30000}")
    public void onSchedule() {
        reconcileSafely();
    }

    private void reconcileSafely() {
        try {
            reconcileAt(clock.now());
        } catch (RuntimeException e) {
            log.warn("Maintenance block reconciliation failed: {}", e.getMessage(), e);
        }
    }

    public void reconcileAt(Instant now) {
        for (var open : blockRepository.findAllOpen()) {
            try {
                guard.withLock(() -> {
                    reconcileOne(open.getBlockId(), now);
                    return null;
                });
            } catch (RuntimeException e) {
                log.warn("Could not reconcile maintenance block {}: {}", open.getBlockId().uuid(), e.getMessage(), e);
            }
        }
    }

    private void reconcileOne(MaintenanceBlockId id, Instant now) {
        // Re-read under the lock: a cancel or an ownership change may have landed since the list was loaded.
        var block = blockRepository.findById(id).orElse(null);
        if (block == null || !block.getStatus().isOpen()) return;
        if (block.getStatus() == MaintenanceBlockStatus.SCHEDULED) {
            reconcileScheduled(block, now);
        } else {
            reconcileActive(block, now);
        }
    }

    private void reconcileScheduled(MaintenanceBlock block, Instant now) {
        if (block.hasEndedAt(now)) {
            block.expire();
            blockRepository.save(block);
            return;
        }
        if (!block.isCurrentAt(now)) return;

        var status = statusOf(block);
        if (status == null || status == EquipmentStatus.DECOMMISSIONED) {
            block.expire();
            blockRepository.save(block);
        } else if (status == EquipmentStatus.OCCUPIED || status == EquipmentStatus.RESERVED) {
            // Not blocked until it is free; stays SCHEDULED and is retried every run until the window ends.
        } else if (status == EquipmentStatus.MAINTENANCE || status == EquipmentStatus.OUT_OF_SERVICE) {
            block.activate(false);
            blockRepository.save(block);
        } else if (equipment.hasOpenTicket(block.getEquipmentId())) {
            block.activate(false);
            blockRepository.save(block);
        } else {
            block.activate(true);
            blockRepository.save(block);
            equipment.putUnderMaintenance(block.getEquipmentId());
        }
    }

    private void reconcileActive(MaintenanceBlock block, Instant now) {
        if (block.hasEndedAt(now)) {
            equipment.releaseIfStillOurs(block.getEquipmentId(), block.isCausedUnavailability());
            block.complete();
            blockRepository.save(block);
            return;
        }

        var status = statusOf(block);
        if (status == null || status == EquipmentStatus.DECOMMISSIONED) {
            block.revokeOwnership();
            block.complete();
            blockRepository.save(block);
        } else if ((status == EquipmentStatus.AVAILABLE || status == EquipmentStatus.ACTIVE)
                && !equipment.hasOpenTicket(block.getEquipmentId())) {
            // Somebody gave the equipment back (or a ticket resolved) while the window is still current: block again.
            block.tookEquipment();
            blockRepository.save(block);
            equipment.putUnderMaintenance(block.getEquipmentId());
        }
    }

    private EquipmentStatus statusOf(MaintenanceBlock block) {
        return equipment.snapshotOf(block.getEquipmentId()).map(EquipmentSnapshot::status).orElse(null);
    }
}
