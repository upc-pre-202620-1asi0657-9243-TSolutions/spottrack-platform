package com.spottrack.platform.analytics.domain.model.valueobjects;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Per-machine usage, investment and maintenance of a gym over a window, plus the gym totals.
 *
 * @param underusedRate machines below this utilization % are UNDERUSED
 * @param saturatedRate machines at or above this utilization % are SATURATED
 */
public record EquipmentPerformanceReport(String gymId, String gymName, LocalDate from, LocalDate to,
                                         int openingHour, int closingHour,
                                         double underusedRate, double saturatedRate,
                                         Totals totals, List<EquipmentPerformance> equipment) {

    public EquipmentPerformanceReport {
        equipment = List.copyOf(equipment);
    }

    /**
     * @param purchaseValue              purchase prices added up per currency
     * @param maintenanceCostPerUsageHour total maintenance cost ÷ total hours of use, null when there was no use
     */
    public record Totals(int equipmentCount, double usageMinutes, double previousUsageMinutes, Double usageChangePercent,
                         int sessionCount, int underusedCount, int saturatedCount, int unusedCount,
                         List<CurrencyAmount> purchaseValue,
                         BigDecimal maintenanceCost, BigDecimal correctiveCost, BigDecimal preventiveCost,
                         int completedMaintenances, int sparePartUnits, int ticketsOpened, int openTickets,
                         BigDecimal maintenanceCostPerUsageHour) {

        public Totals {
            purchaseValue = List.copyOf(purchaseValue);
        }
    }
}
