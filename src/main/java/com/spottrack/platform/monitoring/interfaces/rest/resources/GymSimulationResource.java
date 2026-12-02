package com.spottrack.platform.monitoring.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

public record GymSimulationResource(
        @Schema(description = "Gym the setting belongs to")
        String gymId,
        @Schema(description = "Whether the IoT simulator drives this gym's motion sensors")
        boolean enabled,
        @Schema(description = "Motion sensors of the gym the simulator drives while enabled (sensors with a live QR pairing are left to their real device)")
        int sensorCount
) {
}
