package com.spottrack.platform.maintenance.application.internal.commandservices;

import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.maintenance.application.commandServices.SparePartCommandService;
import com.spottrack.platform.maintenance.domain.model.aggregates.SparePart;
import com.spottrack.platform.maintenance.domain.model.commands.AdjustSparePartStock;
import com.spottrack.platform.maintenance.domain.model.commands.ChangeSparePartMinimumLevel;
import com.spottrack.platform.maintenance.domain.model.commands.CreateSparePart;
import com.spottrack.platform.maintenance.domain.model.commands.RaiseLowStockAlert;
import com.spottrack.platform.maintenance.domain.model.commands.RegisterSparePartUsage;
import com.spottrack.platform.maintenance.domain.model.commands.RestockSparePart;
import com.spottrack.platform.maintenance.domain.model.entities.SparePartMovement;
import com.spottrack.platform.maintenance.domain.model.valueobjects.LowStockAlertOutcome;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TechnicalTicketId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TicketStatus;
import com.spottrack.platform.maintenance.domain.repositories.SparePartMovementRepository;
import com.spottrack.platform.maintenance.domain.repositories.SparePartRepository;
import com.spottrack.platform.maintenance.domain.repositories.TechnicalTicketRepository;
import com.spottrack.platform.maintenance.interfaces.events.SparePartBelowMinimumIntegrationEvent;
import com.spottrack.platform.shared.application.commandservices.AlertCommandService;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.domain.model.aggregates.Alert;
import com.spottrack.platform.shared.domain.model.commands.CreateAlertCommand;
import com.spottrack.platform.shared.domain.model.valueobjects.AlertSeverity;
import com.spottrack.platform.shared.domain.model.valueobjects.AlertSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.function.Function;

@Service
@Slf4j
public class SparePartCommandServiceImpl implements SparePartCommandService {

    private static final String RESOURCE = "SparePart";
    private static final int MAX_BRANCH_NAME_IN_MESSAGE = 60;

    private final SparePartRepository sparePartRepository;
    private final SparePartMovementRepository movementRepository;
    private final TechnicalTicketRepository ticketRepository;
    private final GymContextFacade gymContextFacade;
    private final IamContextFacade iamContextFacade;
    private final AlertCommandService alertCommandService;
    private final ApplicationEventPublisher eventPublisher;

