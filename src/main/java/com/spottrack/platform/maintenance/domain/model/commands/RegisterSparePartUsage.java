package com.spottrack.platform.maintenance.domain.model.commands;

public record RegisterSparePartUsage(String ticketId, String sparePartId, int quantity, Long userId) {
}
