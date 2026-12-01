package com.spottrack.platform.analytics.interfaces.rest.transform;

import com.spottrack.platform.analytics.domain.model.aggregates.ROIProjection;
import com.spottrack.platform.analytics.interfaces.rest.resources.ROIProjectionResource;

public class ROIProjectionResourceFromEntityAssembler {
    public static ROIProjectionResource toResourceFromEntity(ROIProjection entity) {
        return toResourceFromEntity(entity, 130.0);
    }

    public static ROIProjectionResource toResourceFromEntity(ROIProjection entity, double defaultThresholdHours) {
        return new ROIProjectionResource(
                entity.getId(),
                entity.getRoiProjectionId() != null ? entity.getRoiProjectionId().value() : null,
                entity.getRequestedDowntimeCost(),
                entity.getRequestedEarnings(),
                entity.getRoiIndex(),
                entity.getDemandStatus(),
                entity.getEquipmentId(),
                entity.getGymId(),
                entity.getEstimatedCost(),
                entity.getPaybackMonths(),
                entity.getLowDemandThresholdHours() != null ? entity.getLowDemandThresholdHours() : defaultThresholdHours
        );
    }
}
