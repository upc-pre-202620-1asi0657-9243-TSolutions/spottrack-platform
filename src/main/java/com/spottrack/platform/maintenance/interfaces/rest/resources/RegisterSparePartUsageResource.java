package com.spottrack.platform.maintenance.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "A spare part used while repairing the ticket's equipment")
public record RegisterSparePartUsageResource(
        @Schema(description = "Spare part identifier (UUID), from the branch's stock") String sparePartId,
        @Schema(description = "Units used, at least 1; 1 when omitted", example = "1", nullable = true) Integer quantity
) {}
