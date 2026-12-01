package com.spottrack.platform.maintenance.domain.repositories;

import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MaintenanceBlockRepository {
    MaintenanceBlock save(MaintenanceBlock block);
    Optional<MaintenanceBlock> findById(MaintenanceBlockId id);

    /** SCHEDULED and ACTIVE blocks of the equipment whose window overlaps [start, end). */
    List<MaintenanceBlock> findOpenOverlapping(String equipmentId, Instant start, Instant end);

    /** Blocks of the equipment of any status whose window overlaps [from, to); null bounds are open. */
    List<MaintenanceBlock> findOverlapping(String equipmentId, Instant from, Instant to);

    List<MaintenanceBlock> findAllOpen();

    /** Atomically stops every ACTIVE block of the equipment from owning the unavailability; returns how many changed. */
    int revokeOwnershipOfActiveBlocks(String equipmentId);
}
