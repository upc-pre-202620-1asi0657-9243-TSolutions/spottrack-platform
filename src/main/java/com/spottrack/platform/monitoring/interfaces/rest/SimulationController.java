package com.spottrack.platform.monitoring.interfaces.rest;

import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.monitoring.application.commandServices.GymSimulationCommandService;
import com.spottrack.platform.monitoring.application.ports.SimulationSettings;
import com.spottrack.platform.monitoring.application.queryservices.GymSimulationQueryService;
import com.spottrack.platform.monitoring.domain.model.commands.UpdateGymSimulationCommand;
import com.spottrack.platform.monitoring.domain.model.queries.GetGymSimulationQuery;
import com.spottrack.platform.monitoring.domain.model.queries.GetSimulatedDevicesQuery;
import com.spottrack.platform.monitoring.interfaces.rest.resources.GymSimulationResource;
import com.spottrack.platform.monitoring.interfaces.rest.resources.SimulatedDeviceResource;
import com.spottrack.platform.monitoring.interfaces.rest.resources.UpdateGymSimulationResource;
import com.spottrack.platform.monitoring.interfaces.rest.transform.SimulationResourceFromValue;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.interfaces.rest.resources.ErrorResource;
import com.spottrack.platform.shared.interfaces.rest.transform.ErrorResponseAssembler;
import com.spottrack.platform.shared.interfaces.rest.transform.ResponseEntityAssembler;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

/**
 * Simulated traffic: an admin turns it on per gym, and the IoT simulator polls the device feed to
 * know which sensors to drive over MQTT. The feed is not behind the JWT; the simulator authenticates
 * with the shared {@code X-Simulator-Token} header instead (see SimulationSettings).
 */
@RestController
@RequestMapping(value = "/api/v1/monitoring/simulation", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Simulation", description = "Simulated sensor traffic driven by the IoT simulator over MQTT")
public class SimulationController {
    public static final String TOKEN_HEADER = "X-Simulator-Token";

    private final GymSimulationCommandService gymSimulationCommandService;
    private final GymSimulationQueryService gymSimulationQueryService;
    private final SimulationSettings simulationSettings;
    private final GymContextFacade gymContextFacade;
    private final IamContextFacade iamContextFacade;

    public SimulationController(GymSimulationCommandService gymSimulationCommandService,
                                GymSimulationQueryService gymSimulationQueryService,
                                SimulationSettings simulationSettings,
                                GymContextFacade gymContextFacade, IamContextFacade iamContextFacade) {
        this.gymSimulationCommandService = gymSimulationCommandService;
        this.gymSimulationQueryService = gymSimulationQueryService;
        this.simulationSettings = simulationSettings;
        this.gymContextFacade = gymContextFacade;
        this.iamContextFacade = iamContextFacade;
    }

    @GetMapping("/gyms/{gymId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Get the simulated traffic setting of a gym")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Current setting",
                    content = @Content(schema = @Schema(implementation = GymSimulationResource.class))),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token"),
            @ApiResponse(responseCode = "403", description = "The caller is not an ADMIN owning the gym"),
            @ApiResponse(responseCode = "404", description = "Gym not found")
    })
    public ResponseEntity<?> getGymSimulation(@PathVariable String gymId, Authentication authentication) {
        var denied = checkGymOwnership(gymId, authentication);
        if (denied.isPresent()) return denied.get();
        var status = gymSimulationQueryService.handle(new GetGymSimulationQuery(gymId));
        return ResponseEntity.ok(SimulationResourceFromValue.toResourceFromValue(status));
    }

    @PutMapping(value = "/gyms/{gymId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Turn simulated traffic on or off for a gym",
            description = "Enabling creates the broker account of every motion sensor of the gym's branches; "
                    + "disabling removes them. Sensors with a live QR pairing are left untouched.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Setting updated",
                    content = @Content(schema = @Schema(implementation = GymSimulationResource.class))),
            @ApiResponse(responseCode = "400", description = "enabled is missing"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token"),
            @ApiResponse(responseCode = "403", description = "The caller is not an ADMIN owning the gym"),
            @ApiResponse(responseCode = "404", description = "Gym not found"),
            @ApiResponse(responseCode = "422", description = "simulation.api-token is not configured"),
            @ApiResponse(responseCode = "500", description = "The broker accounts could not be created or removed")
    })
    public ResponseEntity<?> updateGymSimulation(@PathVariable String gymId,
                                                 @RequestBody(required = false) UpdateGymSimulationResource resource,
                                                 Authentication authentication) {
        var denied = checkGymOwnership(gymId, authentication);
        if (denied.isPresent()) return denied.get();
        if (resource == null || resource.enabled() == null) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.validationError("enabled", "enabled is required"));
        }
        var result = gymSimulationCommandService.handle(new UpdateGymSimulationCommand(gymId, resource.enabled()));
        return ResponseEntityAssembler.toResponseEntityFromResult(
                result, SimulationResourceFromValue::toResourceFromValue, HttpStatus.OK);
    }

    @GetMapping("/devices")
    @SecurityRequirements
    @Operation(summary = "Device feed of the IoT simulator",
            description = "MQTT accounts of the motion sensors of every gym with simulated traffic enabled. "
                    + "Requires the " + TOKEN_HEADER + " header (simulation.api-token); not a JWT endpoint. "
                    + "The response is not cacheable.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Devices to simulate",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = SimulatedDeviceResource.class)))),
            @ApiResponse(responseCode = "401", description = "Missing or wrong " + TOKEN_HEADER),
            @ApiResponse(responseCode = "503", description = "simulation.api-token is not configured on the backend")
    })
    public ResponseEntity<?> getSimulatedDevices(@RequestHeader(value = TOKEN_HEADER, required = false) String token) {
        if (!simulationSettings.isConfigured()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).cacheControl(CacheControl.noStore())
                    .body(new ErrorResource("SIMULATION_NOT_CONFIGURED", "Simulated traffic is not configured",
                            "simulation.api-token is not set"));
        }
        if (!simulationSettings.tokenMatches(token)) {
            var error = ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.unauthorized("Missing or invalid " + TOKEN_HEADER));
            return ResponseEntity.status(error.getStatusCode()).cacheControl(CacheControl.noStore()).body(error.getBody());
        }
        var devices = gymSimulationQueryService.handle(new GetSimulatedDevicesQuery()).stream()
                .map(SimulationResourceFromValue::toResourceFromValue)
                .toList();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(devices);
    }

    private Optional<ResponseEntity<?>> checkGymOwnership(String gymId, Authentication authentication) {
        if (gymContextFacade.findGymName(gymId).isEmpty()) {
            return Optional.of(ErrorResponseAssembler.toErrorResponseFromApplicationError(ApplicationError.notFound("Gym", gymId)));
        }
        var adminUserId = iamContextFacade.fetchUserIdByUsername(authentication.getName()).orElse(0L);
        if (!gymContextFacade.isGymOwnedByAdmin(gymId, adminUserId)) {
            return Optional.of(ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.forbidden("Gym", "gymId:" + gymId)));
        }
        return Optional.empty();
    }
}
