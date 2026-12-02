package com.spottrack.platform.gym.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

public record UpdateEquipmentDetailsResource(
        @Schema
        String equipmentName,
        @Schema
        String model,
        @Schema(description = "Brand / manufacturer name")
        String manufacturerId,
        @Schema
        String zoneId,
        @Schema
        String purchaseCurrency,
        @Schema
        BigDecimal purchaseAmount
) {
}
