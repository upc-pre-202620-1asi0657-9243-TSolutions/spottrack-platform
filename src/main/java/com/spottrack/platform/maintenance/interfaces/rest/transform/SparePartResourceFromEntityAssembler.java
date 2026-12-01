package com.spottrack.platform.maintenance.interfaces.rest.transform;

import com.spottrack.platform.maintenance.domain.model.aggregates.SparePart;
import com.spottrack.platform.maintenance.domain.model.entities.SparePartMovement;
import com.spottrack.platform.maintenance.interfaces.rest.resources.SparePartMovementResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.SparePartResource;

public class SparePartResourceFromEntityAssembler {

    public static SparePartResource toResourceFromEntity(SparePart part) {
        return new SparePartResource(part.getSparePartId().uuid(), part.getBranchId(), part.getName(),
                part.getQuantityOnHand(), part.getMinimumLevel(), part.isLowStock());
    }

    public static SparePartMovementResource toResourceFromMovement(SparePartMovement movement) {
        return new SparePartMovementResource(movement.getMovementId(), movement.getSparePartId(),
                movement.getType().name(), movement.getQuantity(), movement.getQuantityAfter(), movement.getTicketId(),
                movement.getPerformedByUserId(), movement.getReason(), movement.getOccurredAt());
    }
}
