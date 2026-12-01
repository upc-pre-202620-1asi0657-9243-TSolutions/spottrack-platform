package com.spottrack.platform.maintenance.interfaces.rest.controllers;

import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.maintenance.application.commandServices.BlockScheduleFailure;
import com.spottrack.platform.maintenance.application.commandServices.MaintenanceBlockCommandService;
import com.spottrack.platform.maintenance.application.queryservices.MaintenanceBlockQueryService;
import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.commands.CancelMaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.commands.ScheduleMaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.queries.GetMaintenanceBlocksQuery;
import com.spottrack.platform.maintenance.domain.model.valueobjects.DemandSource;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.PeakHours;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TimeInterval;
import com.spottrack.platform.maintenance.interfaces.rest.resources.MaintenanceBlockResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.PeakHoursBlockedResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.ScheduleMaintenanceBlockResource;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.application.time.GymClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MaintenanceBlocksControllerTest {

    private static final Long ADMIN = 42L;
    private static final String EQUIPMENT = "eq-1";

    private MaintenanceBlockCommandService commandService;
    private MaintenanceBlockQueryService queryService;
    private GymContextFacade gym;
    private IamContextFacade iam;
    private MaintenanceBlocksController controller;
    private final Authentication admin = new UsernamePasswordAuthenticationToken("admin@gym.com", null);
    private final GymClock clock = new GymClock(ZoneId.of("America/Lima"),
            Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC), ZoneId::systemDefault);

    @BeforeEach
    void setUp() {
        commandService = mock(MaintenanceBlockCommandService.class);
        queryService = mock(MaintenanceBlockQueryService.class);
        gym = mock(GymContextFacade.class);
        iam = mock(IamContextFacade.class);
        controller = new MaintenanceBlocksController(commandService, queryService, gym, iam, clock);
        when(iam.fetchUserIdByUsername("admin@gym.com")).thenReturn(Optional.of(ADMIN));
        when(gym.resolveGymIdForEquipment(EQUIPMENT)).thenReturn(Optional.of("gym-1"));
        when(gym.isGymOwnedByAdmin("gym-1", ADMIN)).thenReturn(true);
    }

    private static MaintenanceBlock block() {
        return new MaintenanceBlock(EQUIPMENT, ADMIN, "oil", Instant.parse("2026-12-08T15:00:00Z"),
                Instant.parse("2026-12-08T16:00:00Z"));
    }

    private static ScheduleMaintenanceBlockResource request() {
        return new ScheduleMaintenanceBlockResource(EQUIPMENT, LocalDateTime.of(2026, 12, 8, 10, 0),
                LocalDateTime.of(2026, 12, 8, 11, 0), "oil");
    }

    @Test
    void everyEndpointIsAdminOnly() throws Exception {
        for (var method : MaintenanceBlocksController.class.getDeclaredMethods()) {
            if (java.lang.reflect.Modifier.isPublic(method.getModifiers())) {
                assertEquals("hasRole('ADMIN')", method.getAnnotation(PreAuthorize.class).value(), method.getName());
            }
        }
    }

    @Test
    void schedulingReturns201WithTheIntervalOnTheGymClock() {
        when(commandService.handle(any(ScheduleMaintenanceBlock.class))).thenReturn(Result.success(block()));

        var response = controller.schedule(admin, request());

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        var body = assertInstanceOf(MaintenanceBlockResource.class, response.getBody());
        assertEquals(LocalDateTime.of(2026, 12, 8, 10, 0), body.start());
        assertEquals(LocalDateTime.of(2026, 12, 8, 11, 0), body.end());
        assertEquals("America/Lima", body.timeZone());
        assertEquals("SCHEDULED", body.status());
        var command = ArgumentCaptor.forClass(ScheduleMaintenanceBlock.class);
        verify(commandService).handle(command.capture());
        assertEquals(ADMIN, command.getValue().adminUserId());
    }

    @Test
    void aPeakIntervalReturns422WithTheWarningTheSourceAndTheAlternatives() {
        var alternative = new TimeInterval(LocalDateTime.of(2026, 12, 8, 9, 0), LocalDateTime.of(2026, 12, 8, 10, 0));
        when(commandService.handle(any(ScheduleMaintenanceBlock.class))).thenReturn(Result.failure(
                new BlockScheduleFailure.PeakHoursTouched(DemandSource.HISTORY,
                        List.of(new PeakHours.Slot(DayOfWeek.TUESDAY, 10)), List.of(alternative))));

        var response = controller.schedule(admin, request());

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode());
        var body = assertInstanceOf(PeakHoursBlockedResource.class, response.getBody());
        assertEquals("HISTORY", body.demandSource());
        assertNotNull(body.warning());
        assertEquals("America/Lima", body.timeZone());
        assertEquals(List.of(new PeakHoursBlockedResource.PeakSlot("TUESDAY", 10)), body.peakSlots());
        assertEquals(List.of(new PeakHoursBlockedResource.Alternative(alternative.start(), alternative.end())), body.alternatives());
    }

    @Test
    void rejectionsKeepTheirHttpMeaning() {
        when(commandService.handle(any(ScheduleMaintenanceBlock.class))).thenReturn(Result.failure(
                new BlockScheduleFailure.Rejected(ApplicationError.conflict("MaintenanceBlock", "overlap"))));
        assertEquals(HttpStatus.CONFLICT, controller.schedule(admin, request()).getStatusCode());

        when(commandService.handle(any(ScheduleMaintenanceBlock.class))).thenReturn(Result.failure(
                new BlockScheduleFailure.Rejected(ApplicationError.validationError("interval", "bad"))));
        assertEquals(HttpStatus.BAD_REQUEST, controller.schedule(admin, request()).getStatusCode());
    }

    @Test
    void anotherAdminsEquipmentIsForbiddenAndNeverScheduled() {
        when(gym.isGymOwnedByAdmin("gym-1", ADMIN)).thenReturn(false);

        var response = controller.schedule(admin, request());

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        verify(commandService, never()).handle(any(ScheduleMaintenanceBlock.class));
    }

    @Test
    void unknownEquipmentIs404() {
        when(gym.resolveGymIdForEquipment("ghost")).thenReturn(Optional.empty());

        var response = controller.schedule(admin, new ScheduleMaintenanceBlockResource("ghost", null, null, null));

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    }

    @Test
    void aMissingEquipmentIdIsABadRequest() {
        var response = controller.schedule(admin, new ScheduleMaintenanceBlockResource(" ", null, null, null));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    void listingConvertsTheGymDaysAndChecksOwnership() {
        when(queryService.handle(new GetMaintenanceBlocksQuery(EQUIPMENT, LocalDate.of(2026, 12, 8), null)))
                .thenReturn(List.of(block()));

        var response = controller.list(admin, EQUIPMENT, LocalDate.of(2026, 12, 8), null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(1, ((List<?>) response.getBody()).size());
    }

    @Test
    void listingWithAnInvertedRangeIsABadRequest() {
        var response = controller.list(admin, EQUIPMENT, LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 8));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    void listingAnotherAdminsEquipmentIsForbidden() {
        when(gym.isGymOwnedByAdmin("gym-1", ADMIN)).thenReturn(false);

        assertEquals(HttpStatus.FORBIDDEN, controller.list(admin, EQUIPMENT, null, null).getStatusCode());
        verify(queryService, never()).handle(any());
    }

    @Test
    void cancellingReturnsTheCancelledBlock() {
        var existing = block();
        when(queryService.findById(new MaintenanceBlockId(existing.getBlockId().uuid()))).thenReturn(Optional.of(existing));
        existing.cancel();
        when(commandService.handle(new CancelMaintenanceBlock(existing.getBlockId().uuid()))).thenReturn(Result.success(existing));

        var response = controller.cancel(admin, existing.getBlockId().uuid());

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("CANCELLED", ((MaintenanceBlockResource) response.getBody()).status());
    }

    @Test
    void cancellingAnEndedBlockIsAConflict() {
        var existing = block();
        when(queryService.findById(any())).thenReturn(Optional.of(existing));
        when(commandService.handle(any(CancelMaintenanceBlock.class))).thenReturn(Result.failure(
                ApplicationError.conflict("MaintenanceBlock", "already COMPLETED")));

        assertEquals(HttpStatus.CONFLICT, controller.cancel(admin, "b").getStatusCode());
    }

    @Test
    void cancellingAnUnknownBlockIs404AndAnotherAdminsBlockIs403() {
        when(queryService.findById(any())).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, controller.cancel(admin, "ghost").getStatusCode());

        when(queryService.findById(any())).thenReturn(Optional.of(block()));
        when(gym.isGymOwnedByAdmin("gym-1", ADMIN)).thenReturn(false);
        assertEquals(HttpStatus.FORBIDDEN, controller.cancel(admin, "b").getStatusCode());
        verify(commandService, never()).handle(any(CancelMaintenanceBlock.class));
    }
}
