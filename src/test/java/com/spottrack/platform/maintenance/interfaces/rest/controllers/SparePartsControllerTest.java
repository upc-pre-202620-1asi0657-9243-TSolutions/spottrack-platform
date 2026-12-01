package com.spottrack.platform.maintenance.interfaces.rest.controllers;

import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.maintenance.application.commandServices.SparePartCommandService;
import com.spottrack.platform.maintenance.application.queryservices.SparePartQueryService;
import com.spottrack.platform.maintenance.application.queryservices.TechnicalTicketQueryService;
import com.spottrack.platform.maintenance.application.queryservices.TechnicianQueryService;
import com.spottrack.platform.maintenance.domain.model.aggregates.SparePart;
import com.spottrack.platform.maintenance.domain.model.aggregates.TechnicalTicket;
import com.spottrack.platform.maintenance.domain.model.aggregates.Technician;
import com.spottrack.platform.maintenance.domain.model.commands.CreateSparePart;
import com.spottrack.platform.maintenance.domain.model.commands.RegisterSparePartUsage;
import com.spottrack.platform.maintenance.domain.model.entities.SparePartMovement;
import com.spottrack.platform.maintenance.domain.model.queries.GetSparePartsByBranchQuery;
import com.spottrack.platform.maintenance.domain.model.queries.GetTechnicianByUserIdQuery;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TechnicalTicketId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TicketPriority;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TicketType;
import com.spottrack.platform.maintenance.interfaces.rest.resources.AdjustSparePartStockResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.CreateSparePartResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.RegisterSparePartUsageResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.RestockSparePartResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.SparePartResource;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SparePartsControllerTest {

    private static final Long ADMIN_ID = 42L;
    private static final Long TECH_USER_ID = 77L;
    private static final String TECH_ID = "tech-1";
    private static final String BRANCH = "branch-1";
    private static final String GYM = "gym-1";
    private static final String EQUIPMENT = "eq-1";
    private static final String TICKET = "ticket-1";

    private final SparePartCommandService commands = mock(SparePartCommandService.class);
    private final SparePartQueryService queries = mock(SparePartQueryService.class);
    private final TechnicalTicketQueryService ticketQueries = mock(TechnicalTicketQueryService.class);
    private final TechnicianQueryService technicianQueries = mock(TechnicianQueryService.class);
    private final GymContextFacade gym = mock(GymContextFacade.class);
    private final IamContextFacade iam = mock(IamContextFacade.class);
    private SparePartsController controller;

    private final Authentication admin = new UsernamePasswordAuthenticationToken("admin@gym.com", null,
            List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
    private final Authentication technician = new UsernamePasswordAuthenticationToken("tech@gym.com", null,
            List.of(new SimpleGrantedAuthority("ROLE_TECHNICIAN")));

    @BeforeEach
    void setUp() {
        controller = new SparePartsController(commands, queries, ticketQueries, technicianQueries, gym, iam);
        when(iam.fetchUserIdByUsername("admin@gym.com")).thenReturn(Optional.of(ADMIN_ID));
        when(iam.fetchUserIdByUsername("tech@gym.com")).thenReturn(Optional.of(TECH_USER_ID));
        when(gym.resolveGymIdForBranch(BRANCH)).thenReturn(Optional.of(GYM));
        when(gym.resolveGymIdForEquipment(EQUIPMENT)).thenReturn(Optional.of(GYM));
        when(gym.resolveBranchIdForEquipment(EQUIPMENT)).thenReturn(Optional.of(BRANCH));
        when(gym.isGymOwnedByAdmin(GYM, ADMIN_ID)).thenReturn(true);
        when(technicianQueries.handle(new GetTechnicianByUserIdQuery(TECH_USER_ID)))
                .thenReturn(Optional.of(new Technician(TECH_ID, "Maria", TECH_USER_ID, ADMIN_ID)));
        aTicketAssignedTo(TECH_ID);
    }

    private void aTicketAssignedTo(String technicianId) {
        when(ticketQueries.findById(new TechnicalTicketId(TICKET))).thenReturn(Optional.of(new TechnicalTicket(TICKET,
                "m-1", EQUIPMENT, technicianId, "d", TicketPriority.MEDIUM, TicketType.CORRECTIVE, "IN_PROGRESS",
                "IN_PROGRESS", LocalDateTime.now(), LocalDateTime.now())));
    }

    private static SparePart part() {
        return new SparePart("p-1", GYM, BRANCH, "Banda", 3, 3, false);
    }

    private void thePartExists() {
        when(queries.findById(new SparePartId("p-1"))).thenReturn(Optional.of(part()));
    }

    private static String code(org.springframework.http.ResponseEntity<?> response) {
        return ((com.spottrack.platform.shared.interfaces.rest.resources.ErrorResource) response.getBody()).code();
    }

    @Test
    void adminEndpointsAreAdminOnlyAndTicketEndpointsAreForAdminAndTechnician() {
        var ticketEndpoints = List.of("availableForTicket", "usagesOfTicket", "registerUsage");
        for (var method : SparePartsController.class.getDeclaredMethods()) {
            if (!java.lang.reflect.Modifier.isPublic(method.getModifiers())) continue;
            var expected = ticketEndpoints.contains(method.getName()) ? "hasAnyRole('ADMIN','TECHNICIAN')" : "hasRole('ADMIN')";
            assertEquals(expected, method.getAnnotation(PreAuthorize.class).value(), method.getName());
        }
    }

    @Test
    void createReturns201AndCreatesInTheBranchOfAnOwnGym() {
        when(commands.handle(any(CreateSparePart.class))).thenReturn(Result.success(part()));
        var response = controller.create(admin, new CreateSparePartResource(BRANCH, "Banda", 4, 3));
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        var body = assertInstanceOf(SparePartResource.class, response.getBody());
        assertTrue(body.lowStock());
        var command = ArgumentCaptor.forClass(CreateSparePart.class);
        verify(commands).handle(command.capture());
        assertEquals(GYM, command.getValue().gymId());
        assertEquals(ADMIN_ID, command.getValue().adminUserId());
    }

    @Test
    void createInABranchOfAnotherGymIsForbiddenAndTheMissingBranchIs404() {
        when(gym.isGymOwnedByAdmin(GYM, ADMIN_ID)).thenReturn(false);
        assertEquals(HttpStatus.FORBIDDEN, controller.create(admin, new CreateSparePartResource(BRANCH, "Banda", 4, 3)).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.create(admin, new CreateSparePartResource("nope", "Banda", 4, 3)).getStatusCode());
        verify(commands, never()).handle(any(CreateSparePart.class));
    }

    @Test
    void createRequiresBranchAndMinimumAndReports409ForADuplicateRaceFromTheDatabase() {
        assertEquals(HttpStatus.BAD_REQUEST, controller.create(admin, new CreateSparePartResource(null, "Banda", 4, 3)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, controller.create(admin, new CreateSparePartResource(BRANCH, "Banda", 4, null)).getStatusCode());
        when(commands.handle(any(CreateSparePart.class))).thenThrow(new DataIntegrityViolationException("uk_spare_parts_branch_name"));
        assertEquals(HttpStatus.CONFLICT, controller.create(admin, new CreateSparePartResource(BRANCH, "Banda", 4, 3)).getStatusCode());
    }

    @Test
    void listShowsLowStockWithoutDependingOnAlertPreferences() {
        when(queries.handle(new GetSparePartsByBranchQuery(BRANCH))).thenReturn(List.of(part()));
        var response = controller.listByBranch(admin, BRANCH);
        var body = (List<?>) response.getBody();
        assertTrue(((SparePartResource) body.get(0)).lowStock());
        verify(iam, never()).shouldNotify(any(), any());
    }

    @Test
    void listOfAnotherGymsBranchIsForbidden() {
        when(gym.isGymOwnedByAdmin(GYM, ADMIN_ID)).thenReturn(false);
        assertEquals(HttpStatus.FORBIDDEN, controller.listByBranch(admin, BRANCH).getStatusCode());
    }

    @Test
    void restockAndAdjustOfAPartOfAnotherGymAreForbiddenAndOfAMissingPartAre404() {
        thePartExists();
        when(gym.isGymOwnedByAdmin(GYM, ADMIN_ID)).thenReturn(false);
        assertEquals(HttpStatus.FORBIDDEN, controller.restock(admin, "p-1", new RestockSparePartResource(2)).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.adjust(admin, "p-1", new AdjustSparePartStockResource(-1, "conteo")).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.restock(admin, "missing", new RestockSparePartResource(2)).getStatusCode());
    }

    @Test
    void adjustPassesTheReasonAndTheAdminAndMapsTheConflictTo409() {
        thePartExists();
        when(commands.handle(any(com.spottrack.platform.maintenance.domain.model.commands.AdjustSparePartStock.class)))
                .thenReturn(Result.failure(ApplicationError.conflict("SparePart", "negative")));
        var response = controller.adjust(admin, "p-1", new AdjustSparePartStockResource(-9, "conteo"));
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("SPAREPART_CONFLICT", code(response));
    }

    @Test
    void theAssignedTechnicianRegistersAUsageWith201() {
        var movement = SparePartMovement.usage("p-1", 1, 3, TICKET, TECH_USER_ID);
        when(commands.handle(any(RegisterSparePartUsage.class))).thenReturn(Result.success(movement));
        var response = controller.registerUsage(technician, TICKET, new RegisterSparePartUsageResource("p-1", null));
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        var command = ArgumentCaptor.forClass(RegisterSparePartUsage.class);
        verify(commands).handle(command.capture());
        assertEquals(1, command.getValue().quantity(), "the quantity defaults to 1");
        assertEquals(TECH_USER_ID, command.getValue().userId());
    }

    @Test
    void aTechnicianOfAnotherTicketIsForbiddenAndNothingIsDeducted() {
        aTicketAssignedTo("someone-else");
        var response = controller.registerUsage(technician, TICKET, new RegisterSparePartUsageResource("p-1", 1));
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        verify(commands, never()).handle(any(RegisterSparePartUsage.class));
        assertEquals(HttpStatus.FORBIDDEN, controller.usagesOfTicket(technician, TICKET).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controller.availableForTicket(technician, TICKET).getStatusCode());
    }

    @Test
    void aUserWithoutTechnicianProfileIsForbidden() {
        when(technicianQueries.handle(new GetTechnicianByUserIdQuery(TECH_USER_ID))).thenReturn(Optional.empty());
        assertEquals(HttpStatus.FORBIDDEN, controller.registerUsage(technician, TICKET, new RegisterSparePartUsageResource("p-1", 1)).getStatusCode());
    }

    @Test
    void anAdminOfAnotherGymCannotUseTheTicketAndAnUnknownTicketIs404() {
        when(gym.isGymOwnedByAdmin(GYM, ADMIN_ID)).thenReturn(false);
        assertEquals(HttpStatus.FORBIDDEN, controller.registerUsage(admin, TICKET, new RegisterSparePartUsageResource("p-1", 1)).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.registerUsage(admin, "nope", new RegisterSparePartUsageResource("p-1", 1)).getStatusCode());
    }

    @Test
    void usageRejectionsKeepTheirStatus() {
        when(commands.handle(any(RegisterSparePartUsage.class)))
                .thenReturn(Result.failure(ApplicationError.conflict("SparePart", "Not enough stock")))
                .thenReturn(Result.failure(ApplicationError.businessRuleViolation("SparePartUsage", "not in progress")));
        assertEquals(HttpStatus.CONFLICT, controller.registerUsage(technician, TICKET, new RegisterSparePartUsageResource("p-1", 5)).getStatusCode());
        assertEquals(422, controller.registerUsage(technician, TICKET, new RegisterSparePartUsageResource("p-1", 1)).getStatusCode().value());
    }

    @Test
    void theTicketPartListIsTheStockOfTheTicketsBranch() {
        when(queries.handle(new GetSparePartsByBranchQuery(BRANCH))).thenReturn(List.of(part()));
        var response = controller.availableForTicket(technician, TICKET);
        assertEquals(1, ((List<?>) response.getBody()).size());
    }
}
