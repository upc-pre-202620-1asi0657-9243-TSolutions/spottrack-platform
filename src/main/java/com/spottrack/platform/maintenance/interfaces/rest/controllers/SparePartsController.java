package com.spottrack.platform.maintenance.interfaces.rest.controllers;

import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.maintenance.application.commandServices.SparePartCommandService;
import com.spottrack.platform.maintenance.application.queryservices.SparePartQueryService;
import com.spottrack.platform.maintenance.application.queryservices.TechnicalTicketQueryService;
import com.spottrack.platform.maintenance.application.queryservices.TechnicianQueryService;
import com.spottrack.platform.maintenance.domain.model.aggregates.SparePart;
import com.spottrack.platform.maintenance.domain.model.aggregates.TechnicalTicket;
import com.spottrack.platform.maintenance.domain.model.commands.AdjustSparePartStock;
import com.spottrack.platform.maintenance.domain.model.commands.ChangeSparePartMinimumLevel;
import com.spottrack.platform.maintenance.domain.model.commands.CreateSparePart;
import com.spottrack.platform.maintenance.domain.model.commands.RegisterSparePartUsage;
import com.spottrack.platform.maintenance.domain.model.commands.RestockSparePart;
import com.spottrack.platform.maintenance.domain.model.entities.SparePartMovement;
import com.spottrack.platform.maintenance.domain.model.queries.GetSparePartMovementsQuery;
import com.spottrack.platform.maintenance.domain.model.queries.GetSparePartUsagesByTicketQuery;
import com.spottrack.platform.maintenance.domain.model.queries.GetSparePartsByBranchQuery;
import com.spottrack.platform.maintenance.domain.model.queries.GetTechnicianByUserIdQuery;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TechnicalTicketId;
import com.spottrack.platform.maintenance.interfaces.rest.resources.AdjustSparePartStockResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.ChangeSparePartMinimumLevelResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.CreateSparePartResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.RegisterSparePartUsageResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.RestockSparePartResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.SparePartMovementResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.SparePartResource;
import com.spottrack.platform.maintenance.interfaces.rest.transform.SparePartResourceFromEntityAssembler;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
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
import org.springframework.dao.DataIntegrityViolationException;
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

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/maintenance")
@Tag(name = "Spare parts stock", description = "Branch spare parts inventory, deducted when a technician uses a part "
        + "on a ticket, with a restock alert to the gym administrator (US27)")
public class SparePartsController {

    private final SparePartCommandService commandService;
    private final SparePartQueryService queryService;
    private final TechnicalTicketQueryService ticketQueryService;
    private final TechnicianQueryService technicianQueryService;
    private final GymContextFacade gymContextFacade;
    private final IamContextFacade iamContextFacade;

