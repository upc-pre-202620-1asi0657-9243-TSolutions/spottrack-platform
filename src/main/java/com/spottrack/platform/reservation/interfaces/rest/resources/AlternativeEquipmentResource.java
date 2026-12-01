package com.spottrack.platform.reservation.interfaces.rest.resources;

import com.spottrack.platform.shared.domain.model.valueobjects.MuscleGroup;

public record AlternativeEquipmentResource(
        String equipmentId,
        String equipmentName,
        String model,
        MuscleGroup muscleGroup,
        String zoneId
) {
    public AlternativeEquipmentResource(String equipmentId, String equipmentName, String model) {
        this(equipmentId, equipmentName, model, null, null);
    }
}
