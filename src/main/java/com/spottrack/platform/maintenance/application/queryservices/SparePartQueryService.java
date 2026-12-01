package com.spottrack.platform.maintenance.application.queryservices;

import com.spottrack.platform.maintenance.domain.model.aggregates.SparePart;
import com.spottrack.platform.maintenance.domain.model.entities.SparePartMovement;
import com.spottrack.platform.maintenance.domain.model.queries.GetSparePartMovementsQuery;
import com.spottrack.platform.maintenance.domain.model.queries.GetSparePartUsagesByTicketQuery;
import com.spottrack.platform.maintenance.domain.model.queries.GetSparePartsByBranchQuery;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartId;

import java.util.List;
import java.util.Optional;

public interface SparePartQueryService {

    List<SparePart> handle(GetSparePartsByBranchQuery query);

    List<SparePartMovement> handle(GetSparePartMovementsQuery query);

    List<SparePartMovement> handle(GetSparePartUsagesByTicketQuery query);

    Optional<SparePart> findById(SparePartId id);
}
