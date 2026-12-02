package com.spottrack.platform.monitoring.infrastructure.persistence.jpa.assemblers;

import com.spottrack.platform.monitoring.domain.model.aggregates.GymSimulationSetting;
import com.spottrack.platform.monitoring.infrastructure.persistence.jpa.entities.GymSimulationSettingPersistenceEntity;

public class GymSimulationSettingPersistenceAssembler {
    public static GymSimulationSetting toDomainFromPersistence(GymSimulationSettingPersistenceEntity entity) {
        return new GymSimulationSetting(entity.getId(), entity.getGymId(), entity.isEnabled());
    }

    public static GymSimulationSettingPersistenceEntity toPersistenceFromDomain(GymSimulationSetting domain) {
        var entity = new GymSimulationSettingPersistenceEntity();
        entity.setId(domain.getId());
        entity.setGymId(domain.getGymId());
        entity.setEnabled(domain.isEnabled());
        return entity;
    }
}
