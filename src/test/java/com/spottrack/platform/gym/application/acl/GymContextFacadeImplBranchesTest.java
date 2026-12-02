package com.spottrack.platform.gym.application.acl;

import com.spottrack.platform.gym.application.commandServices.EquipmentCommandService;
import com.spottrack.platform.gym.application.commandServices.GymCommandService;
import com.spottrack.platform.gym.application.queryservices.EquipmentQueryService;
import com.spottrack.platform.gym.application.queryservices.GymQueryService;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.entities.BranchPersistenceEntity;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.entities.ZonePersistenceEntity;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.repositories.BranchPersistenceRepository;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.repositories.GymWhitelistPersistenceRepository;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.repositories.ZonePersistenceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GymContextFacadeImplBranchesTest {

    private BranchPersistenceRepository branchRepository;
    private ZonePersistenceRepository zoneRepository;
    private GymContextFacadeImpl facade;

    @BeforeEach
    void setUp() {
        branchRepository = mock(BranchPersistenceRepository.class);
        zoneRepository = mock(ZonePersistenceRepository.class);
        facade = new GymContextFacadeImpl(
                mock(EquipmentCommandService.class),
                mock(EquipmentQueryService.class),
                mock(GymCommandService.class),
                mock(GymQueryService.class),
                mock(GymWhitelistPersistenceRepository.class),
                zoneRepository,
                branchRepository);
    }

    @Test
    void findBranchSnapshotsByGymIdMapsEveryBranchOfTheGym() {
        when(branchRepository.findByGymId("gym-1")).thenReturn(List.of(
                branch("b1", "gym-1", "San Isidro", "Av. Rivera 100"),
                branch("b2", "gym-1", "La Molina", "Av. Javier Prado 200")));

        var branches = facade.findBranchSnapshotsByGymId("gym-1");

        assertEquals(2, branches.size());
        assertEquals("b1", branches.get(0).branchId());
        assertEquals("gym-1", branches.get(0).gymId());
        assertEquals("San Isidro", branches.get(0).name());
        assertEquals("La Molina", branches.get(1).name());
    }

    @Test
    void findBranchSnapshotsByGymIdIsEmptyWhenTheGymHasNoneOrDoesNotExist() {
        when(branchRepository.findByGymId("ghost")).thenReturn(List.of());

        assertTrue(facade.findBranchSnapshotsByGymId("ghost").isEmpty());
    }

    @Test
    void findZoneSnapshotsByGymIdOnlyReadsTheZonesOfTheGymsBranches() {
        when(branchRepository.findByGymId("gym-1")).thenReturn(List.of(
                branch("b1", "gym-1", "San Isidro", null), branch("b2", "gym-1", "La Molina", null)));
        when(zoneRepository.findByBranchIdIn(List.of("b1", "b2"))).thenReturn(List.of(zone("z1", "b1", "Cardio")));

        var zones = facade.findZoneSnapshotsByGymId("gym-1");

        assertEquals(1, zones.size());
        assertEquals("z1", zones.get(0).zoneId());
        assertEquals("b1", zones.get(0).branchId());
        assertEquals("Cardio", zones.get(0).name());
    }

    @Test
    void findZoneSnapshotsByGymIdIsEmptyForAGymWithoutBranches() {
        when(branchRepository.findByGymId("ghost")).thenReturn(List.of());

        assertTrue(facade.findZoneSnapshotsByGymId("ghost").isEmpty());
    }

    private static ZonePersistenceEntity zone(String zoneId, String branchId, String name) {
        var entity = new ZonePersistenceEntity();
        entity.setZoneId(zoneId);
        entity.setBranchId(branchId);
        entity.setName(name);
        return entity;
    }

    private static BranchPersistenceEntity branch(String branchId, String gymId, String name, String address) {
        var entity = new BranchPersistenceEntity();
        entity.setBranchId(branchId);
        entity.setGymId(gymId);
        entity.setName(name);
        entity.setAddress(address);
        return entity;
    }
}
