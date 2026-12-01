package com.spottrack.platform.maintenance.domain.model.commands;

public record AdjustSparePartStock(String sparePartId, int delta, String reason, Long adminUserId) {
}
