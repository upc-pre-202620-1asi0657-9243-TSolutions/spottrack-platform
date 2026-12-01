package com.spottrack.platform.maintenance.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Units received into the stock")
public record RestockSparePartResource(
        @Schema(description = "Units to add, at least 1", example = "5") Integer quantity
) {}
