package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.assemblers;

import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities.MaintenanceBlockPersistenceEntity;

public class MaintenanceBlockPersistenceAssembler {

    public static MaintenanceBlock toDomainFromPersistence(MaintenanceBlockPersistenceEntity entity) {
        return new MaintenanceBlock(entity.getBlockId(), entity.getEquipmentId(), entity.getScheduledByAdminUserId(),
                entity.getReason(), entity.getStartsAt(), entity.getEndsAt(), entity.getStatus(),
                entity.isCausedUnavailability());
    }

    public static MaintenanceBlockPersistenceEntity toPersistenceFromDomain(MaintenanceBlock block) {
        var entity = new MaintenanceBlockPersistenceEntity();
        entity.setBlockId(block.getBlockId().uuid());
        entity.setEquipmentId(block.getEquipmentId());
        entity.setScheduledByAdminUserId(block.getScheduledByAdminUserId());
        entity.setReason(block.getReason());
        entity.setStartsAt(block.getStartsAt());
        entity.setEndsAt(block.getEndsAt());
        entity.setStatus(block.getStatus());
        entity.setCausedUnavailability(block.isCausedUnavailability());
        return entity;
    }
}
