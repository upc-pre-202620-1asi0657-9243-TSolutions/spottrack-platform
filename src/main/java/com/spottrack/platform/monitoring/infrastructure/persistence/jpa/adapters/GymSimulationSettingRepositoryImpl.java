package com.spottrack.platform.monitoring.infrastructure.persistence.jpa.adapters;

import com.spottrack.platform.monitoring.domain.model.aggregates.GymSimulationSetting;
import com.spottrack.platform.monitoring.domain.repositories.GymSimulationSettingRepository;
import com.spottrack.platform.monitoring.infrastructure.persistence.jpa.assemblers.GymSimulationSettingPersistenceAssembler;
import com.spottrack.platform.monitoring.infrastructure.persistence.jpa.repositories.GymSimulationSettingPersistenceRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class GymSimulationSettingRepositoryImpl implements GymSimulationSettingRepository {
    private final GymSimulationSettingPersistenceRepository persistenceRepository;

    public GymSimulationSettingRepositoryImpl(GymSimulationSettingPersistenceRepository persistenceRepository) {
        this.persistenceRepository = persistenceRepository;
    }

    @Override
    public GymSimulationSetting save(GymSimulationSetting setting) {
        var entity = GymSimulationSettingPersistenceAssembler.toPersistenceFromDomain(setting);
        // Keeps the original createdAt when the row already exists (see AuditableAbstractPersistenceEntity).
        if (setting.getId() != null) {
            persistenceRepository.findById(setting.getId()).ifPresent(existing -> entity.setCreatedAt(existing.getCreatedAt()));
        }
        return GymSimulationSettingPersistenceAssembler.toDomainFromPersistence(persistenceRepository.save(entity));
    }

    @Override
    public Optional<GymSimulationSetting> findByGymId(String gymId) {
        return persistenceRepository.findByGymId(gymId).map(GymSimulationSettingPersistenceAssembler::toDomainFromPersistence);
    }

    @Override
    public List<GymSimulationSetting> findAllEnabled() {
        return persistenceRepository.findByEnabledTrue().stream()
                .map(GymSimulationSettingPersistenceAssembler::toDomainFromPersistence)
                .toList();
    }
}
