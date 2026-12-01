package com.spottrack.platform.maintenance.application.internal.commandservices;

import com.spottrack.platform.maintenance.domain.model.aggregates.SparePart;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartId;
import com.spottrack.platform.maintenance.domain.repositories.SparePartRepository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Stores copies, like a real database, so a test cannot change a part without saving it. */
class InMemorySparePartRepository implements SparePartRepository {

    private final Map<String, SparePart> stored = new LinkedHashMap<>();

    private static SparePart copy(SparePart p) {
        return new SparePart(p.getSparePartId().uuid(), p.getGymId(), p.getBranchId(), p.getName(),
                p.getQuantityOnHand(), p.getMinimumLevel(), p.isLowStockAlertRaised());
    }

    @Override
    public SparePart save(SparePart part) {
        stored.put(part.getSparePartId().uuid(), copy(part));
        return copy(part);
    }

    @Override
    public Optional<SparePart> findById(SparePartId id) {
        return Optional.ofNullable(stored.get(id.uuid())).map(InMemorySparePartRepository::copy);
    }

    @Override
    public Optional<SparePart> findByIdForUpdate(SparePartId id) {
        return findById(id);
    }

    @Override
    public List<SparePart> findByBranchId(String branchId) {
        return stored.values().stream().filter(p -> p.getBranchId().equals(branchId))
                .map(InMemorySparePartRepository::copy).toList();
    }

    @Override
    public boolean existsByBranchIdAndName(String branchId, String name) {
        return stored.values().stream().anyMatch(p -> p.getBranchId().equals(branchId) && p.getName().equalsIgnoreCase(name));
    }
}
