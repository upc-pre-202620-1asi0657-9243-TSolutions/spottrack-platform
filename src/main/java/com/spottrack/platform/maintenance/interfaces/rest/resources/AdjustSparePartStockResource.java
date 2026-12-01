package com.spottrack.platform.maintenance.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "A signed correction of the stock, kept in the part's audit ledger")
public record AdjustSparePartStockResource(
        @Schema(description = "Units to add (positive) or remove (negative); never zero and never below an empty stock", example = "-2") Integer delta,
        @Schema(description = "Why the stock is being corrected", example = "Two belts damaged in storage") String reason
) {}
