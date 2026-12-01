package com.spottrack.platform.maintenance.application.acl;

import com.spottrack.platform.maintenance.application.commandServices.MaintenanceCommandService;
import com.spottrack.platform.maintenance.domain.model.commands.CreateTechnician;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TicketStatus;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities.TechnicalTicketPersistenceEntity;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories.TechnicalTicketJpaRepository;
import com.spottrack.platform.maintenance.interfaces.acl.MaintenanceContextFacade;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class MaintenanceContextFacadeImpl implements MaintenanceContextFacade {

    private final MaintenanceCommandService maintenanceCommandService;
    private final TechnicalTicketJpaRepository technicalTicketJpaRepository;

    public MaintenanceContextFacadeImpl(MaintenanceCommandService maintenanceCommandService) {
        this(maintenanceCommandService, null);
    }

    @Autowired
    public MaintenanceContextFacadeImpl(MaintenanceCommandService maintenanceCommandService,
                                        TechnicalTicketJpaRepository technicalTicketJpaRepository) {
        this.maintenanceCommandService = maintenanceCommandService;
        this.technicalTicketJpaRepository = technicalTicketJpaRepository;
    }

    @Override
    public Result<String, ApplicationError> provisionTechnician(Long userId, Long adminUserId, String name) {
        return switch (maintenanceCommandService.handle(new CreateTechnician(name, userId, adminUserId))) {
            case Result.Success<?, ApplicationError> s ->
                    Result.success(((com.spottrack.platform.maintenance.domain.model.aggregates.Technician) s.value())
                            .getTechnicianId().uuid());
            case Result.Failure<?, ApplicationError> f -> Result.failure(f.error());
        };
    }

    @Override
    public Set<String> findEquipmentIdsWithOpenTickets() {
        if (technicalTicketJpaRepository == null) {
            return Collections.emptySet();
        }
        return technicalTicketJpaRepository.findByTicketStatusNot(TicketStatus.RESOLVED.name()).stream()
                .map(TechnicalTicketPersistenceEntity::getEquipmentId)
                .collect(Collectors.toSet());
    }
}
