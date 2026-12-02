package com.spottrack.platform.analytics.application.internal.queryservices;

import com.spottrack.platform.analytics.application.queryservices.EquipmentPerformanceQueryService;
import com.spottrack.platform.analytics.application.queryservices.UsageAnalyticsQueryService;
import com.spottrack.platform.analytics.domain.model.queries.GetEquipmentPerformanceQuery;
import com.spottrack.platform.analytics.domain.model.queries.GetUsageHeatmapQuery;
import com.spottrack.platform.analytics.domain.model.valueobjects.CurrencyAmount;
import com.spottrack.platform.analytics.domain.model.valueobjects.EquipmentPerformance;
import com.spottrack.platform.analytics.domain.model.valueobjects.EquipmentPerformanceReport;
import com.spottrack.platform.analytics.domain.model.valueobjects.EquipmentUsage;
import com.spottrack.platform.analytics.domain.model.valueobjects.UsageClassification;
import com.spottrack.platform.gym.interfaces.acl.BranchSnapshot;
import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.gym.interfaces.acl.ZoneSnapshot;
import com.spottrack.platform.maintenance.interfaces.acl.MaintenanceActivitySnapshot;
import com.spottrack.platform.maintenance.interfaces.acl.MaintenanceContextFacade;
import com.spottrack.platform.shared.application.time.GymClock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Per-machine usage, investment and maintenance of a gym, built only from recorded data:
 * <ul>
 *   <li>Usage, sessions and utilization come from the usage heatmap (real sensor sessions); the previous window
 *       has the same length and ends the day before {@code from}.</li>
 *   <li>A machine is UNDERUSED below {@code spottrack.analytics.relocation.low-demand-rate} and SATURATED at or
 *       above {@code spottrack.analytics.relocation.saturated-rate}, the same rates the relocation insights use.</li>
 *   <li>Purchase price is the one the machine was registered with; totals are kept per currency.</li>
 *   <li>Maintenance cost is the cost registered on the completion logs closed in the window, split by the type of
 *       their ticket. Spare parts have no unit price, so they are reported as units taken from stock.</li>
 *   <li>Maintenance cost per usage hour divides that cost by the hours of use in the same window.</li>
 * </ul>
 * There is no revenue or downtime-cost data in the platform, so no ROI or loss figure is produced.
 * Decommissioned machines are left out, like in the heatmap.
 */
@Service
public class EquipmentPerformanceQueryServiceImpl implements EquipmentPerformanceQueryService {

    private static final String CORRECTIVE = "CORRECTIVE";
    private static final String PREVENTIVE = "PREVENTIVE";

    private final UsageAnalyticsQueryService usageAnalyticsQueryService;
    private final GymContextFacade gymContextFacade;
    private final MaintenanceContextFacade maintenanceContextFacade;
    private final GymClock gymClock;
    private final double underusedRate;
    private final double saturatedRate;

    public EquipmentPerformanceQueryServiceImpl(UsageAnalyticsQueryService usageAnalyticsQueryService,
                                                GymContextFacade gymContextFacade,
                                                MaintenanceContextFacade maintenanceContextFacade,
                                                GymClock gymClock,
                                                @Value("${spottrack.analytics.relocation.low-demand-rate:20}") double underusedRate,
                                                @Value("${spottrack.analytics.relocation.saturated-rate:50}") double saturatedRate) {
        if (underusedRate < 0 || saturatedRate > 100 || underusedRate >= saturatedRate) {
            throw new IllegalArgumentException("Utilization rates must satisfy 0 <= low-demand-rate < saturated-rate <= 100");
        }
        this.usageAnalyticsQueryService = usageAnalyticsQueryService;
        this.gymContextFacade = gymContextFacade;
        this.maintenanceContextFacade = maintenanceContextFacade;
        this.gymClock = gymClock;
        this.underusedRate = underusedRate;
        this.saturatedRate = saturatedRate;
    }

