package com.spottrack.platform.monitoring.domain.model.commands;

import com.spottrack.platform.monitoring.domain.model.valueobjects.MotionSensorId;

/** A sensor registered after its gym enabled simulated traffic still needs its broker account. */
public record ProvisionSimulatedSensorCommand(MotionSensorId motionSensorId) {
}
