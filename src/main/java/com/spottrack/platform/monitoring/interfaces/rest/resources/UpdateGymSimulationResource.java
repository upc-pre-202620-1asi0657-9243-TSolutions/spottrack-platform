package com.spottrack.platform.monitoring.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

public record UpdateGymSimulationResource(
        @Schema(description = "true to start simulated traffic for the gym, false to stop it", example = "true")
        Boolean enabled
) {
}
