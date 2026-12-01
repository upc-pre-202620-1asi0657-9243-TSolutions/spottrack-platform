package com.spottrack.platform.gym.application.internal.queryservices;

import com.spottrack.platform.gym.application.queryservices.GymQueryService;
import com.spottrack.platform.gym.domain.model.queries.GetAvailableAlternativesQuery;
import com.spottrack.platform.gym.domain.model.valueobjects.ManufacturerId;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.entities.BranchPersistenceEntity;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.entities.EquipmentPersistenceEntity;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.entities.ZonePersistenceEntity;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.repositories.BranchPersistenceRepository;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.repositories.EquipmentPersistenceRepository;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.repositories.ZonePersistenceRepository;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import com.spottrack.platform.shared.domain.model.valueobjects.Money;
import com.spottrack.platform.shared.domain.model.valueobjects.MuscleGroup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EquipmentQueryServiceImplAlternativesTest {

    private EquipmentPersistenceRepository equipmentRepository;
    private ZonePersistenceRepository zoneRepository;
    private BranchPersistenceRepository branchRepository;
    private EquipmentQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        equipmentRepository = mock(EquipmentPersistenceRepository.class);
        zoneRepository = mock(ZonePersistenceRepository.class);
        branchRepository = mock(BranchPersistenceRepository.class);
        service = new EquipmentQueryServiceImpl(
                equipmentRepository, zoneRepository, branchRepository, mock(GymQueryService.class));
    }

    @Test
    void findsAvailableAlternativesInGymMatchingMuscleGroupIncludingLegacyInferredRows() {
        var branch = new BranchPersistenceEntity();
        branch.setBranchId("branch-1");
        branch.setGymId("gym-1");
        when(branchRepository.findByGymId("gym-1")).thenReturn(List.of(branch));

        var zone = new ZonePersistenceEntity();
        zone.setZoneId("zone-1");
        zone.setBranchId("branch-1");
        when(zoneRepository.findByBranchId("branch-1")).thenReturn(List.of(zone));

        var busyRequested = entity("eq-1", "Banco Press", EquipmentStatus.OCCUPIED, MuscleGroup.CHEST);
        var freeExplicitChest = entity("eq-2", "Polea Cruzada", EquipmentStatus.AVAILABLE, MuscleGroup.CHEST);
        var freeLegacyInferredChest = entity("eq-3", "Chest Fly", EquipmentStatus.AVAILABLE, null);
        var freeBack = entity("eq-4", "Jalón al Pecho", EquipmentStatus.AVAILABLE, MuscleGroup.BACK);
        var occupiedChest = entity("eq-5", "Press Plano", EquipmentStatus.OCCUPIED, MuscleGroup.CHEST);
        when(equipmentRepository.findByZoneId("zone-1"))
                .thenReturn(List.of(busyRequested, freeExplicitChest, freeLegacyInferredChest, freeBack, occupiedChest));

        var result = service.handle(new GetAvailableAlternativesQuery(null, "eq-1", MuscleGroup.CHEST, "gym-1"));

        assertEquals(2, result.size());
        assertEquals(List.of("eq-2", "eq-3"), result.stream().map(e -> e.getId().uuid()).toList());
    }

    private static EquipmentPersistenceEntity entity(String id, String name, EquipmentStatus status, MuscleGroup muscleGroup) {
        var e = new EquipmentPersistenceEntity();
        e.setEquipmentId(id);
        e.setEquipmentName(name);
        e.setModel("M-1");
        e.setStatus(status);
        e.setManufacturerId(new ManufacturerId("mfr-1"));
        e.setPurchasePrice(new Money(BigDecimal.TEN, "USD"));
        e.setZoneId("zone-1");
        e.setMuscleGroup(muscleGroup);
        return e;
    }
}
