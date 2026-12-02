package com.spottrack.platform.gym.domain.model.aggregates;

import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import com.spottrack.platform.gym.domain.model.valueobjects.ManufacturerId;
import com.spottrack.platform.gym.domain.model.valueobjects.ZoneId;
import com.spottrack.platform.shared.domain.model.valueobjects.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EquipmentUpdateDetailsTest {

    private Equipment equipment(EquipmentStatus status) {
        return new Equipment(status, "Treadmil 1", "X1", new ManufacturerId("Life Fitnes"),
                new BigDecimal("1000"), "USD", new ZoneId("zone-a"));
    }

    @Test
    void updatesEveryDescriptiveField() {
        var equipment = equipment(EquipmentStatus.AVAILABLE);

        equipment.updateDetails("  Treadmill 01 ", " Integrity SL ", new ManufacturerId("Life Fitness"),
                new ZoneId("zone-b"), new Money(new BigDecimal("1250.50"), "PEN"));

        assertEquals("Treadmill 01", equipment.getEquipmentName());
        assertEquals("Integrity SL", equipment.getModel());
        assertEquals("Life Fitness", equipment.getManufacturerId().uuid());
        assertEquals("zone-b", equipment.getZoneId().uuid());
        assertEquals(new Money(new BigDecimal("1250.50"), "PEN"), equipment.getPurchasePrice());
        assertEquals(EquipmentStatus.AVAILABLE, equipment.getStatus());
    }

    @Test
    void rejectsChangesOnDecommissionedEquipment() {
        var equipment = equipment(EquipmentStatus.DECOMMISSIONED);

        var error = assertThrows(IllegalStateException.class, () ->
                equipment.updateDetails("Treadmill 01", "Integrity SL", new ManufacturerId("Life Fitness"),
                        new ZoneId("zone-b"), new Money(BigDecimal.TEN, "USD")));

        assertEquals("gym.error.equipment.decommissionedIsTerminal", error.getMessage());
        assertEquals("Treadmil 1", equipment.getEquipmentName());
    }
}
