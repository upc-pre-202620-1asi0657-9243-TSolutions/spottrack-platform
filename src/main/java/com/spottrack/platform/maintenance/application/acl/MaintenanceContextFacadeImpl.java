package com.spottrack.platform.maintenance.application.acl;

import com.spottrack.platform.maintenance.application.commandServices.MaintenanceCommandService;
import com.spottrack.platform.maintenance.domain.model.commands.CreateTechnician;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartMovementType;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TicketStatus;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities.TechnicalTicketPersistenceEntity;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories.MaintenanceLogJpaRepository;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories.SparePartMovementJpaRepository;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories.TechnicalTicketJpaRepository;
import com.spottrack.platform.maintenance.interfaces.acl.MaintenanceActivitySnapshot;
import com.spottrack.platform.maintenance.interfaces.acl.MaintenanceContextFacade;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.application.time.GymClock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class MaintenanceContextFacadeImpl implements MaintenanceContextFacade {

    private final MaintenanceCommandService maintenanceCommandService;
    private final TechnicalTicketJpaRepository technicalTicketJpaRepository;
    private final MaintenanceLogJpaRepository maintenanceLogJpaRepository;
    private final SparePartMovementJpaRepository sparePartMovementJpaRepository;
    private final GymClock gymClock;

    public MaintenanceContextFacadeImpl(MaintenanceCommandService maintenanceCommandService) {
        this(maintenanceCommandService, null, null, null, null);
    }

    @Autowired
    public MaintenanceContextFacadeImpl(MaintenanceCommandService maintenanceCommandService,
                                        TechnicalTicketJpaRepository technicalTicketJpaRepository,
                                        MaintenanceLogJpaRepository maintenanceLogJpaRepository,
                                        SparePartMovementJpaRepository sparePartMovementJpaRepository,
                                        GymClock gymClock) {
        this.maintenanceCommandService = maintenanceCommandService;
        this.technicalTicketJpaRepository = technicalTicketJpaRepository;
        this.maintenanceLogJpaRepository = maintenanceLogJpaRepository;
        this.sparePartMovementJpaRepository = sparePartMovementJpaRepository;
        this.gymClock = gymClock;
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

    /** Completion logs are stamped with the storage wall clock; GymClock turns them into instants. */
    @Override
    public MaintenanceActivitySnapshot findMaintenanceActivity(Collection<String> equipmentIds) {
        if (technicalTicketJpaRepository == null || equipmentIds == null || equipmentIds.isEmpty()) {
            return MaintenanceActivitySnapshot.empty();
        }
        var tickets = technicalTicketJpaRepository.findByEquipmentIdIn(equipmentIds);
        if (tickets.isEmpty()) {
            return MaintenanceActivitySnapshot.empty();
        }
        Map<String, TechnicalTicketPersistenceEntity> byTicketId = tickets.stream()
                .collect(Collectors.toMap(TechnicalTicketPersistenceEntity::getTicketId, Function.identity(), (a, b) -> a));

        var ticketSnapshots = tickets.stream()
                .map(t -> new MaintenanceActivitySnapshot.Ticket(t.getTicketId(), t.getEquipmentId(), t.getType().name(),
                        TicketStatus.RESOLVED.name().equals(t.getTicketStatus()),
                        t.getCreatedAt() != null ? t.getCreatedAt().toInstant() : null))
                .toList();

        var completions = maintenanceLogJpaRepository.findByTicketIdIn(byTicketId.keySet()).stream()
                .map(log -> {
                    var ticket = byTicketId.get(log.getTicketId());
                    return new MaintenanceActivitySnapshot.Completion(log.getTicketId(), ticket.getEquipmentId(),
                            ticket.getType().name(), log.getCost(), gymClock.instantOfStorage(log.getCompletedAt()));
                })
                .toList();

        var partUsages = sparePartMovementJpaRepository
                .findByTicketIdInAndType(byTicketId.keySet(), SparePartMovementType.USAGE).stream()
                .map(movement -> new MaintenanceActivitySnapshot.PartUsage(movement.getTicketId(),
                        byTicketId.get(movement.getTicketId()).getEquipmentId(),
                        Math.abs(movement.getQuantity()), movement.getOccurredAt()))
                .toList();

        return new MaintenanceActivitySnapshot(ticketSnapshots, completions, partUsages);
    }
}
