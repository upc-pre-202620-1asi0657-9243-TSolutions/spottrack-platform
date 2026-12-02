package com.spottrack.platform.gym.domain.model.commands;

import com.spottrack.platform.gym.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.gym.domain.model.valueobjects.ManufacturerId;
import com.spottrack.platform.gym.domain.model.valueobjects.ZoneId;
import com.spottrack.platform.shared.domain.model.valueobjects.Money;

/**
 * Corrects the descriptive data of a registered equipment: name, model,
 * manufacturer, zone and purchase price. Status and maintenance threshold
 * keep their own commands because they carry side effects.
 */
public record UpdateEquipmentDetails(
        EquipmentId equipmentId,
        String equipmentName,
        String model,
        ManufacturerId manufacturerId,
        ZoneId zoneId,
        Money purchasePrice
) {
    public UpdateEquipmentDetails {
        if (equipmentName == null || equipmentName.isBlank()) {
            throw new IllegalArgumentException("equipment.command.updateEquipmentDetails.equipmentName.notBlank");
        }
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("equipment.command.updateEquipmentDetails.model.notBlank");
        }
        if (manufacturerId == null || zoneId == null || purchasePrice == null) {
            throw new IllegalArgumentException("equipment.command.updateEquipmentDetails.required");
        }
    }
}
