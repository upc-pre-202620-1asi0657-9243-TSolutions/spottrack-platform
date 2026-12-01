package com.spottrack.platform.maintenance.application.internal.blocking;

import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockId;
import com.spottrack.platform.maintenance.domain.repositories.MaintenanceBlockRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Stores copies, like a real database, so a test cannot change a block without saving it. */
public class InMemoryMaintenanceBlockRepository implements MaintenanceBlockRepository {

    private final Map<String, MaintenanceBlock> stored = new LinkedHashMap<>();

    private static MaintenanceBlock copy(MaintenanceBlock b) {
        return new MaintenanceBlock(b.getBlockId().uuid(), b.getEquipmentId(), b.getScheduledByAdminUserId(), b.getReason(),
                b.getStartsAt(), b.getEndsAt(), b.getStatus(), b.isCausedUnavailability());
    }

    @Override
    public MaintenanceBlock save(MaintenanceBlock block) {
        stored.put(block.getBlockId().uuid(), copy(block));
        return copy(block);
    }

    @Override
    public Optional<MaintenanceBlock> findById(MaintenanceBlockId id) {
        return Optional.ofNullable(stored.get(id.uuid())).map(InMemoryMaintenanceBlockRepository::copy);
    }

    @Override
    public List<MaintenanceBlock> findOpenOverlapping(String equipmentId, Instant start, Instant end) {
        return stored.values().stream()
                .filter(b -> b.getEquipmentId().equals(equipmentId) && b.getStatus().isOpen())
                .filter(b -> b.getStartsAt().isBefore(end) && b.getEndsAt().isAfter(start))
                .map(InMemoryMaintenanceBlockRepository::copy).toList();
    }

    @Override
    public List<MaintenanceBlock> findOverlapping(String equipmentId, Instant from, Instant to) {
        return stored.values().stream()
                .filter(b -> b.getEquipmentId().equals(equipmentId))
                .filter(b -> (from == null || b.getEndsAt().isAfter(from)) && (to == null || b.getStartsAt().isBefore(to)))
                .map(InMemoryMaintenanceBlockRepository::copy).toList();
    }

    @Override
    public List<MaintenanceBlock> findAllOpen() {
        return stored.values().stream().filter(b -> b.getStatus().isOpen())
                .map(InMemoryMaintenanceBlockRepository::copy).toList();
    }

    @Override
    public int revokeOwnershipOfActiveBlocks(String equipmentId) {
        var changed = new ArrayList<MaintenanceBlock>();
        stored.values().stream()
                .filter(b -> b.getEquipmentId().equals(equipmentId) && b.getStatus().name().equals("ACTIVE") && b.isCausedUnavailability())
                .forEach(b -> { b.revokeOwnership(); changed.add(b); });
        return changed.size();
    }
}
