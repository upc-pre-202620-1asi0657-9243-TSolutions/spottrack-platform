package com.spottrack.platform.monitoring.interfaces.rest.transform;

import com.spottrack.platform.monitoring.domain.model.valueobjects.GymSimulationStatus;
import com.spottrack.platform.monitoring.domain.model.valueobjects.SimulatedDevice;
import com.spottrack.platform.monitoring.interfaces.rest.resources.GymSimulationResource;
import com.spottrack.platform.monitoring.interfaces.rest.resources.SimulatedDeviceResource;

public class SimulationResourceFromValue {
    public static GymSimulationResource toResourceFromValue(GymSimulationStatus status) {
        return new GymSimulationResource(status.gymId(), status.enabled(), status.sensorCount());
    }

    public static SimulatedDeviceResource toResourceFromValue(SimulatedDevice device) {
        return new SimulatedDeviceResource(device.deviceId(), device.username(), device.password(), device.payloadProfile());
    }
}
