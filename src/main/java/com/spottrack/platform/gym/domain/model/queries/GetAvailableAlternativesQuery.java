package com.spottrack.platform.gym.domain.model.queries;

import com.spottrack.platform.shared.domain.model.valueobjects.MuscleGroup;

public record GetAvailableAlternativesQuery(
        String equipmentName,
        String excludeEquipmentId,
        MuscleGroup muscleGroup,
        String gymId
) {
    public GetAvailableAlternativesQuery(String equipmentName, String excludeEquipmentId) {
        this(equipmentName, excludeEquipmentId, null, null);
    }
}
