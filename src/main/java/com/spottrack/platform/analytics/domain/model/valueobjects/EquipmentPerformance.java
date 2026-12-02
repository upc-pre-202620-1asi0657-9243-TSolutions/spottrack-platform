package com.spottrack.platform.analytics.domain.model.valueobjects;

import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;

import java.math.BigDecimal;

/**
 * What one machine did in a window, built only from recorded data.
 *
 * @param usageMinutes               minutes of real use (sensor sessions) in the window
 * @param previousUsageMinutes       the same for the window of equal length right before
 * @param usageChangePercent         change against the previous window, null when it had no use to compare with
 * @param utilizationRate            % of the window's opening minutes the machine was in use
 * @param purchasePrice              what the gym paid for it, null when registered without a price
 * @param maintenanceCost            cost of the completion logs closed in the window (no currency is recorded)
 * @param correctiveCost             the part of it spent on corrective tickets
 * @param preventiveCost             the part of it spent on preventive tickets
 * @param completedMaintenances      completion logs closed in the window
 * @param sparePartUnits             spare part units taken from stock for its tickets in the window
 * @param ticketsOpened              tickets opened in the window
 * @param openTickets                tickets still unresolved now
 * @param maintenanceCostPerUsageHour maintenanceCost ÷ hours of use in the window, null when it had no use
 */
public record EquipmentPerformance(String equipmentId, String equipmentName, String model, EquipmentStatus status,
                                   String branchId, String branchName, String zoneId, String zoneName,
                                   double usageMinutes, double previousUsageMinutes, Double usageChangePercent,
                                   int sessionCount, double utilizationRate, UsageClassification classification,
                                   CurrencyAmount purchasePrice,
                                   BigDecimal maintenanceCost, BigDecimal correctiveCost, BigDecimal preventiveCost,
                                   int completedMaintenances, int sparePartUnits, int ticketsOpened, int openTickets,
                                   BigDecimal maintenanceCostPerUsageHour) {
}
