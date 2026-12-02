package com.spottrack.platform.monitoring.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

public record SimulatedDeviceResource(
        @Schema(description = "Motion sensor id; the device publishes on sensors/{deviceId}/...")
        String deviceId,
        @Schema(description = "MQTT username (the device id)")
        String username,
        @Schema(description = "MQTT password: base64url(HMAC-SHA256(simulation.api-token, deviceId)) without padding")
        String password,
        @Schema(description = "Payload format the device publishes with", allowableValues = {"default", "compact-emulator"})
        String payloadProfile
) {
    @Override
    public String toString() {
        return "SimulatedDeviceResource[deviceId=" + deviceId + ", password=***]";
    }
}
