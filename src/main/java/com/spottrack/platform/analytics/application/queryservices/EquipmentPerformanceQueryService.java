package com.spottrack.platform.analytics.application.queryservices;

import com.spottrack.platform.analytics.domain.model.queries.GetEquipmentPerformanceQuery;
import com.spottrack.platform.analytics.domain.model.valueobjects.EquipmentPerformanceReport;

public interface EquipmentPerformanceQueryService {
    EquipmentPerformanceReport handle(GetEquipmentPerformanceQuery query);
}
