package com.spottrack.platform.monitoring.domain.model.commands;

import com.spottrack.platform.monitoring.domain.model.valueobjects.EquipmentId;

import java.time.Duration;

/**
 * activityWindow is how long the sensor says the machine stays in use from now
 * (its durationMs); zero when the signal didn't carry one.
 */
public record MotionSensorCaptureCommand(
        EquipmentId equipmentId,
        boolean movementDetectedViaSensor,
        Duration activityWindow
) {
    public MotionSensorCaptureCommand {
        if (activityWindow == null || activityWindow.isNegative()) {
            activityWindow = Duration.ZERO;
        }
    }

    public MotionSensorCaptureCommand(EquipmentId equipmentId, boolean movementDetectedViaSensor) {
        this(equipmentId, movementDetectedViaSensor, Duration.ZERO);
    }
}
