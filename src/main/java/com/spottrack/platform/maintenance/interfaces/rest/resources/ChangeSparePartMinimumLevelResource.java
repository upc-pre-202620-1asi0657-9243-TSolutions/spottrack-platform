package com.spottrack.platform.maintenance.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "The new minimum safety level of a spare part")
public record ChangeSparePartMinimumLevelResource(
        @Schema(description = "Minimum level, 0 or more", example = "4") Integer minimumLevel
) {}
