package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.adapters;

import com.spottrack.platform.maintenance.domain.model.entities.SparePartMovement;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartMovementType;
import com.spottrack.platform.maintenance.domain.repositories.SparePartMovementRepository;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.assemblers.SparePartMovementPersistenceAssembler;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories.SparePartMovementJpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class SparePartMovementRepositoryImpl implements SparePartMovementRepository {

    private final SparePartMovementJpaRepository jpaRepository;

    public SparePartMovementRepositoryImpl(SparePartMovementJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public SparePartMovement save(SparePartMovement movement) {
        var saved = jpaRepository.save(SparePartMovementPersistenceAssembler.toPersistenceFromDomain(movement));
        return SparePartMovementPersistenceAssembler.toDomainFromPersistence(saved);
    }

    @Override
    public List<SparePartMovement> findBySparePartId(String sparePartId) {
        return jpaRepository.findBySparePartIdOrderByOccurredAtDescIdDesc(sparePartId).stream()
                .map(SparePartMovementPersistenceAssembler::toDomainFromPersistence).toList();
    }

    @Override
    public List<SparePartMovement> findUsagesByTicketId(String ticketId) {
        return jpaRepository.findByTicketIdAndTypeOrderByOccurredAtDescIdDesc(ticketId, SparePartMovementType.USAGE)
                .stream().map(SparePartMovementPersistenceAssembler::toDomainFromPersistence).toList();
    }
}
