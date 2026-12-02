package com.spottrack.platform.gym.application.acl;

import com.spottrack.platform.gym.application.commandServices.EquipmentCommandService;
import com.spottrack.platform.gym.application.commandServices.GymCommandService;
import com.spottrack.platform.gym.application.queryservices.EquipmentQueryService;
import com.spottrack.platform.gym.application.queryservices.GymQueryService;
import com.spottrack.platform.gym.domain.model.aggregates.Equipment;
import com.spottrack.platform.gym.domain.model.aggregates.Gym;
import com.spottrack.platform.gym.domain.model.commands.CreateGym;
import com.spottrack.platform.gym.domain.model.commands.UpdateEquipmentStatus;
import com.spottrack.platform.gym.domain.model.queries.GetAvailableAlternativesQuery;
import com.spottrack.platform.gym.domain.model.queries.GetEquipmentById;
import com.spottrack.platform.gym.domain.model.queries.GetEquipmentsByAdminUserIdQuery;
import com.spottrack.platform.gym.domain.model.queries.GetEquipmentsByBranchIdQuery;
import com.spottrack.platform.gym.domain.model.queries.GetEquipmentsByGymIdQuery;
import com.spottrack.platform.gym.domain.model.queries.GetGymById;
import com.spottrack.platform.gym.domain.model.queries.GetGymsByAdminUserId;
import com.spottrack.platform.gym.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.gym.domain.model.valueobjects.GymId;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.repositories.BranchPersistenceRepository;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.repositories.GymWhitelistPersistenceRepository;
import com.spottrack.platform.gym.infrastructure.persistence.jpa.repositories.ZonePersistenceRepository;
import com.spottrack.platform.gym.interfaces.acl.BranchSnapshot;
import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.gym.interfaces.acl.ZoneSnapshot;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Slf4j
@Service
public class GymContextFacadeImpl implements GymContextFacade {

    private final EquipmentCommandService equipmentCommandService;
    private final EquipmentQueryService equipmentQueryService;
    private final GymCommandService gymCommandService;
    private final GymQueryService gymQueryService;
    private final GymWhitelistPersistenceRepository gymWhitelistPersistenceRepository;
    private final ZonePersistenceRepository zonePersistenceRepository;
    private final BranchPersistenceRepository branchPersistenceRepository;

    public GymContextFacadeImpl(EquipmentCommandService equipmentCommandService,
                                EquipmentQueryService equipmentQueryService,
                                GymCommandService gymCommandService,
                                GymQueryService gymQueryService,
                                GymWhitelistPersistenceRepository gymWhitelistPersistenceRepository,
                                ZonePersistenceRepository zonePersistenceRepository,
                                BranchPersistenceRepository branchPersistenceRepository) {
        this.equipmentCommandService = equipmentCommandService;
        this.equipmentQueryService = equipmentQueryService;
        this.gymCommandService = gymCommandService;
        this.gymQueryService = gymQueryService;
        this.gymWhitelistPersistenceRepository = gymWhitelistPersistenceRepository;
        this.zonePersistenceRepository = zonePersistenceRepository;
        this.branchPersistenceRepository = branchPersistenceRepository;
    }

    @Override
    public void updateEquipmentStatus(String equipmentId, EquipmentStatus status) {
        equipmentCommandService.handle(new UpdateEquipmentStatus(equipmentId, status));
    }

    @Override
    public Long fetchAdminUserIdByGymId(String gymId) {
        return gymQueryService.handle(new GetGymById(new GymId(gymId)))
                .map(gym -> gym.getAdminUserId() != null ? gym.getAdminUserId() : 0L)
                .orElse(0L);
    }

    @Override
    public boolean isDniWhitelistedForGym(String gymId, String dni) {
        return gymWhitelistPersistenceRepository.existsByGymIdAndDni(gymId, dni);
    }

    @Override
    public void provisionGym(Long adminUserId, String gymName) {
        var alreadyOwned = gymQueryService.handle(new GetGymsByAdminUserId(adminUserId)).stream()
                .anyMatch(gym -> gym.getName() != null && gym.getName().equalsIgnoreCase(gymName));
        if (alreadyOwned) {
            log.info("Gym '{}' already exists for adminUserId {}, skipping", gymName, adminUserId);
            return;
        }
        var result = gymCommandService.handle(new CreateGym(gymName, adminUserId));
        if (result instanceof Result.Failure<Gym, ApplicationError> failure) {
            log.error("Failed to provision gym '{}' for adminUserId {}: {}", gymName, adminUserId, failure.error());
            throw new RuntimeException("Gym provisioning failed: " + failure.error().message());
        }
        log.info("Gym '{}' provisioned for adminUserId {}", gymName, adminUserId);
    }

    @Override
    public Optional<String> resolveGymIdForZone(String zoneId) {
        return zonePersistenceRepository.findByZoneId(zoneId)
                .flatMap(zone -> branchPersistenceRepository.findByBranchId(zone.getBranchId()))
                .map(branch -> branch.getGymId());
    }

