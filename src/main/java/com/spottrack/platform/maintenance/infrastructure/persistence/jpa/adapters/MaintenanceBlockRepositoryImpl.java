package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.adapters;

import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockStatus;
import com.spottrack.platform.maintenance.domain.repositories.MaintenanceBlockRepository;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.assemblers.MaintenanceBlockPersistenceAssembler;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories.MaintenanceBlockJpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

@Repository
public class MaintenanceBlockRepositoryImpl implements MaintenanceBlockRepository {

    private static final EnumSet<MaintenanceBlockStatus> OPEN =
            EnumSet.of(MaintenanceBlockStatus.SCHEDULED, MaintenanceBlockStatus.ACTIVE);

    private final MaintenanceBlockJpaRepository jpaRepository;

    public MaintenanceBlockRepositoryImpl(MaintenanceBlockJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public MaintenanceBlock save(MaintenanceBlock block) {
        var entity = MaintenanceBlockPersistenceAssembler.toPersistenceFromDomain(block);
        jpaRepository.findByBlockId(block.getBlockId().uuid()).ifPresent(existing -> {
            entity.setId(existing.getId());
            entity.setCreatedAt(existing.getCreatedAt());
        });
        return MaintenanceBlockPersistenceAssembler.toDomainFromPersistence(jpaRepository.save(entity));
    }

    @Override
    public Optional<MaintenanceBlock> findById(MaintenanceBlockId id) {
        return jpaRepository.findByBlockId(id.uuid()).map(MaintenanceBlockPersistenceAssembler::toDomainFromPersistence);
    }

    @Override
    public List<MaintenanceBlock> findOpenOverlapping(String equipmentId, Instant start, Instant end) {
        return jpaRepository.findOverlapping(equipmentId, OPEN, start, end).stream()
                .map(MaintenanceBlockPersistenceAssembler::toDomainFromPersistence).toList();
    }

    @Override
    public List<MaintenanceBlock> findOverlapping(String equipmentId, Instant from, Instant to) {
        return jpaRepository.findAnyStatusOverlapping(equipmentId, from, to).stream()
                .map(MaintenanceBlockPersistenceAssembler::toDomainFromPersistence).toList();
    }

    @Override
    public List<MaintenanceBlock> findAllOpen() {
        return jpaRepository.findByStatusIn(OPEN).stream()
                .map(MaintenanceBlockPersistenceAssembler::toDomainFromPersistence).toList();
    }

    @Override
    @Transactional
    public int revokeOwnershipOfActiveBlocks(String equipmentId) {
        return jpaRepository.revokeOwnershipOfActiveBlocks(equipmentId);
    }
}
