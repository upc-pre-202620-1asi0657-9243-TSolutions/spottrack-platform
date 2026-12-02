package com.spottrack.platform.gym.interfaces.rest.transform;

import com.spottrack.platform.gym.domain.model.commands.UpdateEquipmentDetails;
import com.spottrack.platform.gym.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.gym.domain.model.valueobjects.ManufacturerId;
import com.spottrack.platform.gym.domain.model.valueobjects.ZoneId;
import com.spottrack.platform.gym.interfaces.rest.resources.UpdateEquipmentDetailsResource;
import com.spottrack.platform.shared.domain.model.valueobjects.Money;

public class UpdateEquipmentDetailsCommandFromResourceAssembler {
    public static UpdateEquipmentDetails toCommandFromResource(String equipmentId, UpdateEquipmentDetailsResource resource) {
        return new UpdateEquipmentDetails(
                new EquipmentId(equipmentId),
                resource.equipmentName(),
                resource.model(),
                new ManufacturerId(resource.manufacturerId()),
                new ZoneId(resource.zoneId()),
                new Money(resource.purchaseAmount(), resource.purchaseCurrency())
        );
    }
}
