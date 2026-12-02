package com.spottrack.platform.monitoring.domain.model.commands;

public record UpdateGymSimulationCommand(String gymId, boolean enabled) {
}