    @Override
    public Optional<String> resolveGymIdForEquipment(String equipmentId) {
        return equipmentQueryService.handle(new GetEquipmentById(new EquipmentId(equipmentId)))
                .filter(eq -> eq.getZoneId() != null)
                .flatMap(eq -> resolveGymIdForZone(eq.getZoneId().uuid()));
    }

    @Override
    public Optional<String> resolveBranchIdForEquipment(String equipmentId) {
        return equipmentQueryService.handle(new GetEquipmentById(new EquipmentId(equipmentId)))
                .filter(eq -> eq.getZoneId() != null)
                .flatMap(eq -> zonePersistenceRepository.findByZoneId(eq.getZoneId().uuid()))
                .map(zone -> zone.getBranchId())
                .filter(branchId -> branchId != null && !branchId.isBlank());
    }

    @Override
    public boolean isGymOwnedByAdmin(String gymId, Long adminUserId) {
        return gymQueryService.handle(new GetGymById(new GymId(gymId)))
                .map(gym -> adminUserId.equals(gym.getAdminUserId()))
                .orElse(false);
    }

    @Override
    public Optional<String> resolveGymIdForBranch(String branchId) {
        return branchPersistenceRepository.findByBranchId(branchId).map(branch -> branch.getGymId());
    }

    @Override
    public Optional<String> findGymName(String gymId) {
        return gymQueryService.handle(new GetGymById(new GymId(gymId))).map(Gym::getName);
    }

    @Override
    public Optional<String> findBranchName(String branchId) {
        return branchPersistenceRepository.findByBranchId(branchId).map(branch -> branch.getName());
    }

    @Override
    public Optional<EquipmentSnapshot> findEquipmentSnapshotById(String equipmentId) {
        return equipmentQueryService.handle(new GetEquipmentById(new EquipmentId(equipmentId)))
                .map(GymContextFacadeImpl::toSnapshot);
    }

    @Override
    public List<EquipmentSnapshot> findAvailableAlternativeSnapshots(String equipmentName, String excludeEquipmentId) {
        return toSnapshots(equipmentQueryService.handle(
                new GetAvailableAlternativesQuery(equipmentName, excludeEquipmentId)));
    }

    @Override
    public List<EquipmentSnapshot> findAvailableAlternativeSnapshots(
            com.spottrack.platform.shared.domain.model.valueobjects.MuscleGroup muscleGroup,
            String gymId,
            String excludeEquipmentId) {
        return toSnapshots(equipmentQueryService.handle(
                new GetAvailableAlternativesQuery(null, excludeEquipmentId, muscleGroup, gymId)));
    }

    @Override
    public List<EquipmentSnapshot> findEquipmentSnapshotsByAdminUserId(Long adminUserId) {
        return toSnapshots(equipmentQueryService.handle(new GetEquipmentsByAdminUserIdQuery(adminUserId)));
    }

    @Override
    public List<EquipmentSnapshot> findEquipmentSnapshotsByGymId(String gymId) {
        return toSnapshots(equipmentQueryService.handle(new GetEquipmentsByGymIdQuery(gymId)));
    }

    @Override
    public List<EquipmentSnapshot> findEquipmentSnapshotsByBranchId(String branchId) {
        return toSnapshots(equipmentQueryService.handle(new GetEquipmentsByBranchIdQuery(branchId)));
    }

    @Override
    public List<BranchSnapshot> findBranchSnapshotsByGymId(String gymId) {
        return branchPersistenceRepository.findByGymId(gymId).stream()
                .map(branch -> new BranchSnapshot(
                        branch.getBranchId(), branch.getGymId(), branch.getName(), branch.getAddress()))
                .toList();
    }

    @Override
    public List<ZoneSnapshot> findZoneSnapshotsByGymId(String gymId) {
        var branchIds = branchPersistenceRepository.findByGymId(gymId).stream()
                .map(branch -> branch.getBranchId())
                .toList();
        if (branchIds.isEmpty()) return List.of();
        return zonePersistenceRepository.findByBranchIdIn(branchIds).stream()
                .map(zone -> new ZoneSnapshot(zone.getZoneId(), zone.getBranchId(), zone.getName()))
                .toList();
    }

    private static List<EquipmentSnapshot> toSnapshots(List<Equipment> equipments) {
        return equipments.stream().map(GymContextFacadeImpl::toSnapshot).toList();
    }

    private static EquipmentSnapshot toSnapshot(Equipment equipment) {
        return new EquipmentSnapshot(
                equipment.getId().uuid(),
                equipment.getEquipmentName(),
                equipment.getModel(),
                equipment.getStatus(),
                equipment.getZoneId() != null ? equipment.getZoneId().uuid() : null,
                equipment.getMuscleGroup(),
                equipment.getPurchasePrice());
    }
}
