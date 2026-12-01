package com.spottrack.platform.maintenance.application.internal.commandservices;

import com.spottrack.platform.analytics.interfaces.acl.AnalyticsContextFacade;
import com.spottrack.platform.analytics.interfaces.acl.DemandSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.maintenance.application.commandServices.BlockScheduleFailure;
import com.spottrack.platform.maintenance.application.commandServices.MaintenanceBlockCommandService;
import com.spottrack.platform.maintenance.application.internal.blocking.BlockEquipmentGateway;
import com.spottrack.platform.maintenance.application.internal.blocking.BlockTransitionGuard;
import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.commands.CancelMaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.commands.ScheduleMaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.valueobjects.DemandProfile;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockStatus;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SlotOccupancy;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TimeInterval;
import com.spottrack.platform.maintenance.domain.repositories.MaintenanceBlockRepository;
import com.spottrack.platform.maintenance.domain.services.MaintenanceBlockingPolicy;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.application.time.GymClock;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.temporal.ChronoUnit;

@Service
public class MaintenanceBlockCommandServiceImpl implements MaintenanceBlockCommandService {

    private final MaintenanceBlockRepository blockRepository;
    private final MaintenanceBlockingPolicy policy;
    private final GymContextFacade gymContextFacade;
    private final AnalyticsContextFacade analyticsContextFacade;
    private final BlockEquipmentGateway equipment;
    private final BlockTransitionGuard guard;
    private final GymClock clock;
    private final int historyWeeks;

    public MaintenanceBlockCommandServiceImpl(MaintenanceBlockRepository blockRepository,
                                              MaintenanceBlockingPolicy policy,
                                              GymContextFacade gymContextFacade,
                                              AnalyticsContextFacade analyticsContextFacade,
                                              BlockEquipmentGateway equipment,
                                              BlockTransitionGuard guard,
                                              GymClock clock,
                                              @Value("${spottrack.maintenance.blocking.history-weeks:4}") int historyWeeks) {
        this.blockRepository = blockRepository;
        this.policy = policy;
        this.gymContextFacade = gymContextFacade;
        this.analyticsContextFacade = analyticsContextFacade;
        this.equipment = equipment;
        this.guard = guard;
        this.clock = clock;
        this.historyWeeks = historyWeeks;
    }

    @Override
    public Result<MaintenanceBlock, BlockScheduleFailure> handle(ScheduleMaintenanceBlock command) {
        return guard.withLock(() -> schedule(command));
    }

    private Result<MaintenanceBlock, BlockScheduleFailure> schedule(ScheduleMaintenanceBlock command) {
        if (command.start() == null || command.end() == null) {
            return rejected(ApplicationError.validationError("interval", "start and end are required"));
        }
        if (!command.end().isAfter(command.start())) {
            return rejected(ApplicationError.validationError("interval", "The block must end after it starts"));
        }
        if (command.start().isBefore(clock.nowInGym().truncatedTo(ChronoUnit.MINUTES))) {
            return rejected(ApplicationError.validationError("start", "The block cannot start in the past"));
        }

        var snapshot = gymContextFacade.findEquipmentSnapshotById(command.equipmentId());
        if (snapshot.isEmpty()) {
            return rejected(ApplicationError.notFound("Equipment", command.equipmentId()));
        }
        if (snapshot.get().status() == EquipmentStatus.DECOMMISSIONED) {
            return rejected(ApplicationError.businessRuleViolation("MaintenanceBlock",
                    "A decommissioned equipment cannot be blocked"));
        }
        var gymId = gymContextFacade.resolveGymIdForEquipment(command.equipmentId());
        if (gymId.isEmpty()) {
            return rejected(ApplicationError.notFound("Gym", command.equipmentId()));
        }
        var branchId = gymContextFacade.resolveBranchIdForEquipment(command.equipmentId()).orElse(null);

        var demand = analyticsContextFacade.fetchDemand(gymId.get(), branchId, historyWeeks);
        var requested = new TimeInterval(command.start(), command.end());
        if (!policy.withinOpeningHours(requested, demand.openingHour(), demand.closingHour())) {
            return rejected(ApplicationError.validationError("interval", "The block must fit within one day's opening hours ("
                    + demand.openingHour() + ":00-" + demand.closingHour() + ":00)"));
        }

        var startsAt = clock.toInstant(command.start());
        var endsAt = clock.toInstant(command.end());
        if (!blockRepository.findOpenOverlapping(command.equipmentId(), startsAt, endsAt).isEmpty()) {
            return rejected(ApplicationError.conflict("MaintenanceBlock",
                    "The equipment already has a maintenance block overlapping that interval"));
        }

        var peak = policy.peakHoursOf(profileOf(demand));
        var touched = policy.peakSlotsTouched(requested, peak);
        if (!touched.isEmpty()) {
            var alternatives = policy.alternatives(requested, peak, demand.openingHour(), demand.closingHour(),
                    clock.nowInGym(), candidate -> isFree(command.equipmentId(), candidate));
            return Result.failure(new BlockScheduleFailure.PeakHoursTouched(peak.source(), touched, alternatives));
        }

        var block = new MaintenanceBlock(command.equipmentId(), command.adminUserId(), command.reason(), startsAt, endsAt);
        return Result.success(blockRepository.save(block));
    }

    @Override
    public Result<MaintenanceBlock, ApplicationError> handle(CancelMaintenanceBlock command) {
        return guard.withLock(() -> cancel(command));
    }

    private Result<MaintenanceBlock, ApplicationError> cancel(CancelMaintenanceBlock command) {
        var found = blockRepository.findById(new MaintenanceBlockId(command.blockId()));
        if (found.isEmpty()) {
            return Result.failure(ApplicationError.notFound("MaintenanceBlock", command.blockId()));
        }
        var block = found.get();
        if (!block.getStatus().isOpen()) {
            return Result.failure(ApplicationError.conflict("MaintenanceBlock",
                    "The block is already " + block.getStatus() + " and cannot be cancelled"));
        }
        var wasActive = block.getStatus() == MaintenanceBlockStatus.ACTIVE;
        var owned = block.isCausedUnavailability();
        block.cancel();
        var saved = blockRepository.save(block);
        if (wasActive) {
            equipment.releaseIfStillOurs(block.getEquipmentId(), owned);
        }
        return Result.success(saved);
    }

    private boolean isFree(String equipmentId, TimeInterval candidate) {
        return blockRepository.findOpenOverlapping(equipmentId, clock.toInstant(candidate.start()),
                clock.toInstant(candidate.end())).isEmpty();
    }

    private static DemandProfile profileOf(DemandSnapshot demand) {
        return new DemandProfile(demand.slots().stream()
                .map(s -> new SlotOccupancy(s.day(), s.hour(), s.occupancyRate())).toList(),
                demand.sessionCount(), demand.openingHour(), demand.closingHour());
    }

    private static Result<MaintenanceBlock, BlockScheduleFailure> rejected(ApplicationError error) {
        return Result.failure(new BlockScheduleFailure.Rejected(error));
    }
}
