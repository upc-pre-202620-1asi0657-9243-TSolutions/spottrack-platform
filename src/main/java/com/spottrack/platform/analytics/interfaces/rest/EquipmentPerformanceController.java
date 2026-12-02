package com.spottrack.platform.analytics.interfaces.rest;

import com.spottrack.platform.analytics.application.queryservices.EquipmentPerformanceQueryService;
import com.spottrack.platform.analytics.domain.model.queries.GetEquipmentPerformanceQuery;
import com.spottrack.platform.analytics.interfaces.rest.resources.EquipmentPerformanceResource;
import com.spottrack.platform.analytics.interfaces.rest.transform.EquipmentPerformanceResourceFromValueAssembler;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.time.GymClock;
import com.spottrack.platform.shared.interfaces.rest.resources.ErrorResource;
import com.spottrack.platform.shared.interfaces.rest.transform.ErrorResponseAssembler;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Usage, investment and maintenance of every machine of a gym, from recorded data only.
 * Restricted to the admin who owns the gym; same date rules as the usage heatmap.
 */
@RestController
@Tag(name = "usage-analytics")
@RequestMapping(value = "/api/v1/usage-analytics", produces = MediaType.APPLICATION_JSON_VALUE)
public class EquipmentPerformanceController {

    private final EquipmentPerformanceQueryService equipmentPerformanceQueryService;
    private final GymContextFacade gymContextFacade;
    private final IamContextFacade iamContextFacade;
    private final GymClock gymClock;

    public EquipmentPerformanceController(EquipmentPerformanceQueryService equipmentPerformanceQueryService,
                                          GymContextFacade gymContextFacade,
                                          IamContextFacade iamContextFacade,
                                          GymClock gymClock) {
        this.equipmentPerformanceQueryService = equipmentPerformanceQueryService;
        this.gymContextFacade = gymContextFacade;
        this.iamContextFacade = iamContextFacade;
        this.gymClock = gymClock;
    }

    @Operation(
            summary = "Equipment performance of a gym",
            description = "Per machine: minutes and sessions of real use (sensor sessions) in the window and in the window of equal length right before, "
                    + "utilization (% of opening minutes in use, minutes outside opening hours excluded) and its classification "
                    + "(UNDERUSED below spottrack.analytics.relocation.low-demand-rate, SATURATED at or above spottrack.analytics.relocation.saturated-rate, "
                    + "echoed in the response), the purchase price it was registered with, the cost registered on the maintenance completion logs closed in the window "
                    + "(split into corrective and preventive, no currency is recorded with it), spare part units taken from stock in the window (spare parts have no price), "
                    + "tickets opened in the window, tickets still open, and maintenance cost per hour of use. Totals add the machines up; purchase value is kept per currency. "
                    + "There is no revenue or downtime-cost data in the platform, so no ROI or loss figure is returned. Decommissioned machines are left out. "
                    + "Dates are inclusive (yyyy-MM-dd) and default to the last 7 days ending today on the gym's clock; the range may span at most 366 days. "
                    + "Only the admin who owns the gym may read it."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Equipment performance",
                    content = @Content(schema = @Schema(implementation = EquipmentPerformanceResource.class))),
            @ApiResponse(responseCode = "400", description = "Invalid date range (from after to, or more than 366 days)",
                    content = @Content(schema = @Schema(implementation = ErrorResource.class))),
            @ApiResponse(responseCode = "401", description = "Missing or invalid authentication token",
                    content = @Content(schema = @Schema(implementation = ErrorResource.class))),
            @ApiResponse(responseCode = "403", description = "Caller is not the admin who owns the gym (also returned for clients and when the gym does not exist)",
                    content = @Content(schema = @Schema(implementation = ErrorResource.class)))
    })
    @GetMapping("/gyms/{gymId}/equipment-performance")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> getEquipmentPerformance(Authentication authentication,
                                                     @Parameter(description = "Gym unique identifier (UUID)", required = true) @PathVariable String gymId,
                                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (!isOwningAdmin(authentication, gymId)) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(ApplicationError.forbidden("Gym", "gymId:" + gymId));
        }
        var window = AnalyticsDateWindow.of(from, to, gymClock);
        if (!window.isValid()) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(AnalyticsDateWindow.invalidRange());
        }
        var report = equipmentPerformanceQueryService.handle(
                new GetEquipmentPerformanceQuery(gymId, window.start(), window.end()));
        return ResponseEntity.ok(EquipmentPerformanceResourceFromValueAssembler.toResourceFromValue(report));
    }

    private boolean isOwningAdmin(Authentication authentication, String gymId) {
        if (authentication.getAuthorities().stream().noneMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))) {
            return false;
        }
        var adminUserId = iamContextFacade.fetchUserIdByUsername(authentication.getName()).orElse(0L);
        return gymContextFacade.isGymOwnedByAdmin(gymId, adminUserId);
    }
}
