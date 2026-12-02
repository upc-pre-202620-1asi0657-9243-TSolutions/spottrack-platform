package com.spottrack.platform.analytics.interfaces.rest.transform;

import com.spottrack.platform.analytics.domain.model.valueobjects.CurrencyAmount;
import com.spottrack.platform.analytics.domain.model.valueobjects.EquipmentPerformance;
import com.spottrack.platform.analytics.domain.model.valueobjects.EquipmentPerformanceReport;
import com.spottrack.platform.analytics.interfaces.rest.resources.EquipmentPerformanceResource;
import com.spottrack.platform.analytics.interfaces.rest.resources.EquipmentPerformanceResource.AmountResource;
import com.spottrack.platform.analytics.interfaces.rest.resources.EquipmentPerformanceResource.EquipmentResource;
import com.spottrack.platform.analytics.interfaces.rest.resources.EquipmentPerformanceResource.ThresholdsResource;
import com.spottrack.platform.analytics.interfaces.rest.resources.EquipmentPerformanceResource.TotalsResource;

public final class EquipmentPerformanceResourceFromValueAssembler {

    private EquipmentPerformanceResourceFromValueAssembler() {
    }

    public static EquipmentPerformanceResource toResourceFromValue(EquipmentPerformanceReport report) {
        var t = report.totals();
        return new EquipmentPerformanceResource(report.gymId(), report.gymName(), report.from(), report.to(),
                report.openingHour(), report.closingHour(),
                new ThresholdsResource(report.underusedRate(), report.saturatedRate()),
                new TotalsResource(t.equipmentCount(), t.usageMinutes(), t.previousUsageMinutes(), t.usageChangePercent(),
                        t.sessionCount(), t.underusedCount(), t.saturatedCount(), t.unusedCount(),
                        t.purchaseValue().stream().map(EquipmentPerformanceResourceFromValueAssembler::amount).toList(),
                        t.maintenanceCost(), t.correctiveCost(), t.preventiveCost(), t.completedMaintenances(),
                        t.sparePartUnits(), t.ticketsOpened(), t.openTickets(), t.maintenanceCostPerUsageHour()),
                report.equipment().stream().map(EquipmentPerformanceResourceFromValueAssembler::equipment).toList());
    }

    private static EquipmentResource equipment(EquipmentPerformance e) {
        return new EquipmentResource(e.equipmentId(), e.equipmentName(), e.model(),
                e.status() != null ? e.status().name() : null,
                e.branchId(), e.branchName(), e.zoneId(), e.zoneName(),
                e.usageMinutes(), e.previousUsageMinutes(), e.usageChangePercent(), e.sessionCount(),
                e.utilizationRate(), e.classification().name(),
                e.purchasePrice() != null ? amount(e.purchasePrice()) : null,
                e.maintenanceCost(), e.correctiveCost(), e.preventiveCost(), e.completedMaintenances(),
                e.sparePartUnits(), e.ticketsOpened(), e.openTickets(), e.maintenanceCostPerUsageHour());
    }

    private static AmountResource amount(CurrencyAmount amount) {
        return new AmountResource(amount.currency(), amount.amount());
    }
}
