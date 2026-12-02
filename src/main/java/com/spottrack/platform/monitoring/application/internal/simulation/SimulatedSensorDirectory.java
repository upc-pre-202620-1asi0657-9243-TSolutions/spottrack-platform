package com.spottrack.platform.monitoring.application.internal.simulation;

import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.monitoring.application.ports.PayloadProfileCatalog;
import com.spottrack.platform.monitoring.application.ports.SimulationSettings;
import com.spottrack.platform.monitoring.domain.model.aggregates.MotionSensor;
import com.spottrack.platform.monitoring.domain.model.aggregates.SensorPairing;
import com.spottrack.platform.monitoring.domain.model.valueobjects.MotionSensorId;
import com.spottrack.platform.monitoring.domain.model.valueobjects.SimulatedDevice;
import com.spottrack.platform.monitoring.domain.repositories.MotionSensorRepository;
import com.spottrack.platform.monitoring.domain.repositories.SensorPairingRepository;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Which motion sensors the IoT simulator drives, and with which MQTT account.
 * <p>
 * A sensor with a live QR pairing (PENDING or USED) is left out: its broker credential belongs
 * to a real device, and simulating it would overwrite (or, on disable, revoke) that credential.
 */
@Component
public class SimulatedSensorDirectory {
    private final MotionSensorRepository motionSensorRepository;
    private final SensorPairingRepository sensorPairingRepository;
    private final GymContextFacade gymContextFacade;
    private final PayloadProfileCatalog payloadProfileCatalog;
    private final SimulationSettings simulationSettings;

    public SimulatedSensorDirectory(MotionSensorRepository motionSensorRepository,
                                    SensorPairingRepository sensorPairingRepository,
                                    GymContextFacade gymContextFacade,
                                    PayloadProfileCatalog payloadProfileCatalog,
                                    SimulationSettings simulationSettings) {
        this.motionSensorRepository = motionSensorRepository;
        this.sensorPairingRepository = sensorPairingRepository;
        this.gymContextFacade = gymContextFacade;
        this.payloadProfileCatalog = payloadProfileCatalog;
        this.simulationSettings = simulationSettings;
    }

    /** Simulatable motion sensors placed on equipment of any of the given gyms. */
    public List<MotionSensor> sensorsOf(Collection<String> gymIds) {
        Set<String> equipmentIds = gymIds.stream()
                .flatMap(gymId -> gymContextFacade.findEquipmentSnapshotsByGymId(gymId).stream())
                .map(EquipmentSnapshot::equipmentId)
                .collect(Collectors.toSet());
        if (equipmentIds.isEmpty()) return List.of();
        var paired = pairedSensorIds();
        return motionSensorRepository.findAll().stream()
                .filter(sensor -> equipmentIds.contains(sensor.getEquipmentId().uuid()))
                .filter(sensor -> !paired.contains(sensor.getMotionSensorId()))
                .toList();
    }

    public boolean isSimulatable(MotionSensor sensor) {
        return sensorPairingRepository.findActiveByMotionSensorId(sensor.getMotionSensorId()).isEmpty();
    }

    /** @throws IllegalStateException when simulation.api-token is not configured */
    public SimulatedDevice deviceOf(MotionSensor sensor) {
        var deviceId = sensor.getMotionSensorId().uuid();
        return new SimulatedDevice(deviceId, deviceId, simulationSettings.devicePassword(deviceId),
                payloadProfileCatalog.effectiveProfile(sensor.getPayloadProfile()));
    }

    private Set<MotionSensorId> pairedSensorIds() {
        return sensorPairingRepository.findAllActive().stream()
                .map(SensorPairing::getMotionSensorId)
                .collect(Collectors.toSet());
    }
}
