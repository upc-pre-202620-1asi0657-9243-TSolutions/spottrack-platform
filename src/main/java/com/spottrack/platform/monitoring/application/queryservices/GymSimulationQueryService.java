package com.spottrack.platform.monitoring.application.queryservices;

import com.spottrack.platform.monitoring.domain.model.queries.GetGymSimulationQuery;
import com.spottrack.platform.monitoring.domain.model.queries.GetSimulatedDevicesQuery;
import com.spottrack.platform.monitoring.domain.model.valueobjects.GymSimulationStatus;
import com.spottrack.platform.monitoring.domain.model.valueobjects.SimulatedDevice;

import java.util.List;

public interface GymSimulationQueryService {
    GymSimulationStatus handle(GetGymSimulationQuery query);

    /** Empty when simulation.api-token is not configured. */
    List<SimulatedDevice> handle(GetSimulatedDevicesQuery query);
}
