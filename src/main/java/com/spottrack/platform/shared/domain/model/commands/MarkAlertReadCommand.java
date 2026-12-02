package com.spottrack.platform.shared.domain.model.commands;

public record MarkAlertReadCommand(Long alertId, Long adminUserId) {
}
