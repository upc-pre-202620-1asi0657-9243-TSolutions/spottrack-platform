package com.spottrack.platform.maintenance.application.queryservices;

import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.queries.GetMaintenanceBlocksQuery;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockId;

import java.util.List;
import java.util.Optional;

public interface MaintenanceBlockQueryService {

    List<MaintenanceBlock> handle(GetMaintenanceBlocksQuery query);

    Optional<MaintenanceBlock> findById(MaintenanceBlockId id);
}
