package com.spottrack.platform.monitoring.application.internal.queryservices;

import com.spottrack.platform.monitoring.application.queryservices.MotionSensorQueryService;
import com.spottrack.platform.monitoring.domain.model.aggregates.MotionSensor;
import com.spottrack.platform.monitoring.domain.model.aggregates.SensorPairing;
import com.spottrack.platform.monitoring.domain.model.queries.GetAllMotionSensorsQuery;
import com.spottrack.platform.monitoring.domain.model.queries.GetPairedMotionSensorIdsQuery;
import com.spottrack.platform.monitoring.domain.model.valueobjects.MotionSensorId;
import com.spottrack.platform.monitoring.domain.repositories.MotionSensorRepository;
import com.spottrack.platform.monitoring.domain.repositories.SensorPairingRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class MotionSensorQueryServiceImpl implements MotionSensorQueryService {
    private final MotionSensorRepository motionSensorRepository;
    private final SensorPairingRepository sensorPairingRepository;

    public MotionSensorQueryServiceImpl(MotionSensorRepository motionSensorRepository,
                                        SensorPairingRepository sensorPairingRepository) {
        this.motionSensorRepository = motionSensorRepository;
        this.sensorPairingRepository = sensorPairingRepository;
    }

    @Override
    public List<MotionSensor> handle(GetAllMotionSensorsQuery query) {
        return motionSensorRepository.findAll();
    }

    @Override
    public Set<String> handle(GetPairedMotionSensorIdsQuery query) {
        return sensorPairingRepository.findAllActive().stream()
                .map(SensorPairing::getMotionSensorId)
                .map(MotionSensorId::uuid)
                .collect(Collectors.toSet());
    }
}
