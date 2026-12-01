package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.assemblers;

import com.spottrack.platform.maintenance.domain.model.aggregates.SparePart;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities.SparePartPersistenceEntity;

public class SparePartPersistenceAssembler {

    public static SparePart toDomainFromPersistence(SparePartPersistenceEntity entity) {
        return new SparePart(entity.getSparePartId(), entity.getGymId(), entity.getBranchId(), entity.getName(),
                entity.getQuantityOnHand(), entity.getMinimumLevel(), entity.isLowStockAlertRaised());
    }

    public static SparePartPersistenceEntity toPersistenceFromDomain(SparePart sparePart) {
        var entity = new SparePartPersistenceEntity();
        entity.setSparePartId(sparePart.getSparePartId().uuid());
        entity.setGymId(sparePart.getGymId());
        entity.setBranchId(sparePart.getBranchId());
        entity.setName(sparePart.getName());
        entity.setQuantityOnHand(sparePart.getQuantityOnHand());
        entity.setMinimumLevel(sparePart.getMinimumLevel());
        entity.setLowStockAlertRaised(sparePart.isLowStockAlertRaised());
        return entity;
    }
}
