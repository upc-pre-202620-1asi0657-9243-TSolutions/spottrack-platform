package com.spottrack.platform.maintenance.domain.repositories;

import com.spottrack.platform.maintenance.domain.model.aggregates.SparePart;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartId;

import java.util.List;
import java.util.Optional;

public interface SparePartRepository {
    SparePart save(SparePart sparePart);
    Optional<SparePart> findById(SparePartId id);

    /** Reads the part holding a write lock until the surrounding transaction ends; needs an active transaction. */
    Optional<SparePart> findByIdForUpdate(SparePartId id);

    List<SparePart> findByBranchId(String branchId);
    boolean existsByBranchIdAndName(String branchId, String name);
}
