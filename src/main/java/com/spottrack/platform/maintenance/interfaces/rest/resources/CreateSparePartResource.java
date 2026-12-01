package com.spottrack.platform.maintenance.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "A spare part to start tracking in one branch")
public record CreateSparePartResource(
        @Schema(description = "Branch identifier (UUID)") String branchId,
        @Schema(description = "Name of the part, unique within the branch (up to 80 characters)", example = "Treadmill belt") String name,
        @Schema(description = "Units in stock now; 0 when omitted", example = "10", nullable = true) Integer initialQuantity,
        @Schema(description = "Minimum safety level: the restock alert fires when the stock is at or below it", example = "3") Integer minimumLevel
) {}
