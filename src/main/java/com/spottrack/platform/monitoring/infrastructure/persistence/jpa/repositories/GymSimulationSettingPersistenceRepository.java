package com.spottrack.platform.monitoring.infrastructure.persistence.jpa.repositories;

import com.spottrack.platform.monitoring.infrastructure.persistence.jpa.entities.GymSimulationSettingPersistenceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface GymSimulationSettingPersistenceRepository extends JpaRepository<GymSimulationSettingPersistenceEntity, Long> {
    Optional<GymSimulationSettingPersistenceEntity> findByGymId(String gymId);

    List<GymSimulationSettingPersistenceEntity> findByEnabledTrue();
}
