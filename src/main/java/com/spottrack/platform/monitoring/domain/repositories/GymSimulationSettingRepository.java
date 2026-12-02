package com.spottrack.platform.monitoring.domain.repositories;

import com.spottrack.platform.monitoring.domain.model.aggregates.GymSimulationSetting;

import java.util.List;
import java.util.Optional;

public interface GymSimulationSettingRepository {
    GymSimulationSetting save(GymSimulationSetting setting);

    Optional<GymSimulationSetting> findByGymId(String gymId);

    List<GymSimulationSetting> findAllEnabled();
}
