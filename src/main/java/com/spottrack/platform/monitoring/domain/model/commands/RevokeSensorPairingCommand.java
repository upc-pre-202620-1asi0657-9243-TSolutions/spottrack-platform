package com.spottrack.platform.monitoring.domain.model.commands;

/**
 * Unpairs a motion sensor: its active QR pairing (PENDING or USED) is revoked and the device
 * loses its broker credential, so the sensor can be simulated again or paired anew.
 */
public record RevokeSensorPairingCommand(String motionSensorId) {
}
