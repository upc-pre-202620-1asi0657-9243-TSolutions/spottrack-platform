package com.spottrack.platform.monitoring.application.queryservices;

import com.spottrack.platform.monitoring.domain.model.aggregates.MotionSensor;
import com.spottrack.platform.monitoring.domain.model.queries.GetAllMotionSensorsQuery;
import com.spottrack.platform.monitoring.domain.model.queries.GetPairedMotionSensorIdsQuery;

import java.util.List;
import java.util.Set;

public interface MotionSensorQueryService {
    List<MotionSensor> handle(GetAllMotionSensorsQuery query);

    Set<String> handle(GetPairedMotionSensorIdsQuery query);
}