    public SparePartCommandServiceImpl(SparePartRepository sparePartRepository,
                                       SparePartMovementRepository movementRepository,
                                       TechnicalTicketRepository ticketRepository,
                                       GymContextFacade gymContextFacade,
                                       IamContextFacade iamContextFacade,
                                       AlertCommandService alertCommandService,
                                       ApplicationEventPublisher eventPublisher) {
        this.sparePartRepository = sparePartRepository;
        this.movementRepository = movementRepository;
        this.ticketRepository = ticketRepository;
        this.gymContextFacade = gymContextFacade;
        this.iamContextFacade = iamContextFacade;
        this.alertCommandService = alertCommandService;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional
    public Result<SparePart, ApplicationError> handle(CreateSparePart command) {
        SparePart sparePart;
        try {
            sparePart = new SparePart(command.gymId(), command.branchId(), command.name(), command.initialQuantity(),
                    command.minimumLevel());
        } catch (IllegalArgumentException e) {
            return Result.failure(ApplicationError.validationError("sparePart", e.getMessage()));
        }
        if (sparePartRepository.existsByBranchIdAndName(sparePart.getBranchId(), sparePart.getName())) {
            return Result.failure(duplicateName(sparePart.getName()));
        }
        var saved = sparePartRepository.save(sparePart);
        if (saved.getQuantityOnHand() > 0) {
            movementRepository.save(SparePartMovement.restock(saved.getSparePartId().uuid(), saved.getQuantityOnHand(),
                    saved.getQuantityOnHand(), command.adminUserId(), "Initial stock"));
        }
        return Result.success(saved);
    }

    @Override
    @Transactional
    public Result<SparePart, ApplicationError> handle(RestockSparePart command) {
        return locked(command.sparePartId(), part -> {
            if (command.quantity() < 1) {
                return Result.failure(ApplicationError.validationError("quantity", "The quantity must be at least 1"));
            }
            part.restock(command.quantity());
            var saved = sparePartRepository.save(part);
            movementRepository.save(SparePartMovement.restock(command.sparePartId(), command.quantity(),
                    saved.getQuantityOnHand(), command.adminUserId(), null));
            return Result.success(saved);
        });
    }

    @Override
    @Transactional
    public Result<SparePart, ApplicationError> handle(AdjustSparePartStock command) {
        return locked(command.sparePartId(), part -> {
            if (command.reason() == null || command.reason().isBlank()) {
                return Result.failure(ApplicationError.validationError("reason", "An adjustment needs a reason"));
            }
            if (command.delta() == 0) {
                return Result.failure(ApplicationError.validationError("delta", "The adjustment must not be zero"));
            }
            if (part.getQuantityOnHand() + command.delta() < 0) {
                return Result.failure(ApplicationError.conflict(RESOURCE, "The adjustment would leave a negative "
                        + "stock: " + part.getQuantityOnHand() + " unit(s) are in stock"));
            }
            part.adjust(command.delta());
            var saved = sparePartRepository.save(part);
            movementRepository.save(SparePartMovement.adjustment(command.sparePartId(), command.delta(),
                    saved.getQuantityOnHand(), command.adminUserId(), command.reason().trim()));
            return Result.success(saved);
        });
    }

    @Override
    @Transactional
    public Result<SparePart, ApplicationError> handle(ChangeSparePartMinimumLevel command) {
        return locked(command.sparePartId(), part -> {
            if (command.minimumLevel() < 0) {
                return Result.failure(ApplicationError.validationError("minimumLevel",
                        "The minimum level must not be negative"));
            }
            part.changeMinimumLevel(command.minimumLevel());
            return Result.success(sparePartRepository.save(part));
        });
    }

    @Override
    @Transactional
    public Result<SparePartMovement, ApplicationError> handle(RegisterSparePartUsage command) {
        if (command.quantity() < 1) {
            return Result.failure(ApplicationError.validationError("quantity", "The quantity must be at least 1"));
        }
        var ticket = ticketRepository.findById(new TechnicalTicketId(command.ticketId()));
        if (ticket.isEmpty()) {
            return Result.failure(ApplicationError.notFound("Ticket", command.ticketId()));
        }
        if (ticket.get().getTicketStatus() != TicketStatus.IN_PROGRESS) {
            return Result.failure(ApplicationError.businessRuleViolation("SparePartUsage",
                    "Spare parts can only be used on a ticket in progress, this one is "
                            + ticket.get().getTicketStatus()));
        }
        var equipmentId = ticket.get().getEquipmentId();
        Optional<String> branchId = gymContextFacade.resolveBranchIdForEquipment(equipmentId);
        if (branchId.isEmpty()) {
            return Result.failure(ApplicationError.businessRuleViolation("SparePartUsage",
                    "The equipment of the ticket is not placed in a branch, so there is no stock to take from"));
        }

        var found = sparePartRepository.findByIdForUpdate(new SparePartId(command.sparePartId()));
        if (found.isEmpty()) {
            return Result.failure(ApplicationError.notFound(RESOURCE, command.sparePartId()));
        }
        var part = found.get();
        if (!part.getBranchId().equals(branchId.get())) {
            return Result.failure(ApplicationError.businessRuleViolation("SparePartUsage",
                    "The spare part belongs to another branch than the equipment of the ticket"));
        }
        if (!part.hasEnough(command.quantity())) {
            return Result.failure(ApplicationError.conflict(RESOURCE, "Not enough stock of " + part.getName() + ": "
                    + part.getQuantityOnHand() + " unit(s) available, " + command.quantity() + " requested"));
        }

        var alertRequired = part.deduct(command.quantity());
        var saved = sparePartRepository.save(part);
        var movement = movementRepository.save(SparePartMovement.usage(command.sparePartId(), command.quantity(),
                saved.getQuantityOnHand(), command.ticketId(), command.userId()));
        if (alertRequired) {
            eventPublisher.publishEvent(new SparePartBelowMinimumIntegrationEvent(command.sparePartId(),
                    saved.getGymId(), saved.getBranchId(), saved.getName(), saved.getQuantityOnHand(),
                    saved.getMinimumLevel(), command.ticketId(), equipmentId));
        }
        return Result.success(movement);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Result<LowStockAlertOutcome, ApplicationError> handle(RaiseLowStockAlert command) {
        var found = sparePartRepository.findByIdForUpdate(new SparePartId(command.sparePartId()));
        if (found.isEmpty()) {
            return Result.failure(ApplicationError.notFound(RESOURCE, command.sparePartId()));
        }
        var part = found.get();
        if (!part.needsLowStockAlert()) {
            return Result.success(LowStockAlertOutcome.NOT_PENDING);
        }
        var adminUserId = gymContextFacade.fetchAdminUserIdByGymId(part.getGymId());
        if (adminUserId == 0L) {
            log.warn("Gym {} has no admin user: the low stock alert for spare part {} was not created.",
                    part.getGymId(), part.getSparePartId().uuid());
            return Result.success(LowStockAlertOutcome.NO_ADMIN);
        }
        if (!iamContextFacade.shouldNotify(adminUserId, AlertSeverity.WARNING)) {
            log.info("Admin {} has muted WARNING alerts: the low stock alert for spare part {} was not created. "
                    + "The part stays flagged as low stock in the inventory.", adminUserId, part.getSparePartId().uuid());
            return Result.success(LowStockAlertOutcome.MUTED_BY_ADMIN);
        }
        var branchName = gymContextFacade.findBranchName(part.getBranchId()).orElse("unknown branch");
        var message = messageOf(part, branchName);
        ApplicationError failure = null;
        try {
            var created = alertCommandService.handle(new CreateAlertCommand(adminUserId, command.equipmentId(),
                    AlertSeverity.WARNING, AlertSource.INVENTORY, message));
            if (created instanceof Result.Failure<Alert, ApplicationError> f) {
                failure = f.error();
            }
        } catch (RuntimeException e) {
            failure = ApplicationError.unexpected("Low stock alert", rootCauseOf(e));
        }
        if (failure != null) {
            log.error("The low stock alert for spare part {} (ticket {}) was NOT created and the part stays unmarked, "
                    + "so the next usage will try again while the stock is at or below the minimum. Reason: {}",
                    part.getSparePartId().uuid(), command.ticketId(), failure);
            return Result.failure(failure);
        }
        part.markLowStockAlertRaised();
        sparePartRepository.save(part);
        log.info("Low stock alert created for admin {} on spare part {} ({} left).", adminUserId,
                part.getSparePartId().uuid(), part.getQuantityOnHand());
        return Result.success(LowStockAlertOutcome.CREATED);
    }

    /** The shape of the message is read by the web app to title the alert. */
    static String messageOf(SparePart part, String branchName) {
        var branch = branchName.length() > MAX_BRANCH_NAME_IN_MESSAGE
                ? branchName.substring(0, MAX_BRANCH_NAME_IN_MESSAGE - 1) + "…" : branchName;
        return "Low stock of \"%s\" at \"%s\": %d unit(s) left, minimum level %d."
                .formatted(part.getName(), branch, part.getQuantityOnHand(), part.getMinimumLevel());
    }

    private static String rootCauseOf(Throwable error) {
        if (error instanceof UnexpectedRollbackException) {
            return "the database rejected the alert insert and its transaction was rolled back (the SQL error is logged "
                    + "just before this line; \"Data truncated for column 'source'\" means alerts.source lacks "
                    + "INVENTORY: run the ALTER TABLE in docs/spare-parts-stock-policy.md)";
        }
        var root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }

    private Result<SparePart, ApplicationError> locked(String sparePartId,
                                                        Function<SparePart, Result<SparePart, ApplicationError>> action) {
        var found = sparePartRepository.findByIdForUpdate(new SparePartId(sparePartId));
        if (found.isEmpty()) {
            return Result.failure(ApplicationError.notFound(RESOURCE, sparePartId));
        }
        return action.apply(found.get());
    }

    private static ApplicationError duplicateName(String name) {
        return ApplicationError.conflict(RESOURCE, "The branch already has a spare part named " + name);
    }
}
