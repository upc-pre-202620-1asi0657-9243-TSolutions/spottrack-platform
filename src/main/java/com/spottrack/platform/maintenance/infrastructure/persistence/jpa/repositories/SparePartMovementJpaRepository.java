package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories;

import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartMovementType;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities.SparePartMovementPersistenceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface SparePartMovementJpaRepository extends JpaRepository<SparePartMovementPersistenceEntity, Long> {

    List<SparePartMovementPersistenceEntity> findBySparePartIdOrderByOccurredAtDescIdDesc(String sparePartId);

    List<SparePartMovementPersistenceEntity> findByTicketIdAndTypeOrderByOccurredAtDescIdDesc(String ticketId,
                                                                                              SparePartMovementType type);

    List<SparePartMovementPersistenceEntity> findByTicketIdInAndType(Collection<String> ticketIds, SparePartMovementType type);
}
