package com.spottrack.platform.analytics.domain.model.commands;

public record RequestRoiCommand(
        Double expectedRoiPercentage,
        String equipmentId,
        String gymId,
        Double machineCost,
        Double unmetDemand,
        Double revenuePerUser
) {
    public RequestRoiCommand {
        if (expectedRoiPercentage == null && machineCost == null) {
            throw new IllegalArgumentException("Expected ROI percentage or machine cost must be provided");
        }
        if (machineCost != null && machineCost < 0) {
            throw new IllegalArgumentException("Machine cost cannot be negative");
        }
    }

    public RequestRoiCommand(Double expectedRoiPercentage) {
        this(expectedRoiPercentage, null, null, null, null, null);
    }
}