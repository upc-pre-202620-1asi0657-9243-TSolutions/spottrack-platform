package com.spottrack.platform.maintenance.domain.model.commands;

public record RaiseLowStockAlert(String sparePartId, String ticketId, String equipmentId) {
}