    public SparePartsController(SparePartCommandService commandService,
                                SparePartQueryService queryService,
                                TechnicalTicketQueryService ticketQueryService,
                                TechnicianQueryService technicianQueryService,
                                GymContextFacade gymContextFacade,
                                IamContextFacade iamContextFacade) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.ticketQueryService = ticketQueryService;
        this.technicianQueryService = technicianQueryService;
        this.gymContextFacade = gymContextFacade;
        this.iamContextFacade = iamContextFacade;
    }

    @Operation(
            summary = "Register a spare part in a branch",
            description = "Administrator-only. Starts tracking a part in one of the caller's branches with its current "
                    + "stock and minimum safety level. The name is unique within the branch, ignoring case (409)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Spare part registered",
                    content = @Content(schema = @Schema(implementation = SparePartResource.class))),
            @ApiResponse(responseCode = "400", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceFailure"),
            @ApiResponse(responseCode = "401", ref = OpenApiConfiguration.RESPONSES_REF + "Unauthorized"),
            @ApiResponse(responseCode = "403", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceForbidden"),
            @ApiResponse(responseCode = "404", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceNotFound"),
            @ApiResponse(responseCode = "409", ref = OpenApiConfiguration.RESPONSES_REF + "Conflict")
    })
    @PostMapping("/spare-parts")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> create(Authentication authentication, @RequestBody CreateSparePartResource resource) {
        var adminUserId = resolveAdminUserId(authentication);
        if (adminUserId == 0L) return adminNotFound(authentication);
        if (resource.branchId() == null || resource.branchId().isBlank()) {
            return validation("branchId", "branchId is required");
        }
        if (resource.minimumLevel() == null) {
            return validation("minimumLevel", "minimumLevel is required");
        }
        var gymId = gymContextFacade.resolveGymIdForBranch(resource.branchId());
        if (gymId.isEmpty()) return notFound("Branch", resource.branchId());
        if (!gymContextFacade.isGymOwnedByAdmin(gymId.get(), adminUserId)) {
            return forbidden("branchId:" + resource.branchId());
        }
        Result<SparePart, ApplicationError> result;
        try {
            result = commandService.handle(new CreateSparePart(gymId.get(), resource.branchId(), resource.name(),
                    resource.initialQuantity() == null ? 0 : resource.initialQuantity(), resource.minimumLevel(),
                    adminUserId));
        } catch (DataIntegrityViolationException e) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(ApplicationError.conflict("SparePart",
                    "The branch already has a spare part with that name"));
        }
        return switch (result) {
            case Result.Success<SparePart, ApplicationError> s -> ResponseEntity.status(HttpStatus.CREATED)
                    .body(SparePartResourceFromEntityAssembler.toResourceFromEntity(s.value()));
            case Result.Failure<SparePart, ApplicationError> f ->
                    ErrorResponseAssembler.toErrorResponseFromApplicationError(f.error());
        };
    }

    @Operation(
            summary = "List the spare parts of a branch",
            description = "Administrator-only. Every part of the branch by name, with `lowStock` true while the stock "
                    + "is at or below the minimum level. It does not depend on the alert preferences: a muted alert "
                    + "still shows up here."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Spare parts found",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = SparePartResource.class)))),
            @ApiResponse(responseCode = "400", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceFailure"),
            @ApiResponse(responseCode = "401", ref = OpenApiConfiguration.RESPONSES_REF + "Unauthorized"),
            @ApiResponse(responseCode = "403", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceForbidden"),
            @ApiResponse(responseCode = "404", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceNotFound")
    })
    @GetMapping("/spare-parts")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> listByBranch(Authentication authentication,
                                          @Parameter(description = "Branch identifier (UUID)") @RequestParam String branchId) {
        var adminUserId = resolveAdminUserId(authentication);
        if (adminUserId == 0L) return adminNotFound(authentication);
        var gymId = gymContextFacade.resolveGymIdForBranch(branchId);
        if (gymId.isEmpty()) return notFound("Branch", branchId);
        if (!gymContextFacade.isGymOwnedByAdmin(gymId.get(), adminUserId)) return forbidden("branchId:" + branchId);
        return ResponseEntity.ok(queryService.handle(new GetSparePartsByBranchQuery(branchId)).stream()
                .map(SparePartResourceFromEntityAssembler::toResourceFromEntity).toList());
    }

    @Operation(
            summary = "Receive stock of a spare part",
            description = "Administrator-only. Adds the units to the stock. If the stock ends above the minimum level "
                    + "the restock alert is re-armed, so the next usage that reaches the minimum alerts again."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Stock updated",
                    content = @Content(schema = @Schema(implementation = SparePartResource.class))),
            @ApiResponse(responseCode = "400", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceFailure"),
            @ApiResponse(responseCode = "401", ref = OpenApiConfiguration.RESPONSES_REF + "Unauthorized"),
            @ApiResponse(responseCode = "403", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceForbidden"),
            @ApiResponse(responseCode = "404", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceNotFound")
    })
    @PostMapping("/spare-parts/{sparePartId}/restock")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> restock(Authentication authentication, @PathVariable String sparePartId,
                                     @RequestBody RestockSparePartResource resource) {
        var adminUserId = resolveAdminUserId(authentication);
        if (adminUserId == 0L) return adminNotFound(authentication);
        var denied = checkSparePartOwnership(sparePartId, adminUserId);
        if (denied.isPresent()) return denied.get();
        if (resource.quantity() == null) return validation("quantity", "quantity is required");
        return toSparePartResponse(commandService.handle(new RestockSparePart(sparePartId, resource.quantity(), adminUserId)));
    }

    @Operation(
            summary = "Correct the stock of a spare part",
            description = "Administrator-only. Applies a signed, non-zero `delta` with a mandatory reason, recorded in "
                    + "the part's ledger with the administrator and the time. It is how a wrong usage is corrected: "
                    + "usages themselves are never reversed. A correction that would leave a negative stock is 409."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Stock corrected",
                    content = @Content(schema = @Schema(implementation = SparePartResource.class))),
            @ApiResponse(responseCode = "400", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceFailure"),
            @ApiResponse(responseCode = "401", ref = OpenApiConfiguration.RESPONSES_REF + "Unauthorized"),
            @ApiResponse(responseCode = "403", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceForbidden"),
            @ApiResponse(responseCode = "404", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceNotFound"),
            @ApiResponse(responseCode = "409", ref = OpenApiConfiguration.RESPONSES_REF + "Conflict")
    })
    @PostMapping("/spare-parts/{sparePartId}/adjustments")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> adjust(Authentication authentication, @PathVariable String sparePartId,
                                    @RequestBody AdjustSparePartStockResource resource) {
        var adminUserId = resolveAdminUserId(authentication);
        if (adminUserId == 0L) return adminNotFound(authentication);
        var denied = checkSparePartOwnership(sparePartId, adminUserId);
        if (denied.isPresent()) return denied.get();
        if (resource.delta() == null) return validation("delta", "delta is required");
        return toSparePartResponse(commandService.handle(
                new AdjustSparePartStock(sparePartId, resource.delta(), resource.reason(), adminUserId)));
    }

    @Operation(
            summary = "Change the minimum level of a spare part",
            description = "Administrator-only. Raising the level never raises an alert by itself: the alert fires on a "
                    + "usage. Leaving the stock above the new level re-arms it."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Minimum level changed",
                    content = @Content(schema = @Schema(implementation = SparePartResource.class))),
            @ApiResponse(responseCode = "400", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceFailure"),
            @ApiResponse(responseCode = "401", ref = OpenApiConfiguration.RESPONSES_REF + "Unauthorized"),
            @ApiResponse(responseCode = "403", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceForbidden"),
            @ApiResponse(responseCode = "404", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceNotFound")
    })
    @PatchMapping("/spare-parts/{sparePartId}/minimum-level")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> changeMinimumLevel(Authentication authentication, @PathVariable String sparePartId,
                                                @RequestBody ChangeSparePartMinimumLevelResource resource) {
        var adminUserId = resolveAdminUserId(authentication);
        if (adminUserId == 0L) return adminNotFound(authentication);
        var denied = checkSparePartOwnership(sparePartId, adminUserId);
        if (denied.isPresent()) return denied.get();
        if (resource.minimumLevel() == null) return validation("minimumLevel", "minimumLevel is required");
        return toSparePartResponse(commandService.handle(
                new ChangeSparePartMinimumLevel(sparePartId, resource.minimumLevel())));
    }

    @Operation(
            summary = "Ledger of a spare part",
            description = "Administrator-only. Usages, restocks and adjustments of the part, newest first."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Movements found",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = SparePartMovementResource.class)))),
            @ApiResponse(responseCode = "401", ref = OpenApiConfiguration.RESPONSES_REF + "Unauthorized"),
            @ApiResponse(responseCode = "403", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceForbidden"),
            @ApiResponse(responseCode = "404", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceNotFound")
    })
    @GetMapping("/spare-parts/{sparePartId}/movements")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> movements(Authentication authentication, @PathVariable String sparePartId) {
        var adminUserId = resolveAdminUserId(authentication);
        if (adminUserId == 0L) return adminNotFound(authentication);
        var denied = checkSparePartOwnership(sparePartId, adminUserId);
        if (denied.isPresent()) return denied.get();
        return ResponseEntity.ok(queryService.handle(new GetSparePartMovementsQuery(sparePartId)).stream()
                .map(SparePartResourceFromEntityAssembler::toResourceFromMovement).toList());
    }

    @Operation(
            summary = "Spare parts available for a ticket",
            description = "Administrator of the ticket's gym or the assigned technician. The stock of the branch where "
                    + "the ticket's equipment is, to pick the part to register as used."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Spare parts found",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = SparePartResource.class)))),
            @ApiResponse(responseCode = "401", ref = OpenApiConfiguration.RESPONSES_REF + "Unauthorized"),
            @ApiResponse(responseCode = "403", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceForbidden"),
            @ApiResponse(responseCode = "404", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceNotFound")
    })
    @GetMapping("/tickets/{ticketId}/spare-parts")
    @PreAuthorize("hasAnyRole('ADMIN','TECHNICIAN')")
    public ResponseEntity<?> availableForTicket(Authentication authentication,
                                                @Parameter(description = "Technical ticket identifier (UUID)") @PathVariable String ticketId) {
        var access = checkTicketAccess(ticketId, authentication);
        if (access.denied().isPresent()) return access.denied().get();
        var branchId = gymContextFacade.resolveBranchIdForEquipment(access.ticket().getEquipmentId());
        if (branchId.isEmpty()) return ResponseEntity.ok(List.of());
        return ResponseEntity.ok(queryService.handle(new GetSparePartsByBranchQuery(branchId.get())).stream()
                .map(SparePartResourceFromEntityAssembler::toResourceFromEntity).toList());
    }

    @Operation(
            summary = "Spare parts used on a ticket",
            description = "Administrator of the ticket's gym or the assigned technician. Usages, newest first."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Usages found",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = SparePartMovementResource.class)))),
            @ApiResponse(responseCode = "401", ref = OpenApiConfiguration.RESPONSES_REF + "Unauthorized"),
            @ApiResponse(responseCode = "403", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceForbidden"),
            @ApiResponse(responseCode = "404", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceNotFound")
    })
    @GetMapping("/tickets/{ticketId}/spare-part-usages")
    @PreAuthorize("hasAnyRole('ADMIN','TECHNICIAN')")
    public ResponseEntity<?> usagesOfTicket(Authentication authentication,
                                            @Parameter(description = "Technical ticket identifier (UUID)") @PathVariable String ticketId) {
        var access = checkTicketAccess(ticketId, authentication);
        if (access.denied().isPresent()) return access.denied().get();
        return ResponseEntity.ok(queryService.handle(new GetSparePartUsagesByTicketQuery(ticketId)).stream()
                .map(SparePartResourceFromEntityAssembler::toResourceFromMovement).toList());
    }

    @Operation(
            summary = "Register the use of a spare part on a ticket",
            description = """
                    Administrator of the ticket's gym or the assigned technician. Deducts `quantity` units (1 when \
                    omitted) from the stock of the branch where the ticket's equipment is.

                    Only a ticket IN_PROGRESS accepts usages (422 otherwise), and the part must belong to that branch \
                    (422). If the stock is not enough the answer is 409 and the stock is left intact. Concurrent \
                    usages of the same part are serialized, so the stock never goes negative.

                    When the usage leaves the stock at or below the minimum level and no alert exists yet for this \
                    low-stock period, the gym administrator gets a WARNING alert with source INVENTORY in the alert \
                    center (unless their alert preferences mute WARNING). The alert is created after the usage has \
                    committed: if it fails the usage stays registered, the failure is logged, and the next usage \
                    tries again while the stock is still at or below the minimum.""")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Usage registered",
                    content = @Content(schema = @Schema(implementation = SparePartMovementResource.class))),
            @ApiResponse(responseCode = "400", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceFailure"),
            @ApiResponse(responseCode = "401", ref = OpenApiConfiguration.RESPONSES_REF + "Unauthorized"),
            @ApiResponse(responseCode = "403", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceForbidden"),
            @ApiResponse(responseCode = "404", ref = OpenApiConfiguration.RESPONSES_REF + "MaintenanceNotFound"),
            @ApiResponse(responseCode = "409", ref = OpenApiConfiguration.RESPONSES_REF + "Conflict"),
            @ApiResponse(responseCode = "422", description = "The ticket is not in progress or the part belongs to another branch")
    })
    @PostMapping("/tickets/{ticketId}/spare-part-usages")
    @PreAuthorize("hasAnyRole('ADMIN','TECHNICIAN')")
    public ResponseEntity<?> registerUsage(Authentication authentication,
                                           @Parameter(description = "Technical ticket identifier (UUID)") @PathVariable String ticketId,
                                           @RequestBody RegisterSparePartUsageResource resource) {
        var access = checkTicketAccess(ticketId, authentication);
        if (access.denied().isPresent()) return access.denied().get();
        if (resource.sparePartId() == null || resource.sparePartId().isBlank()) {
            return validation("sparePartId", "sparePartId is required");
        }
        var userId = iamContextFacade.fetchUserIdByUsername(authentication.getName()).orElse(null);
        var result = commandService.handle(new RegisterSparePartUsage(ticketId, resource.sparePartId(),
                resource.quantity() == null ? 1 : resource.quantity(), userId));
        return switch (result) {
            case Result.Success<SparePartMovement, ApplicationError> s -> ResponseEntity.status(HttpStatus.CREATED)
                    .body(SparePartResourceFromEntityAssembler.toResourceFromMovement(s.value()));
            case Result.Failure<SparePartMovement, ApplicationError> f ->
                    ErrorResponseAssembler.toErrorResponseFromApplicationError(f.error());
        };
    }

    private ResponseEntity<?> toSparePartResponse(Result<SparePart, ApplicationError> result) {
        return switch (result) {
            case Result.Success<SparePart, ApplicationError> s ->
                    ResponseEntity.ok(SparePartResourceFromEntityAssembler.toResourceFromEntity(s.value()));
            case Result.Failure<SparePart, ApplicationError> f ->
                    ErrorResponseAssembler.toErrorResponseFromApplicationError(f.error());
        };
    }

    private Long resolveAdminUserId(Authentication authentication) {
        return iamContextFacade.fetchUserIdByUsername(authentication.getName()).orElse(0L);
    }

    private Optional<ResponseEntity<?>> checkSparePartOwnership(String sparePartId, Long adminUserId) {
        var part = queryService.findById(new SparePartId(sparePartId));
        if (part.isEmpty()) return Optional.of(notFound("SparePart", sparePartId));
        if (!gymContextFacade.isGymOwnedByAdmin(part.get().getGymId(), adminUserId)) {
            return Optional.of(forbidden("sparePartId:" + sparePartId));
        }
        return Optional.empty();
    }

    private record TicketAccess(TechnicalTicket ticket, Optional<ResponseEntity<?>> denied) {}

    private TicketAccess checkTicketAccess(String ticketId, Authentication authentication) {
        var ticket = ticketQueryService.findById(new TechnicalTicketId(ticketId));
        if (ticket.isEmpty()) return new TicketAccess(null, Optional.of(notFound("Ticket", ticketId)));

        var isAdmin = authentication.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (isAdmin) {
            var adminUserId = resolveAdminUserId(authentication);
            if (adminUserId == 0L) return new TicketAccess(null, Optional.of(adminNotFound(authentication)));
            var gymId = gymContextFacade.resolveGymIdForEquipment(ticket.get().getEquipmentId());
            if (gymId.isEmpty()) return new TicketAccess(null, Optional.of(notFound("Equipment", ticket.get().getEquipmentId())));
            if (!gymContextFacade.isGymOwnedByAdmin(gymId.get(), adminUserId)) {
                return new TicketAccess(null, Optional.of(forbidden("ticketId:" + ticketId)));
            }
            return new TicketAccess(ticket.get(), Optional.empty());
        }
        var technician = iamContextFacade.fetchUserIdByUsername(authentication.getName())
                .flatMap(userId -> technicianQueryService.handle(new GetTechnicianByUserIdQuery(userId)));
        if (technician.isEmpty() || !technician.get().getTechnicianId().uuid().equals(ticket.get().getTechnicianId())) {
            return new TicketAccess(null, Optional.of(forbidden("ticketId:" + ticketId)));
        }
        return new TicketAccess(ticket.get(), Optional.empty());
    }

    private static ResponseEntity<?> validation(String field, String reason) {
        return ErrorResponseAssembler.toErrorResponseFromApplicationError(ApplicationError.validationError(field, reason));
    }

    private static ResponseEntity<?> notFound(String resource, String id) {
        return ErrorResponseAssembler.toErrorResponseFromApplicationError(ApplicationError.notFound(resource, id));
    }

    private static ResponseEntity<?> forbidden(String detail) {
        return ErrorResponseAssembler.toErrorResponseFromApplicationError(ApplicationError.forbidden("Maintenance", detail));
    }

    private static ResponseEntity<?> adminNotFound(Authentication authentication) {
        return notFound("Admin", authentication.getName());
    }
}
