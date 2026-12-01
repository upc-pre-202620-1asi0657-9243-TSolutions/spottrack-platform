package com.spottrack.platform.maintenance.domain.model.commands;

public record RestockSparePart(String sparePartId, int quantity, Long adminUserId) {
}
