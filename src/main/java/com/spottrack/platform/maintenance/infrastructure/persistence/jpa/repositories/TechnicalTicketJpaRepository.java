package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories;

import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities.TechnicalTicketPersistenceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TechnicalTicketJpaRepository extends JpaRepository<TechnicalTicketPersistenceEntity, Long> {
    Optional<TechnicalTicketPersistenceEntity> findByTicketId(String ticketId);
    List<TechnicalTicketPersistenceEntity> findByEquipmentId(String equipmentId);
    List<TechnicalTicketPersistenceEntity> findByEquipmentIdIn(Collection<String> equipmentIds);
    Optional<TechnicalTicketPersistenceEntity> findByMaintenanceId(String maintenanceId);
    List<TechnicalTicketPersistenceEntity> findByTechnicianId(String technicianId);
    List<TechnicalTicketPersistenceEntity> findByTicketStatusNot(String ticketStatus);
    boolean existsByEquipmentIdAndTicketStatusNot(String equipmentId, String ticketStatus);
}
