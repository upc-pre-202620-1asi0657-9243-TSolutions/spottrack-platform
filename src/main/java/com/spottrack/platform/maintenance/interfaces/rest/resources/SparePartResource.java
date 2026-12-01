package com.spottrack.platform.maintenance.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "The stock of a spare part in a branch")
public record SparePartResource(
        @Schema(description = "Spare part identifier (UUID)") String sparePartId,
        @Schema(description = "Branch identifier (UUID)") String branchId,
        @Schema(description = "Name of the part", example = "Treadmill belt") String name,
        @Schema(description = "Units in stock", example = "4") int quantityOnHand,
        @Schema(description = "Minimum safety level", example = "3") int minimumLevel,
        @Schema(description = "True while the stock is at or below the minimum level, whether or not the alert was shown") boolean lowStock
) {}
