package com.spottrack.platform.maintenance.application.internal.queryservices;

import com.spottrack.platform.maintenance.application.queryservices.MaintenanceBlockQueryService;
import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.queries.GetMaintenanceBlocksQuery;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockId;
import com.spottrack.platform.maintenance.domain.repositories.MaintenanceBlockRepository;
import com.spottrack.platform.shared.application.time.GymClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class MaintenanceBlockQueryServiceImpl implements MaintenanceBlockQueryService {

    private final MaintenanceBlockRepository blockRepository;
    private final GymClock clock;

    public MaintenanceBlockQueryServiceImpl(MaintenanceBlockRepository blockRepository, GymClock clock) {
        this.blockRepository = blockRepository;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<MaintenanceBlock> handle(GetMaintenanceBlocksQuery query) {
        var from = query.from() == null ? null : query.from().atStartOfDay(clock.zone()).toInstant();
        var to = query.to() == null ? null : query.to().plusDays(1).atStartOfDay(clock.zone()).toInstant();
        return blockRepository.findOverlapping(query.equipmentId(), from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<MaintenanceBlock> findById(MaintenanceBlockId id) {
        return blockRepository.findById(id);
    }
}
