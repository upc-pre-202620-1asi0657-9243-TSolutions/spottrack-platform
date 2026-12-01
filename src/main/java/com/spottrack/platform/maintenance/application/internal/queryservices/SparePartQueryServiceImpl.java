package com.spottrack.platform.maintenance.application.internal.queryservices;

import com.spottrack.platform.maintenance.application.queryservices.SparePartQueryService;
import com.spottrack.platform.maintenance.domain.model.aggregates.SparePart;
import com.spottrack.platform.maintenance.domain.model.entities.SparePartMovement;
import com.spottrack.platform.maintenance.domain.model.queries.GetSparePartMovementsQuery;
import com.spottrack.platform.maintenance.domain.model.queries.GetSparePartUsagesByTicketQuery;
import com.spottrack.platform.maintenance.domain.model.queries.GetSparePartsByBranchQuery;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartId;
import com.spottrack.platform.maintenance.domain.repositories.SparePartMovementRepository;
import com.spottrack.platform.maintenance.domain.repositories.SparePartRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class SparePartQueryServiceImpl implements SparePartQueryService {

    private final SparePartRepository sparePartRepository;
    private final SparePartMovementRepository movementRepository;

    public SparePartQueryServiceImpl(SparePartRepository sparePartRepository,
                                     SparePartMovementRepository movementRepository) {
        this.sparePartRepository = sparePartRepository;
        this.movementRepository = movementRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SparePart> handle(GetSparePartsByBranchQuery query) {
        return sparePartRepository.findByBranchId(query.branchId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<SparePartMovement> handle(GetSparePartMovementsQuery query) {
        return movementRepository.findBySparePartId(query.sparePartId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<SparePartMovement> handle(GetSparePartUsagesByTicketQuery query) {
        return movementRepository.findUsagesByTicketId(query.ticketId());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SparePart> findById(SparePartId id) {
        return sparePartRepository.findById(id);
    }
}
