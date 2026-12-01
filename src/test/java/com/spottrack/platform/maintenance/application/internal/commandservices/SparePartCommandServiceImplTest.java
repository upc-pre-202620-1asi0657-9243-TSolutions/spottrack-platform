package com.spottrack.platform.maintenance.application.internal.commandservices;

import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.maintenance.application.internal.eventhandlers.SparePartLowStockAlertEventHandler;
import com.spottrack.platform.maintenance.domain.model.aggregates.SparePart;
import com.spottrack.platform.maintenance.domain.model.aggregates.TechnicalTicket;
import com.spottrack.platform.maintenance.domain.model.commands.AdjustSparePartStock;
import com.spottrack.platform.maintenance.domain.model.commands.ChangeSparePartMinimumLevel;
import com.spottrack.platform.maintenance.domain.model.commands.CreateSparePart;
import com.spottrack.platform.maintenance.domain.model.commands.RaiseLowStockAlert;
import com.spottrack.platform.maintenance.domain.model.commands.RegisterSparePartUsage;
import com.spottrack.platform.maintenance.domain.model.commands.RestockSparePart;
import com.spottrack.platform.maintenance.domain.model.valueobjects.LowStockAlertOutcome;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartMovementType;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TechnicalTicketId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TicketPriority;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TicketType;
import com.spottrack.platform.maintenance.domain.repositories.TechnicalTicketRepository;
import com.spottrack.platform.maintenance.interfaces.events.SparePartBelowMinimumIntegrationEvent;
import com.spottrack.platform.shared.application.commandservices.AlertCommandService;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.domain.model.aggregates.Alert;
import com.spottrack.platform.shared.domain.model.commands.CreateAlertCommand;
import com.spottrack.platform.shared.domain.model.valueobjects.AlertSeverity;
import com.spottrack.platform.shared.domain.model.valueobjects.AlertSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SparePartCommandServiceImplTest {

    private static final String GYM = "gym-1";
    private static final String BRANCH = "branch-1";
    private static final String EQUIPMENT = "eq-1";
    private static final String TICKET = "ticket-1";
    private static final Long ADMIN = 7L;

    private final InMemorySparePartRepository parts = new InMemorySparePartRepository();
    private final InMemorySparePartMovementRepository movements = new InMemorySparePartMovementRepository();
    private final TechnicalTicketRepository tickets = mock(TechnicalTicketRepository.class);
    private final GymContextFacade gym = mock(GymContextFacade.class);
    private final IamContextFacade iam = mock(IamContextFacade.class);
    private final AlertCommandService alerts = mock(AlertCommandService.class);
    private final List<SparePartBelowMinimumIntegrationEvent> published = new ArrayList<>();
    private SparePartCommandServiceImpl service;
    private SparePartLowStockAlertEventHandler handler;

    @BeforeEach
    void setUp() {
        service = new SparePartCommandServiceImpl(parts, movements, tickets, gym, iam, alerts,
                event -> published.add((SparePartBelowMinimumIntegrationEvent) event));
        handler = new SparePartLowStockAlertEventHandler(service);
        when(gym.resolveBranchIdForEquipment(EQUIPMENT)).thenReturn(Optional.of(BRANCH));
        when(gym.fetchAdminUserIdByGymId(GYM)).thenReturn(ADMIN);
        when(gym.findBranchName(BRANCH)).thenReturn(Optional.of("Sede Centro"));
        when(iam.shouldNotify(ADMIN, AlertSeverity.WARNING)).thenReturn(true);
        when(alerts.handle(any(CreateAlertCommand.class))).thenReturn(Result.success(anAlert()));
        ticketIs("IN_PROGRESS");
    }

    private static Alert anAlert() {
        return new Alert(1L, ADMIN, EQUIPMENT, AlertSeverity.WARNING, AlertSource.INVENTORY, "m", false, null, null, new Date());
    }

    private void ticketIs(String status) {
        when(tickets.findById(new TechnicalTicketId(TICKET))).thenReturn(Optional.of(new TechnicalTicket(TICKET, "m-1",
                EQUIPMENT, "tech-1", "d", TicketPriority.MEDIUM, TicketType.CORRECTIVE, status, "IN_PROGRESS",
                LocalDateTime.now(), LocalDateTime.now())));
    }

    private SparePart createPart(String name, int quantity, int minimum) {
        return ((Result.Success<SparePart, ApplicationError>) service.handle(
                new CreateSparePart(GYM, BRANCH, name, quantity, minimum, ADMIN))).value();
    }

    private SparePart stored(SparePart part) {
        return parts.findById(part.getSparePartId()).orElseThrow();
    }

    private Result<?, ApplicationError> use(SparePart part, int quantity) {
        return service.handle(new RegisterSparePartUsage(TICKET, part.getSparePartId().uuid(), quantity, 9L));
    }

    /** What AFTER_COMMIT does in the application: hand the published events to the listener. */
    private void deliverEvents() {
        var pending = List.copyOf(published);
        published.clear();
        pending.forEach(handler::on);
    }

    private static String code(Result<?, ApplicationError> result) {
        return assertInstanceOf(Result.Failure.class, result) instanceof Result.Failure<?, ?> f
                ? ((ApplicationError) f.error()).code() : null;
    }

    // --- usage ---

    @Test
    void aUsageDeductsOneUnitAndRecordsTheMovement() {
        var part = createPart("Banda", 5, 2);
        assertInstanceOf(Result.Success.class, use(part, 1));
        assertEquals(4, stored(part).getQuantityOnHand());
        var usage = movements.findUsagesByTicketId(TICKET).get(0);
        assertEquals(SparePartMovementType.USAGE, usage.getType());
        assertEquals(-1, usage.getQuantity());
        assertEquals(4, usage.getQuantityAfter());
        assertTrue(published.isEmpty());
    }

    @Test
    void insufficientStockIsAConflictAndLeavesTheStockIntact() {
        var part = createPart("Banda", 2, 1);
        assertEquals("SPAREPART_CONFLICT", code(use(part, 3)));
        assertEquals(2, stored(part).getQuantityOnHand());
        assertTrue(movements.findUsagesByTicketId(TICKET).isEmpty());
        assertTrue(published.isEmpty());
    }

    @Test
    void theQuantityMustBeAtLeastOne() {
        var part = createPart("Banda", 5, 1);
        assertEquals("VALIDATION_ERROR", code(use(part, 0)));
        assertEquals(5, stored(part).getQuantityOnHand());
    }

    @Test
    void onlyTicketsInProgressAcceptUsages() {
        var part = createPart("Banda", 5, 1);
        for (var status : List.of("OPEN", "RESOLVED", "MODIFIED")) {
            ticketIs(status);
            assertEquals("BUSINESS_RULE_VIOLATION", code(use(part, 1)), status);
        }
        assertEquals(5, stored(part).getQuantityOnHand());
    }

    @Test
    void unknownTicketOrPartAreNotFound() {
        var part = createPart("Banda", 5, 1);
        when(tickets.findById(new TechnicalTicketId("nope"))).thenReturn(Optional.empty());
        assertEquals("TICKET_NOT_FOUND", code(service.handle(
                new RegisterSparePartUsage("nope", part.getSparePartId().uuid(), 1, 9L))));
        assertEquals("SPAREPART_NOT_FOUND", code(service.handle(
                new RegisterSparePartUsage(TICKET, "missing", 1, 9L))));
    }

    @Test
    void aPartOfAnotherBranchCannotBeUsed() {
        var other = ((Result.Success<SparePart, ApplicationError>) service.handle(
                new CreateSparePart(GYM, "branch-2", "Banda", 5, 1, ADMIN))).value();
        assertEquals("BUSINESS_RULE_VIOLATION", code(use(other, 1)));
        assertEquals(5, stored(other).getQuantityOnHand());
    }

    @Test
    void equipmentOutsideAnyBranchHasNoStockToTakeFrom() {
        var part = createPart("Banda", 5, 1);
        when(gym.resolveBranchIdForEquipment(EQUIPMENT)).thenReturn(Optional.empty());
        assertEquals("BUSINESS_RULE_VIOLATION", code(use(part, 1)));
    }

    // --- when the alert is due ---

    @Test
    void theUsageThatReachesTheMinimumPublishesTheEventAndTheAlertNamesTheEquipmentPartAndBranch() {
        var part = createPart("Banda", 4, 3);
        use(part, 1);
        assertEquals(1, published.size());
        deliverEvents();

        var command = ArgumentCaptor.forClass(CreateAlertCommand.class);
        verify(alerts).handle(command.capture());
        assertEquals(ADMIN, command.getValue().adminUserId());
        assertEquals(EQUIPMENT, command.getValue().equipmentId());
        assertEquals(AlertSeverity.WARNING, command.getValue().severity());
        assertEquals(AlertSource.INVENTORY, command.getValue().source());
        assertEquals("Low stock of \"Banda\" at \"Sede Centro\": 3 unit(s) left, minimum level 3.",
                command.getValue().message());
        assertTrue(stored(part).isLowStockAlertRaised());
    }

    @Test
    void onceTheAlertExistsFurtherUsagesDoNotCreateAnother() {
        var part = createPart("Banda", 6, 3);
        use(part, 3);
        deliverEvents();
        use(part, 1);
        deliverEvents();
        use(part, 1);
        deliverEvents();
        verify(alerts, times(1)).handle(any(CreateAlertCommand.class));
        assertEquals(1, stored(part).getQuantityOnHand());
    }

    @Test
    void aFailedAlertDoesNotUndoTheUsageNorMarksThePartAndTheNextUsageRetries() {
        var part = createPart("Banda", 5, 3);
        when(alerts.handle(any(CreateAlertCommand.class)))
                .thenReturn(Result.failure(ApplicationError.unexpected("Alert creation", "Data truncated for column 'source'")))
                .thenReturn(Result.success(anAlert()));

        assertInstanceOf(Result.Success.class, use(part, 2));
        deliverEvents();
        assertEquals(3, stored(part).getQuantityOnHand(), "the usage stays registered");
        assertEquals(1, movements.findUsagesByTicketId(TICKET).size());
        assertFalse(stored(part).isLowStockAlertRaised(), "no alert was created, so it must not look as sent");

        assertInstanceOf(Result.Success.class, use(part, 1));
        deliverEvents();
        verify(alerts, times(2)).handle(any(CreateAlertCommand.class));
        assertTrue(stored(part).isLowStockAlertRaised());

        use(part, 1);
        deliverEvents();
        verify(alerts, times(2)).handle(any(CreateAlertCommand.class));
    }

    @Test
    void anExceptionWhileCreatingTheAlertIsReportedAsFailureAndLeavesThePartUnmarked() {
        var part = createPart("Banda", 4, 3);
        when(alerts.handle(any(CreateAlertCommand.class)))
                .thenThrow(new IllegalStateException("could not execute statement"));
        use(part, 1);
        deliverEvents();
        assertFalse(stored(part).isLowStockAlertRaised());

        var direct = service.handle(new RaiseLowStockAlert(part.getSparePartId().uuid(), TICKET, EQUIPMENT));
        assertEquals("UNEXPECTED_ERROR", code(direct));
        assertTrue(((ApplicationError) ((Result.Failure<?, ?>) direct).error()).details().contains("could not execute statement"));
    }

    @Test
    void aRolledBackAlertTransactionIsExplainedInTheFailureWithThePointerToTheAlter() {
        var part = createPart("Banda", 4, 3);
        when(alerts.handle(any(CreateAlertCommand.class)))
                .thenThrow(new org.springframework.transaction.UnexpectedRollbackException("rolled back"));
        use(part, 1);
        var direct = service.handle(new RaiseLowStockAlert(part.getSparePartId().uuid(), TICKET, EQUIPMENT));
        var details = ((ApplicationError) ((Result.Failure<?, ?>) direct).error()).details();
        assertTrue(details.contains("Data truncated") && details.contains("ALTER TABLE"), details);
        assertFalse(stored(part).isLowStockAlertRaised());
    }

    @Test
    void anAdminWhoMutedWarningsGetsNoAlertButThePartStaysLowAndPending() {
        when(iam.shouldNotify(ADMIN, AlertSeverity.WARNING)).thenReturn(false);
        var part = createPart("Banda", 4, 3);
        use(part, 1);
        var outcome = service.handle(new RaiseLowStockAlert(part.getSparePartId().uuid(), TICKET, EQUIPMENT));
        assertEquals(LowStockAlertOutcome.MUTED_BY_ADMIN, ((Result.Success<LowStockAlertOutcome, ?>) outcome).value());
        verify(alerts, never()).handle(any(CreateAlertCommand.class));
        assertTrue(stored(part).isLowStock());
        assertFalse(stored(part).isLowStockAlertRaised());
    }

    @Test
    void aGymWithoutAdminCreatesNoAlert() {
        when(gym.fetchAdminUserIdByGymId(GYM)).thenReturn(0L);
        var part = createPart("Banda", 4, 3);
        use(part, 1);
        var outcome = service.handle(new RaiseLowStockAlert(part.getSparePartId().uuid(), TICKET, EQUIPMENT));
        assertEquals(LowStockAlertOutcome.NO_ADMIN, ((Result.Success<LowStockAlertOutcome, ?>) outcome).value());
        verify(alerts, never()).handle(any(CreateAlertCommand.class));
    }

    @Test
    void asksForNothingWhenThePartIsNoLongerPending() {
        var part = createPart("Banda", 9, 3);
        var outcome = service.handle(new RaiseLowStockAlert(part.getSparePartId().uuid(), TICKET, EQUIPMENT));
        assertEquals(LowStockAlertOutcome.NOT_PENDING, ((Result.Success<LowStockAlertOutcome, ?>) outcome).value());
        verify(alerts, never()).handle(any(CreateAlertCommand.class));
    }

    @Test
    void aRestockAboveTheMinimumRearmsSoTheNextCrossingAlertsAgain() {
        var part = createPart("Banda", 4, 3);
        use(part, 1);
        deliverEvents();
        service.handle(new RestockSparePart(part.getSparePartId().uuid(), 10, ADMIN));
        assertFalse(stored(part).isLowStockAlertRaised());
        use(part, 10);
        deliverEvents();
        verify(alerts, times(2)).handle(any(CreateAlertCommand.class));
    }

    // --- admin operations ---

    @Test
    void creatingRecordsTheInitialStockAndRejectsADuplicateNameInTheBranch() {
        var part = createPart("Banda", 5, 2);
        assertEquals(1, movements.findBySparePartId(part.getSparePartId().uuid()).size());
        assertEquals("SPAREPART_CONFLICT", code(service.handle(new CreateSparePart(GYM, BRANCH, "banda", 1, 1, ADMIN))));
        assertEquals("VALIDATION_ERROR", code(service.handle(new CreateSparePart(GYM, BRANCH, " ", 1, 1, ADMIN))));
    }

    @Test
    void restockNeedsAPositiveQuantity() {
        var part = createPart("Banda", 5, 2);
        assertEquals("VALIDATION_ERROR", code(service.handle(new RestockSparePart(part.getSparePartId().uuid(), 0, ADMIN))));
        assertInstanceOf(Result.Success.class, service.handle(new RestockSparePart(part.getSparePartId().uuid(), 3, ADMIN)));
        assertEquals(8, stored(part).getQuantityOnHand());
        assertEquals("SPAREPART_NOT_FOUND", code(service.handle(new RestockSparePart("missing", 1, ADMIN))));
    }

    @Test
    void anAdjustmentNeedsAReasonAndCannotLeaveNegativeStockAndIsAudited() {
        var part = createPart("Banda", 5, 2);
        var id = part.getSparePartId().uuid();
        assertEquals("VALIDATION_ERROR", code(service.handle(new AdjustSparePartStock(id, -1, " ", ADMIN))));
        assertEquals("VALIDATION_ERROR", code(service.handle(new AdjustSparePartStock(id, 0, "conteo", ADMIN))));
        assertEquals("SPAREPART_CONFLICT", code(service.handle(new AdjustSparePartStock(id, -6, "conteo", ADMIN))));
        assertInstanceOf(Result.Success.class, service.handle(new AdjustSparePartStock(id, -2, "conteo físico", ADMIN)));
        assertEquals(3, stored(part).getQuantityOnHand());
        var latest = movements.findBySparePartId(id).get(0);
        assertEquals(SparePartMovementType.ADJUSTMENT, latest.getType());
        assertEquals("conteo físico", latest.getReason());
        assertEquals(ADMIN, latest.getPerformedByUserId());
    }

    @Test
    void changingTheMinimumLevelRejectsNegatives() {
        var part = createPart("Banda", 5, 2);
        assertEquals("VALIDATION_ERROR", code(service.handle(new ChangeSparePartMinimumLevel(part.getSparePartId().uuid(), -1))));
        service.handle(new ChangeSparePartMinimumLevel(part.getSparePartId().uuid(), 4));
        assertEquals(4, stored(part).getMinimumLevel());
        assertEquals(new SparePartId(part.getSparePartId().uuid()), stored(part).getSparePartId());
    }
}
