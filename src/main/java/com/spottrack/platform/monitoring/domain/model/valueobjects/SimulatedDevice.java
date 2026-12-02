package com.spottrack.platform.monitoring.domain.model.valueobjects;

/** MQTT account of a simulated sensor. The password never shows up in toString(). */
public record SimulatedDevice(String deviceId, String username, String password, String payloadProfile) {
    @Override
    public String toString() {
        return "SimulatedDevice[deviceId=" + deviceId + ", username=" + username
                + ", password=***, payloadProfile=" + payloadProfile + "]";
    }
}
