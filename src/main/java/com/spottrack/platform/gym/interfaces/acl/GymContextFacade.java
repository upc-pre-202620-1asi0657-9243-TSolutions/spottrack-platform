package com.spottrack.platform.gym.interfaces.acl;

import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;

import java.util.List;
import java.util.Optional;

public interface GymContextFacade {

    void updateEquipmentStatus(String equipmentId, EquipmentStatus status);

    /**
     * Returns the IAM userId of the Admin who owns the given gym.
     * Returns 0L if the gym does not exist.
     */
    Long fetchAdminUserIdByGymId(String gymId);

    boolean isDniWhitelistedForGym(String gymId, String dni);

    /**
     * Creates a gym owned by the given admin. Idempotent: if the admin already owns a gym with the
     * same name (case-insensitive), nothing is created. Throws if the gym cannot be created.
     */
    void provisionGym(Long adminUserId, String gymName);

    // Returns the gymId for the branch that owns the given zone, empty if zone or branch not found.
    Optional<String> resolveGymIdForZone(String zoneId);

    // Returns the gymId for the gym that owns the given equipment, empty if equipment, zone, or branch not found.
    Optional<String> resolveGymIdForEquipment(String equipmentId);

    // Returns the branchId of the branch that owns the given equipment's zone, empty if the equipment is not placed in a branch.
    Optional<String> resolveBranchIdForEquipment(String equipmentId);

    // Returns true if the gym exists and its adminUserId matches the given adminUserId.
    boolean isGymOwnedByAdmin(String gymId, Long adminUserId);

    // Returns the gymId that owns the given branch, empty if the branch is not found.
    Optional<String> resolveGymIdForBranch(String branchId);

    // Returns the name of the given gym, empty if the gym is not found.
    Optional<String> findGymName(String gymId);

    // Returns the name of the given branch, empty if the branch is not found.
    Optional<String> findBranchName(String branchId);

    // ─── Snapshot queries: ACL views that do not expose the gym domain model ───

    // Returns the equipment with the given UUID, empty if it does not exist.
    Optional<EquipmentSnapshot> findEquipmentSnapshotById(String equipmentId);

    /**
     * Available equipment of the same name/kind, excluding the given equipmentId.
     * Backs the Reservation context's "View Alternatives" read model.
     */
    List<EquipmentSnapshot> findAvailableAlternativeSnapshots(String equipmentName, String excludeEquipmentId);

    /**
     * Available equipment targeting the requested muscle group inside the gym,
     * excluding the given equipmentId (US13 / US14).
     */
    List<EquipmentSnapshot> findAvailableAlternativeSnapshots(
            com.spottrack.platform.shared.domain.model.valueobjects.MuscleGroup muscleGroup,
            String gymId,
            String excludeEquipmentId);

    // Returns the equipment of every gym owned by the given admin.
    List<EquipmentSnapshot> findEquipmentSnapshotsByAdminUserId(Long adminUserId);

    // Returns the equipment of the given gym (across its branches and zones).
    List<EquipmentSnapshot> findEquipmentSnapshotsByGymId(String gymId);

    // Returns the equipment placed in any zone of the given branch.
    List<EquipmentSnapshot> findEquipmentSnapshotsByBranchId(String branchId);

    // Returns the branches of the given gym, empty if the gym has none or does not exist.
    List<BranchSnapshot> findBranchSnapshotsByGymId(String gymId);

    // Returns the zones of every branch of the given gym, empty if the gym has none or does not exist.
    List<ZoneSnapshot> findZoneSnapshotsByGymId(String gymId);
}
