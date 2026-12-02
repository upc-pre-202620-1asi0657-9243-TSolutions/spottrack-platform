package com.spottrack.platform.shared.domain.model.commands;

public record MarkAlertUnreadCommand(Long alertId, Long adminUserId) {
}
