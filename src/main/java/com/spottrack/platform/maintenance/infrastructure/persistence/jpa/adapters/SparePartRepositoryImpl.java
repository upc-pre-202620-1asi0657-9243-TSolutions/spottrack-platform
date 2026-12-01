package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.adapters;

import com.spottrack.platform.maintenance.domain.model.aggregates.SparePart;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartId;
import com.spottrack.platform.maintenance.domain.repositories.SparePartRepository;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.assemblers.SparePartPersistenceAssembler;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories.SparePartJpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class SparePartRepositoryImpl implements SparePartRepository {

    private final SparePartJpaRepository jpaRepository;

    public SparePartRepositoryImpl(SparePartJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public SparePart save(SparePart sparePart) {
        var entity = SparePartPersistenceAssembler.toPersistenceFromDomain(sparePart);
        jpaRepository.findBySparePartId(sparePart.getSparePartId().uuid()).ifPresent(existing -> {
            entity.setId(existing.getId());
            entity.setCreatedAt(existing.getCreatedAt());
        });
        return SparePartPersistenceAssembler.toDomainFromPersistence(jpaRepository.save(entity));
    }

    @Override
    public Optional<SparePart> findById(SparePartId id) {
        return jpaRepository.findBySparePartId(id.uuid()).map(SparePartPersistenceAssembler::toDomainFromPersistence);
    }

    @Override
    public Optional<SparePart> findByIdForUpdate(SparePartId id) {
        return jpaRepository.findBySparePartIdForUpdate(id.uuid())
                .map(SparePartPersistenceAssembler::toDomainFromPersistence);
    }

    @Override
    public List<SparePart> findByBranchId(String branchId) {
        return jpaRepository.findByBranchIdOrderByNameAsc(branchId).stream()
                .map(SparePartPersistenceAssembler::toDomainFromPersistence).toList();
    }

    @Override
    public boolean existsByBranchIdAndName(String branchId, String name) {
        return jpaRepository.existsByBranchIdAndNameIgnoreCase(branchId, name);
    }
}
