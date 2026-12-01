package com.spottrack.platform.maintenance.domain.model.aggregates;

import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockStatus;
import com.spottrack.platform.shared.domain.model.aggregates.AbstractDomainAggregateRoot;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

/**
 * A preventive maintenance window on one piece of equipment.
 *
 * <p>While the window is current the block keeps the equipment out of service, but only for as long as it is the
 * one that left it that way: {@code causedUnavailability} is true when the block put the equipment into
 * MAINTENANCE and nobody has touched the status since. It is what decides whether finishing or cancelling the
 * block may give the equipment back.</p>
 */
@Getter
public class MaintenanceBlock extends AbstractDomainAggregateRoot<MaintenanceBlock> {

    private MaintenanceBlockId blockId;
    private String equipmentId;
    private Long scheduledByAdminUserId;
    private String reason;
    private Instant startsAt;
    private Instant endsAt;
    private MaintenanceBlockStatus status;
    private boolean causedUnavailability;

    protected MaintenanceBlock() {}

    public MaintenanceBlock(String equipmentId, Long scheduledByAdminUserId, String reason, Instant startsAt, Instant endsAt) {
        if (equipmentId == null || equipmentId.isBlank()) {
            throw new IllegalArgumentException("equipmentId must not be null or blank");
        }
        if (startsAt == null || endsAt == null || !endsAt.isAfter(startsAt)) {
            throw new IllegalArgumentException("The block must end after it starts");
        }
        this.blockId = new MaintenanceBlockId(UUID.randomUUID().toString());
        this.equipmentId = equipmentId;
        this.scheduledByAdminUserId = scheduledByAdminUserId;
        this.reason = reason;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.status = MaintenanceBlockStatus.SCHEDULED;
        this.causedUnavailability = false;
    }

    public MaintenanceBlock(String blockId, String equipmentId, Long scheduledByAdminUserId, String reason,
                            Instant startsAt, Instant endsAt, MaintenanceBlockStatus status, boolean causedUnavailability) {
        this.blockId = new MaintenanceBlockId(blockId);
        this.equipmentId = equipmentId;
        this.scheduledByAdminUserId = scheduledByAdminUserId;
        this.reason = reason;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.status = status;
        this.causedUnavailability = causedUnavailability;
    }

    public boolean isCurrentAt(Instant now) {
        return !now.isBefore(startsAt) && now.isBefore(endsAt);
    }

    public boolean hasEndedAt(Instant now) {
        return !now.isBefore(endsAt);
    }

    /** The window is current: from now on the block is in force, whether or not it could take the equipment. */
    public void activate(boolean tookEquipment) {
        if (status != MaintenanceBlockStatus.SCHEDULED) {
            throw new IllegalStateException("Only a scheduled block can be activated, this one is " + status);
        }
        this.status = MaintenanceBlockStatus.ACTIVE;
        this.causedUnavailability = tookEquipment;
    }

    /** An active block put the equipment into MAINTENANCE (again). */
    public void tookEquipment() {
        requireActive();
        this.causedUnavailability = true;
    }

    /** Somebody else changed the equipment status: the block no longer owns the unavailability. */
    public void revokeOwnership() {
        this.causedUnavailability = false;
    }

    /** The window ended without the block ever being able to start. */
    public void expire() {
        if (status != MaintenanceBlockStatus.SCHEDULED) {
            throw new IllegalStateException("Only a scheduled block can expire, this one is " + status);
        }
        this.status = MaintenanceBlockStatus.EXPIRED;
    }

    public void complete() {
        requireActive();
        this.status = MaintenanceBlockStatus.COMPLETED;
    }

    public void cancel() {
        if (!status.isOpen()) {
            throw new IllegalStateException("The block is already " + status + " and cannot be cancelled");
        }
        this.status = MaintenanceBlockStatus.CANCELLED;
    }

    private void requireActive() {
        if (status != MaintenanceBlockStatus.ACTIVE) {
            throw new IllegalStateException("The block is " + status + ", not ACTIVE");
        }
    }
}
