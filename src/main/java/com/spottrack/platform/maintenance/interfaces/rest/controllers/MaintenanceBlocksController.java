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
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockId;
import com.spottrack.platform.maintenance.interfaces.rest.resources.MaintenanceBlockResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.PeakHoursBlockedResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.ScheduleMaintenanceBlockResource;
import com.spottrack.platform.maintenance.interfaces.rest.transform.MaintenanceBlockResourceFromEntityAssembler;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.application.time.GymClock;
import com.spottrack.platform.shared.infrastructure.documentation.openapi.configuration.OpenApiConfiguration;
import com.spottrack.platform.shared.interfaces.rest.transform.ErrorResponseAssembler;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/maintenance/blocks")
@Tag(name = "Maintenance blocks", description = "Preventive maintenance blocks that keep a machine out of service only "
        + "in the branch's valley hours (US24)")
public class MaintenanceBlocksController {

    private final MaintenanceBlockCommandService commandService;
    private final MaintenanceBlockQueryService queryService;
    private final GymContextFacade gymContextFacade;
    private final IamContextFacade iamContextFacade;
    private final GymClock clock;

    public MaintenanceBlocksController(MaintenanceBlockCommandService commandService,
                                       MaintenanceBlockQueryService queryService,
                                       GymContextFacade gymContextFacade,
                                       IamContextFacade iamContextFacade,
                                       GymClock clock) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.gymContextFacade = gymContextFacade;
        this.iamContextFacade = iamContextFacade;
        this.clock = clock;
    }

    @Operation(
            summary = "Schedule a preventive maintenance block",
            description = """
                    Administrator-only. Blocks one of the caller's machines for [start, end), gym wall clock.
                    The interval must end after it starts, not start in the past, fit one day's opening hours and not \
                    overlap another open block of the same equipment (409). If it touches any peak hour the response \
                    is 422 with a warning, `demandSource` and up to three alternatives of the same length (same day \
                    first, then up to 7 days later).

                    Peak hours are our own rule, not a US24 criterion and configurable: the top 20 % of the branch's \
                    weekday/hour slots by occupancy over the last 4 weeks (ties with the cut included, zero never \
                    peak); fixed ranges 06-09 and 18-21 when the branch has fewer than 30 sessions in that period.

                    The machine becomes unavailable only while the interval is current. If it is OCCUPIED or RESERVED \
                    at the start it is not blocked until it is free (retried every poll), and the block expires \
                    if that never happens before the end.

                    Note: `POST /api/v1/maintenance/tickets` with type PREVENTIVE does not go through this policy.""")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Block scheduled",
                    content = @Content(schema = @Schema(implementation = MaintenanceBlockResource.class))),
            @ApiResponse(responseCode = "400", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceFailure"),
            @ApiResponse(responseCode = "401", ref = OpenApiConfiguration.RESPONSES_REF + "Unauthorized"),
            @ApiResponse(responseCode = "403", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceForbidden"),
            @ApiResponse(responseCode = "404", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceNotFound"),
            @ApiResponse(responseCode = "409", ref = OpenApiConfiguration.RESPONSES_REF + "Conflict"),
            @ApiResponse(responseCode = "422", description = "The interval touches peak hours (with alternatives) or "
                    + "the equipment is decommissioned",
                    content = @Content(schema = @Schema(implementation = PeakHoursBlockedResource.class)))
    })
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> schedule(Authentication authentication, @RequestBody ScheduleMaintenanceBlockResource resource) {
        var adminUserId = resolveAdminUserId(authentication);
        if (adminUserId == 0L) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.notFound("Admin", authentication.getName()));
        }
        if (resource.equipmentId() == null || resource.equipmentId().isBlank()) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.validationError("equipmentId", "equipmentId is required"));
        }
        var ownershipError = checkEquipmentOwnership(resource.equipmentId(), adminUserId);
        if (ownershipError.isPresent()) return ownershipError.get();

        var result = commandService.handle(new ScheduleMaintenanceBlock(resource.equipmentId(), adminUserId,
                resource.start(), resource.end(), resource.reason()));
        return switch (result) {
            case Result.Success<MaintenanceBlock, BlockScheduleFailure> s -> ResponseEntity.status(HttpStatus.CREATED)
                    .body(MaintenanceBlockResourceFromEntityAssembler.toResourceFromEntity(s.value(), clock));
            case Result.Failure<MaintenanceBlock, BlockScheduleFailure> f -> switch (f.error()) {
                case BlockScheduleFailure.Rejected r ->
                        ErrorResponseAssembler.toErrorResponseFromApplicationError(r.error());
                case BlockScheduleFailure.PeakHoursTouched p -> ResponseEntity.unprocessableEntity()
                        .body(MaintenanceBlockResourceFromEntityAssembler.toResourceFromPeakFailure(p, clock));
            };
        };
    }

    @Operation(
            summary = "List the maintenance blocks of an equipment",
            description = "Administrator-only. Blocks of any status that overlap the gym days from..to (both inclusive, "
                    + "either may be omitted), chronological."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Blocks found",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = MaintenanceBlockResource.class)))),
            @ApiResponse(responseCode = "400", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceFailure"),
            @ApiResponse(responseCode = "401", ref = OpenApiConfiguration.RESPONSES_REF + "Unauthorized"),
            @ApiResponse(responseCode = "403", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceForbidden"),
            @ApiResponse(responseCode = "404", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceNotFound")
    })
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> list(Authentication authentication,
                                  @Parameter(description = "Equipment identifier (UUID)") @RequestParam String equipmentId,
                                  @Parameter(description = "First gym day, yyyy-MM-dd") @RequestParam(required = false)
                                  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @Parameter(description = "Last gym day, yyyy-MM-dd") @RequestParam(required = false)
                                  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        var adminUserId = resolveAdminUserId(authentication);
        if (adminUserId == 0L) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.notFound("Admin", authentication.getName()));
        }
        var ownershipError = checkEquipmentOwnership(equipmentId, adminUserId);
        if (ownershipError.isPresent()) return ownershipError.get();

        GetMaintenanceBlocksQuery query;
        try {
            query = new GetMaintenanceBlocksQuery(equipmentId, from, to);
        } catch (IllegalArgumentException e) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.validationError("range", e.getMessage()));
        }
        return ResponseEntity.ok(queryService.handle(query).stream()
                .map(b -> MaintenanceBlockResourceFromEntityAssembler.toResourceFromEntity(b, clock)).toList());
    }

    @Operation(
            summary = "Cancel a maintenance block",
            description = "Administrator-only. Cancels a SCHEDULED or ACTIVE block (409 if it already ended or was "
                    + "cancelled). Cancelling an ACTIVE block follows the same release rule as its end: the equipment "
                    + "goes back to AVAILABLE only if the block left it in MAINTENANCE, it is still in MAINTENANCE and "
                    + "no ticket is open on it."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Block cancelled",
                    content = @Content(schema = @Schema(implementation = MaintenanceBlockResource.class))),
            @ApiResponse(responseCode = "401", ref = OpenApiConfiguration.RESPONSES_REF + "Unauthorized"),
            @ApiResponse(responseCode = "403", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceForbidden"),
            @ApiResponse(responseCode = "404", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceNotFound"),
            @ApiResponse(responseCode = "409", ref = OpenApiConfiguration.RESPONSES_REF + "Conflict")
    })
    @PatchMapping("/{blockId}/cancel")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> cancel(Authentication authentication, @PathVariable String blockId) {
        var adminUserId = resolveAdminUserId(authentication);
        if (adminUserId == 0L) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.notFound("Admin", authentication.getName()));
        }
        var block = queryService.findById(new MaintenanceBlockId(blockId));
        if (block.isEmpty()) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.notFound("MaintenanceBlock", blockId));
        }
        var ownershipError = checkEquipmentOwnership(block.get().getEquipmentId(), adminUserId);
        if (ownershipError.isPresent()) return ownershipError.get();

        var result = commandService.handle(new CancelMaintenanceBlock(blockId));
        return switch (result) {
            case Result.Success<MaintenanceBlock, ApplicationError> s ->
                    ResponseEntity.ok(MaintenanceBlockResourceFromEntityAssembler.toResourceFromEntity(s.value(), clock));
            case Result.Failure<MaintenanceBlock, ApplicationError> f ->
                    ErrorResponseAssembler.toErrorResponseFromApplicationError(f.error());
        };
    }

    private Long resolveAdminUserId(Authentication authentication) {
        return iamContextFacade.fetchUserIdByUsername(authentication.getName()).orElse(0L);
    }

    private Optional<ResponseEntity<?>> checkEquipmentOwnership(String equipmentId, Long adminUserId) {
        var gymId = gymContextFacade.resolveGymIdForEquipment(equipmentId);
        if (gymId.isEmpty()) return Optional.of(ResponseEntity.notFound().build());
        if (!gymContextFacade.isGymOwnedByAdmin(gymId.get(), adminUserId)) {
            return Optional.of(ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.forbidden("Maintenance", "equipmentId:" + equipmentId)));
        }
        return Optional.empty();
    }
}
