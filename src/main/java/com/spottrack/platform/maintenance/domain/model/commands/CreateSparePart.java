package com.spottrack.platform.maintenance.domain.model.commands;

public record CreateSparePart(String gymId, String branchId, String name, int initialQuantity, int minimumLevel,
                              Long adminUserId) {
}