    @Override
    public EquipmentPerformanceReport handle(GetEquipmentPerformanceQuery query) {
        var current = usageAnalyticsQueryService.handle(
                new GetUsageHeatmapQuery(query.gymId(), null, query.from(), query.to()));
        var days = ChronoUnit.DAYS.between(query.from(), query.to()) + 1;
        var previous = usageAnalyticsQueryService.handle(
                new GetUsageHeatmapQuery(query.gymId(), null, query.from().minusDays(days), query.from().minusDays(1)));
        Map<String, Double> previousMinutes = previous.equipment().stream()
                .collect(Collectors.toMap(EquipmentUsage::equipmentId, EquipmentUsage::activeMinutes, Double::sum));

        Map<String, EquipmentSnapshot> snapshots = gymContextFacade.findEquipmentSnapshotsByGymId(query.gymId()).stream()
                .collect(Collectors.toMap(EquipmentSnapshot::equipmentId, Function.identity(), (a, b) -> a));
        Map<String, ZoneSnapshot> zones = gymContextFacade.findZoneSnapshotsByGymId(query.gymId()).stream()
                .collect(Collectors.toMap(ZoneSnapshot::zoneId, Function.identity(), (a, b) -> a));
        Map<String, BranchSnapshot> branches = gymContextFacade.findBranchSnapshotsByGymId(query.gymId()).stream()
                .collect(Collectors.toMap(BranchSnapshot::branchId, Function.identity(), (a, b) -> a));

        var equipmentIds = current.equipment().stream().map(EquipmentUsage::equipmentId).toList();
        var activity = maintenanceContextFacade.findMaintenanceActivity(equipmentIds);
        var windowStart = gymClock.toInstant(query.from().atStartOfDay());
        var windowEnd = gymClock.toInstant(query.to().plusDays(1).atStartOfDay());
        var maintenance = maintenanceByEquipment(activity, windowStart, windowEnd);

        var rows = current.equipment().stream()
                .map(usage -> row(usage, snapshots.get(usage.equipmentId()), zones, branches,
                        previousMinutes.getOrDefault(usage.equipmentId(), 0.0),
                        maintenance.getOrDefault(usage.equipmentId(), MaintenanceFigures.NONE)))
                .sorted(Comparator.comparing(EquipmentPerformance::utilizationRate)
                        .thenComparing(EquipmentPerformance::equipmentName, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(EquipmentPerformance::equipmentId))
                .toList();

        var gymName = gymContextFacade.findGymName(query.gymId()).orElse(null);
        return new EquipmentPerformanceReport(query.gymId(), gymName, query.from(), query.to(),
                current.openingHour(), current.closingHour(), underusedRate, saturatedRate, totals(rows), rows);
    }

    private EquipmentPerformance row(EquipmentUsage usage, EquipmentSnapshot snapshot, Map<String, ZoneSnapshot> zones,
                                     Map<String, BranchSnapshot> branches, double previousMinutes,
                                     MaintenanceFigures maintenance) {
        var zone = usage.zoneId() != null ? zones.get(usage.zoneId()) : null;
        var branch = zone != null && zone.branchId() != null ? branches.get(zone.branchId()) : null;
        var price = snapshot != null && snapshot.purchasePrice() != null
                ? new CurrencyAmount(snapshot.purchasePrice().currency(), money(snapshot.purchasePrice().amount()))
                : null;
        return new EquipmentPerformance(usage.equipmentId(),
                snapshot != null ? snapshot.equipmentName() : null,
                snapshot != null ? snapshot.model() : null,
                snapshot != null ? snapshot.status() : null,
                branch != null ? branch.branchId() : null, branch != null ? branch.name() : null,
                usage.zoneId(), zone != null ? zone.name() : null,
                usage.activeMinutes(), round(previousMinutes), changePercent(usage.activeMinutes(), previousMinutes),
                usage.sessionCount(), usage.utilizationRate(),
                UsageClassification.of(usage.utilizationRate(), underusedRate, saturatedRate),
                price,
                money(maintenance.corrective().add(maintenance.preventive())),
                money(maintenance.corrective()), money(maintenance.preventive()),
                maintenance.completions(), maintenance.partUnits(), maintenance.ticketsOpened(), maintenance.openTickets(),
                perUsageHour(maintenance.corrective().add(maintenance.preventive()), usage.activeMinutes()));
    }

    private static EquipmentPerformanceReport.Totals totals(List<EquipmentPerformance> rows) {
        double usage = rows.stream().mapToDouble(EquipmentPerformance::usageMinutes).sum();
        double previous = rows.stream().mapToDouble(EquipmentPerformance::previousUsageMinutes).sum();
        var corrective = sum(rows, EquipmentPerformance::correctiveCost);
        var preventive = sum(rows, EquipmentPerformance::preventiveCost);
        var cost = corrective.add(preventive);

        Map<String, BigDecimal> purchaseValue = new TreeMap<>();
        rows.stream().map(EquipmentPerformance::purchasePrice).filter(p -> p != null)
                .forEach(p -> purchaseValue.merge(p.currency(), p.amount(), BigDecimal::add));

        return new EquipmentPerformanceReport.Totals(rows.size(), round(usage), round(previous), changePercent(usage, previous),
                rows.stream().mapToInt(EquipmentPerformance::sessionCount).sum(),
                count(rows, UsageClassification.UNDERUSED), count(rows, UsageClassification.SATURATED),
                (int) rows.stream().filter(r -> r.usageMinutes() == 0).count(),
                purchaseValue.entrySet().stream().map(e -> new CurrencyAmount(e.getKey(), money(e.getValue()))).toList(),
                money(cost), money(corrective), money(preventive),
                rows.stream().mapToInt(EquipmentPerformance::completedMaintenances).sum(),
                rows.stream().mapToInt(EquipmentPerformance::sparePartUnits).sum(),
                rows.stream().mapToInt(EquipmentPerformance::ticketsOpened).sum(),
                rows.stream().mapToInt(EquipmentPerformance::openTickets).sum(),
                perUsageHour(cost, usage));
    }

    /** Completion costs and part usages inside [start, end); open tickets regardless of the window. */
    private static Map<String, MaintenanceFigures> maintenanceByEquipment(MaintenanceActivitySnapshot activity,
                                                                          Instant start, Instant end) {
        Map<String, MaintenanceFigures> result = new HashMap<>();
        for (var completion : activity.completions()) {
            if (!within(completion.completedAt(), start, end) || completion.cost() == null) continue;
            var corrective = CORRECTIVE.equals(completion.type()) ? completion.cost() : BigDecimal.ZERO;
            var preventive = PREVENTIVE.equals(completion.type()) ? completion.cost() : BigDecimal.ZERO;
            result.merge(completion.equipmentId(), new MaintenanceFigures(corrective, preventive, 1, 0, 0, 0),
                    MaintenanceFigures::plus);
        }
        for (var usage : activity.partUsages()) {
            if (!within(usage.occurredAt(), start, end)) continue;
            result.merge(usage.equipmentId(), new MaintenanceFigures(BigDecimal.ZERO, BigDecimal.ZERO, 0, usage.units(), 0, 0),
                    MaintenanceFigures::plus);
        }
        for (var ticket : activity.tickets()) {
            var opened = within(ticket.openedAt(), start, end) ? 1 : 0;
            var open = ticket.resolved() ? 0 : 1;
            if (opened == 0 && open == 0) continue;
            result.merge(ticket.equipmentId(), new MaintenanceFigures(BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, opened, open),
                    MaintenanceFigures::plus);
        }
        return result;
    }

    private static boolean within(Instant instant, Instant start, Instant end) {
        return instant != null && !instant.isBefore(start) && instant.isBefore(end);
    }

    private static Double changePercent(double current, double previous) {
        return previous > 0 ? round((current - previous) / previous * 100) : null;
    }

    private static BigDecimal perUsageHour(BigDecimal cost, double usageMinutes) {
        if (usageMinutes <= 0) return null;
        return cost.multiply(BigDecimal.valueOf(60)).divide(BigDecimal.valueOf(usageMinutes), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal sum(List<EquipmentPerformance> rows, Function<EquipmentPerformance, BigDecimal> field) {
        return rows.stream().map(field).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static int count(List<EquipmentPerformance> rows, UsageClassification classification) {
        return (int) rows.stream().filter(r -> r.classification() == classification).count();
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }

    private record MaintenanceFigures(BigDecimal corrective, BigDecimal preventive, int completions, int partUnits,
                                      int ticketsOpened, int openTickets) {
        static final MaintenanceFigures NONE = new MaintenanceFigures(BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, 0, 0);

        MaintenanceFigures plus(MaintenanceFigures other) {
            return new MaintenanceFigures(corrective.add(other.corrective), preventive.add(other.preventive),
                    completions + other.completions, partUnits + other.partUnits,
                    ticketsOpened + other.ticketsOpened, openTickets + other.openTickets);
        }
    }
}
