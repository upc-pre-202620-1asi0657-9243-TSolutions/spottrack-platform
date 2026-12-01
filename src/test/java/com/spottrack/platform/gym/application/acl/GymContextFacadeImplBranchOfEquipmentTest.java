package com.spottrack.platform.gym.application.acl;

import com.spottrack.platform.gym.application.commandServices.EquipmentCommandService;
import com.spottrack.platform.gym.application.commandServices.GymCommandService;
import com.spottrack.platform.gym.application.queryservices.EquipmentQueryService;
import com.spottrack.platform.gym.application.queryservices.GymQueryService;
import com.spottrack.platform.gym.domain.model.aggregates.Equipment;
import com.spottrack.platform.gym.domain.model.queries.GetEquipmentById;
import com.spottrack.platform.gym.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.gym.domain.model.valueobjects.ZoneId;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.entities.ZonePersistenceEntity;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.repositories.BranchPersistenceRepository;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.repositories.GymWhitelistPersistenceRepository;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.repositories.ZonePersistenceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GymContextFacadeImplBranchOfEquipmentTest {

    private EquipmentQueryService equipmentQueryService;
    private ZonePersistenceRepository zoneRepository;
    private GymContextFacadeImpl facade;

    @BeforeEach
    void setUp() {
        equipmentQueryService = mock(EquipmentQueryService.class);
        zoneRepository = mock(ZonePersistenceRepository.class);
        facade = new GymContextFacadeImpl(mock(EquipmentCommandService.class), equipmentQueryService,
                mock(GymCommandService.class), mock(GymQueryService.class), mock(GymWhitelistPersistenceRepository.class),
                zoneRepository, mock(BranchPersistenceRepository.class));
    }

    private void equipmentInZone(String zoneId) {
        var equipment = mock(Equipment.class);
        when(equipment.getZoneId()).thenReturn(zoneId == null ? null : new ZoneId(zoneId));
        when(equipmentQueryService.handle(new GetEquipmentById(new EquipmentId("eq-1")))).thenReturn(Optional.of(equipment));
    }

    private ZonePersistenceEntity zoneOf(String branchId) {
        var zone = mock(ZonePersistenceEntity.class);
        when(zone.getBranchId()).thenReturn(branchId);
        return zone;
    }

    @Test
    void theBranchIsTheOneOwningTheEquipmentsZone() {
        equipmentInZone("zone-1");
        var zone = zoneOf("branch-9");
        when(zoneRepository.findByZoneId("zone-1")).thenReturn(Optional.of(zone));

        assertEquals(Optional.of("branch-9"), facade.resolveBranchIdForEquipment("eq-1"));
    }

    @Test
    void anEquipmentOutsideAnyZoneHasNoBranch() {
        equipmentInZone(null);

        assertTrue(facade.resolveBranchIdForEquipment("eq-1").isEmpty());
    }

    @Test
    void aZoneWithoutBranchHasNoBranch() {
        equipmentInZone("zone-1");
        var zone = zoneOf(" ");
        when(zoneRepository.findByZoneId("zone-1")).thenReturn(Optional.of(zone));

        assertTrue(facade.resolveBranchIdForEquipment("eq-1").isEmpty());
    }

    @Test
    void anUnknownEquipmentHasNoBranch() {
        when(equipmentQueryService.handle(new GetEquipmentById(new EquipmentId("ghost")))).thenReturn(Optional.empty());

        assertTrue(facade.resolveBranchIdForEquipment("ghost").isEmpty());
    }
}
