package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.assemblers;

import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaintenanceBlockPersistenceAssemblerTest {

    @Test
    void anActiveOwningBlockSurvivesTheRoundTripWithItsInstants() {
        var start = Instant.parse("2026-12-08T04:30:00Z");
        var end = Instant.parse("2026-12-08T06:00:00Z");
        var block = new MaintenanceBlock("eq-1", 7L, "Cambio de cable", start, end);
        block.activate(true);

        var back = MaintenanceBlockPersistenceAssembler.toDomainFromPersistence(
                MaintenanceBlockPersistenceAssembler.toPersistenceFromDomain(block));

        assertEquals(block.getBlockId(), back.getBlockId());
        assertEquals("eq-1", back.getEquipmentId());
        assertEquals(7L, back.getScheduledByAdminUserId());
        assertEquals("Cambio de cable", back.getReason());
        assertEquals(start, back.getStartsAt());
        assertEquals(end, back.getEndsAt());
        assertEquals(MaintenanceBlockStatus.ACTIVE, back.getStatus());
        assertTrue(back.isCausedUnavailability());
    }
}
