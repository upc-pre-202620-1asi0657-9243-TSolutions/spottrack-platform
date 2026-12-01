package com.spottrack.platform.analytics.domain.model.commands;

public record DetectLowDemandSlotCommand(String timeSlot, Integer estimatedUsers, Double usageHours) {
    public DetectLowDemandSlotCommand {
        if (timeSlot == null || timeSlot.isBlank()) {
            throw new IllegalArgumentException("Time slot cannot be null or empty");
        }
        if (estimatedUsers == null || estimatedUsers < 0) {
            throw new IllegalArgumentException("Estimated users cannot be negative");
        }
        if (usageHours != null && usageHours < 0) {
            throw new IllegalArgumentException("Usage hours cannot be negative");
        }
    }

    public DetectLowDemandSlotCommand(String timeSlot, Integer estimatedUsers) {
        this(timeSlot, estimatedUsers, null);
    }
}