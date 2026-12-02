package com.spottrack.platform.gym.interfaces.acl;

import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import com.spottrack.platform.shared.domain.model.valueobjects.Money;
import com.spottrack.platform.shared.domain.model.valueobjects.MuscleGroup;

/**
 * Read-only view of a piece of equipment for other bounded contexts, so they do not
 * depend on the gym's Equipment aggregate.
 *
 * @param equipmentId   the equipment UUID
 * @param equipmentName display name
 * @param model         model reference, may be null
 * @param status        current status
 * @param zoneId        UUID of the zone it is placed in, null if not placed
 * @param muscleGroup   target muscle group, may be null
 * @param purchasePrice what the gym paid for it, null when it was registered without a price
 */
public record EquipmentSnapshot(
        String equipmentId,
        String equipmentName,
        String model,
        EquipmentStatus status,
        String zoneId,
        MuscleGroup muscleGroup,
        Money purchasePrice) {

    public EquipmentSnapshot(String equipmentId, String equipmentName, String model, EquipmentStatus status,
                             String zoneId, MuscleGroup muscleGroup) {
        this(equipmentId, equipmentName, model, status, zoneId, muscleGroup, null);
    }

    public EquipmentSnapshot(String equipmentId, String equipmentName, String model, EquipmentStatus status, String zoneId) {
        this(equipmentId, equipmentName, model, status, zoneId, null, null);
    }
}
