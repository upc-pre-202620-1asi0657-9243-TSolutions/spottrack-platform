package com.spottrack.platform.analytics.application.acl;

import com.spottrack.platform.analytics.application.queryservices.UsageAnalyticsQueryService;
import com.spottrack.platform.analytics.domain.model.queries.GetUsageHeatmapQuery;
import com.spottrack.platform.analytics.domain.model.valueobjects.EquipmentUsage;
import com.spottrack.platform.analytics.interfaces.acl.AnalyticsContextFacade;
import com.spottrack.platform.analytics.interfaces.acl.DemandSnapshot;
import com.spottrack.platform.shared.application.time.GymClock;
import org.springframework.stereotype.Service;

@Service
public class AnalyticsContextFacadeImpl implements AnalyticsContextFacade {

    private final UsageAnalyticsQueryService usageAnalyticsQueryService;
    private final GymClock gymClock;

    public AnalyticsContextFacadeImpl(UsageAnalyticsQueryService usageAnalyticsQueryService, GymClock gymClock) {
        this.usageAnalyticsQueryService = usageAnalyticsQueryService;
        this.gymClock = gymClock;
    }

    @Override
    public DemandSnapshot fetchDemand(String gymId, String branchId, int weeks) {
        if (weeks < 1) {
            throw new IllegalArgumentException("weeks must be at least 1");
        }
        var to = gymClock.todayInGym().minusDays(1);
        var from = to.minusDays(weeks * 7L - 1);
        var heatmap = usageAnalyticsQueryService.handle(new GetUsageHeatmapQuery(gymId, branchId, from, to));
        var slots = heatmap.hourlyByDay().stream()
                .map(s -> new DemandSnapshot.Slot(s.dayOfWeek(), s.hour(), s.occupancyRate()))
                .toList();
        var sessions = heatmap.equipment().stream().mapToInt(EquipmentUsage::sessionCount).sum();
        return new DemandSnapshot(slots, sessions, heatmap.openingHour(), heatmap.closingHour());
    }
}
