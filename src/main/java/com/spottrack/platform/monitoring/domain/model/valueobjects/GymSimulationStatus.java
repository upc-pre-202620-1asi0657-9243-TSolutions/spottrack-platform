package com.spottrack.platform.monitoring.domain.model.valueobjects;

/** sensorCount is how many motion sensors of the gym the simulator drives while enabled. */
public record GymSimulationStatus(String gymId, boolean enabled, int sensorCount) {
}
