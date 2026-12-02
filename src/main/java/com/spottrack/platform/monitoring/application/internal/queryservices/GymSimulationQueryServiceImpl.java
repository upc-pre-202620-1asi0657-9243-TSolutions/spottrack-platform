package com.spottrack.platform.monitoring.application.internal.queryservices;

import com.spottrack.platform.monitoring.application.internal.simulation.SimulatedSensorDirectory;
import com.spottrack.platform.monitoring.application.ports.SimulationSettings;
import com.spottrack.platform.monitoring.application.queryservices.GymSimulationQueryService;
import com.spottrack.platform.monitoring.domain.model.aggregates.GymSimulationSetting;
import com.spottrack.platform.monitoring.domain.model.queries.GetGymSimulationQuery;
import com.spottrack.platform.monitoring.domain.model.queries.GetSimulatedDevicesQuery;
import com.spottrack.platform.monitoring.domain.model.valueobjects.GymSimulationStatus;
import com.spottrack.platform.monitoring.domain.model.valueobjects.SimulatedDevice;
import com.spottrack.platform.monitoring.domain.repositories.GymSimulationSettingRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class GymSimulationQueryServiceImpl implements GymSimulationQueryService {
    private final GymSimulationSettingRepository settingRepository;
    private final SimulatedSensorDirectory sensorDirectory;
    private final SimulationSettings simulationSettings;

    public GymSimulationQueryServiceImpl(GymSimulationSettingRepository settingRepository,
                                         SimulatedSensorDirectory sensorDirectory,
                                         SimulationSettings simulationSettings) {
        this.settingRepository = settingRepository;
        this.sensorDirectory = sensorDirectory;
        this.simulationSettings = simulationSettings;
    }

    @Override
    public GymSimulationStatus handle(GetGymSimulationQuery query) {
        var enabled = settingRepository.findByGymId(query.gymId()).map(GymSimulationSetting::isEnabled).orElse(false);
        return new GymSimulationStatus(query.gymId(), enabled, sensorDirectory.sensorsOf(List.of(query.gymId())).size());
    }

    @Override
    public List<SimulatedDevice> handle(GetSimulatedDevicesQuery query) {
        if (!simulationSettings.isConfigured()) return List.of();
        var gymIds = settingRepository.findAllEnabled().stream().map(GymSimulationSetting::getGymId).toList();
        if (gymIds.isEmpty()) return List.of();
        return sensorDirectory.sensorsOf(gymIds).stream().map(sensorDirectory::deviceOf).toList();
    }
}
