package com.spottrack.platform.analytics.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record EquipmentPerformanceResource(String gymId, String gymName, LocalDate from, LocalDate to,
                                           int openingHour, int closingHour,
                                           ThresholdsResource thresholds,
                                           TotalsResource totals,
                                           List<EquipmentResource> equipment) {

    public record ThresholdsResource(
            @Schema(description = "Machines below this utilization % are UNDERUSED") double underusedRate,
            @Schema(description = "Machines at or above this utilization % are SATURATED") double saturatedRate) {
    }

    public record AmountResource(String currency, BigDecimal amount) {
    }

    public record TotalsResource(int equipmentCount,
                                 @Schema(description = "Minutes of real use in the window") double usageMinutes,
                                 @Schema(description = "Minutes of real use in the window of equal length right before") double previousUsageMinutes,
                                 @Schema(description = "% change against the previous window, null when it had no use", nullable = true) Double usageChangePercent,
                                 int sessionCount, int underusedCount, int saturatedCount,
                                 @Schema(description = "Machines with no use at all in the window") int unusedCount,
                                 @Schema(description = "Purchase prices added up per currency") List<AmountResource> purchaseValue,
                                 @Schema(description = "Cost registered on the completion logs closed in the window (no currency is recorded with it)") BigDecimal maintenanceCost,
                                 BigDecimal correctiveCost, BigDecimal preventiveCost,
                                 int completedMaintenances,
                                 @Schema(description = "Spare part units taken from stock in the window (spare parts have no price)") int sparePartUnits,
                                 int ticketsOpened,
                                 @Schema(description = "Tickets still unresolved now") int openTickets,
                                 @Schema(description = "maintenanceCost ÷ hours of use, null when there was no use", nullable = true) BigDecimal maintenanceCostPerUsageHour) {
    }

    public record EquipmentResource(String equipmentId, String equipmentName, String model, String status,
                                    String branchId, String branchName, String zoneId, String zoneName,
                                    double usageMinutes, double previousUsageMinutes,
                                    @Schema(nullable = true) Double usageChangePercent,
                                    int sessionCount,
                                    @Schema(description = "% of the window's opening minutes the machine was in use") double utilizationRate,
                                    @Schema(allowableValues = {"UNDERUSED", "BALANCED", "SATURATED"}) String classification,
                                    @Schema(nullable = true) AmountResource purchasePrice,
                                    BigDecimal maintenanceCost, BigDecimal correctiveCost, BigDecimal preventiveCost,
                                    int completedMaintenances, int sparePartUnits, int ticketsOpened, int openTickets,
                                    @Schema(nullable = true) BigDecimal maintenanceCostPerUsageHour) {
    }
}
