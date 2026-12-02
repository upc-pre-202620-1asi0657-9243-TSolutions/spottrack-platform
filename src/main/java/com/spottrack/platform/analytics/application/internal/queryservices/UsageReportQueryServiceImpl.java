package com.spottrack.platform.analytics.application.internal.queryservices;

import com.spottrack.platform.analytics.application.queryservices.UsageAnalyticsQueryService;
import com.spottrack.platform.analytics.application.queryservices.UsageReportQueryService;
import com.spottrack.platform.analytics.domain.model.queries.GetUsageHeatmapQuery;
import com.spottrack.platform.analytics.domain.model.queries.GetUsageReportQuery;
import com.spottrack.platform.analytics.domain.model.valueobjects.UsageReport;
import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.shared.application.time.GymClock;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

@Service
public class UsageReportQueryServiceImpl implements UsageReportQueryService {

    private final UsageAnalyticsQueryService usageAnalyticsQueryService;
    private final GymContextFacade gymContextFacade;
    private final GymClock gymClock;

    public UsageReportQueryServiceImpl(UsageAnalyticsQueryService usageAnalyticsQueryService,
                                       GymContextFacade gymContextFacade,
                                       GymClock gymClock) {
        this.usageAnalyticsQueryService = usageAnalyticsQueryService;
        this.gymContextFacade = gymContextFacade;
        this.gymClock = gymClock;
    }

    @Override
    public UsageReport handle(GetUsageReportQuery query) {
        var heatmap = usageAnalyticsQueryService.handle(
                new GetUsageHeatmapQuery(query.gymId(), query.branchId(), query.from(), query.to()));

        var equipment = query.branchId() != null
                ? gymContextFacade.findEquipmentSnapshotsByBranchId(query.branchId())
                : gymContextFacade.findEquipmentSnapshotsByGymId(query.gymId());
        Map<String, String> equipmentNames = new HashMap<>();
        for (EquipmentSnapshot e : equipment) {
            equipmentNames.put(e.equipmentId(), e.equipmentName());
        }

        var gymName = gymContextFacade.findGymName(query.gymId()).orElse(null);
        var branchName = query.branchId() != null
                ? gymContextFacade.findBranchName(query.branchId()).orElse(null)
                : null;
        return new UsageReport(gymName, branchName, gymClock.nowInGym(), heatmap, equipmentNames);
    }
}
