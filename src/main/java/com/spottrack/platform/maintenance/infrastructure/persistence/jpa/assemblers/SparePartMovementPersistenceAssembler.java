package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.assemblers;

import com.spottrack.platform.maintenance.domain.model.entities.SparePartMovement;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities.SparePartMovementPersistenceEntity;

public class SparePartMovementPersistenceAssembler {

    public static SparePartMovement toDomainFromPersistence(SparePartMovementPersistenceEntity entity) {
        return new SparePartMovement(entity.getMovementId(), entity.getSparePartId(), entity.getType(),
                entity.getQuantity(), entity.getQuantityAfter(), entity.getTicketId(), entity.getPerformedByUserId(),
                entity.getReason(), entity.getOccurredAt());
    }

    public static SparePartMovementPersistenceEntity toPersistenceFromDomain(SparePartMovement movement) {
        var entity = new SparePartMovementPersistenceEntity();
        entity.setMovementId(movement.getMovementId());
        entity.setSparePartId(movement.getSparePartId());
        entity.setType(movement.getType());
        entity.setQuantity(movement.getQuantity());
        entity.setQuantityAfter(movement.getQuantityAfter());
        entity.setTicketId(movement.getTicketId());
        entity.setPerformedByUserId(movement.getPerformedByUserId());
        entity.setReason(movement.getReason());
        entity.setOccurredAt(movement.getOccurredAt());
        return entity;
    }
}
