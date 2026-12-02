package com.spottrack.platform.monitoring.interfaces.rest;

import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.monitoring.application.commandServices.MotionSensorCommandService;
import com.spottrack.platform.monitoring.application.queryservices.MotionSensorQueryService;
import com.spottrack.platform.monitoring.domain.model.queries.GetAllMotionSensorsQuery;
import com.spottrack.platform.monitoring.domain.model.queries.GetPairedMotionSensorIdsQuery;
import com.spottrack.platform.monitoring.interfaces.rest.resources.MotionSensorResource;
import com.spottrack.platform.monitoring.interfaces.rest.resources.RegisterMotionSensorResource;
import com.spottrack.platform.monitoring.interfaces.rest.transform.MotionSensorResourceFromEntity;
import com.spottrack.platform.monitoring.interfaces.rest.transform.RegisterMotionSensorCommandFromResource;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.interfaces.rest.transform.ErrorResponseAssembler;
import com.spottrack.platform.shared.interfaces.rest.transform.ResponseEntityAssembler;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Motion is not captured here: it only arrives from the sensors over MQTT (see SensorSignalListener).
 */
@RestController
@RequestMapping(value = "/api/v1/monitoring/motion-sensors", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "MotionSensors", description = "Motion sensor registration endpoints")
public class MotionSensorController {
    private final MotionSensorCommandService motionSensorCommandService;
    private final MotionSensorQueryService motionSensorQueryService;
    private final GymContextFacade gymContextFacade;
    private final IamContextFacade iamContextFacade;

    public MotionSensorController(MotionSensorCommandService motionSensorCommandService, MotionSensorQueryService motionSensorQueryService,
                                   GymContextFacade gymContextFacade, IamContextFacade iamContextFacade) {
        this.motionSensorCommandService = motionSensorCommandService;
        this.motionSensorQueryService = motionSensorQueryService;
        this.gymContextFacade = gymContextFacade;
        this.iamContextFacade = iamContextFacade;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<MotionSensorResource> getAllMotionSensors() {
        var paired = motionSensorQueryService.handle(new GetPairedMotionSensorIdsQuery());
        return motionSensorQueryService.handle(new GetAllMotionSensorsQuery()).stream()
                .map(sensor -> MotionSensorResourceFromEntity.toResourceFromEntity(
                        sensor,
                        gymContextFacade.findEquipmentSnapshotById(sensor.getEquipmentId().uuid()).orElse(null),
                        paired.contains(sensor.getMotionSensorId().uuid())
                ))
                .toList();
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('ADMIN')")
    public List<MotionSensorResource> getMyMotionSensors(Authentication authentication) {
        var adminUserId = resolveAdminUserId(authentication);
        Set<String> myEquipmentIds = gymContextFacade.findEquipmentSnapshotsByAdminUserId(adminUserId).stream()
                .map(equipment -> equipment.equipmentId())
                .collect(Collectors.toSet());

        var paired = motionSensorQueryService.handle(new GetPairedMotionSensorIdsQuery());
        return motionSensorQueryService.handle(new GetAllMotionSensorsQuery()).stream()
                .filter(sensor -> myEquipmentIds.contains(sensor.getEquipmentId().uuid()))
                .map(sensor -> MotionSensorResourceFromEntity.toResourceFromEntity(
                        sensor,
                        gymContextFacade.findEquipmentSnapshotById(sensor.getEquipmentId().uuid()).orElse(null),
                        paired.contains(sensor.getMotionSensorId().uuid())
                ))
                .toList();
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Register a motion sensor", description = "Registers a new motion sensor watching a specific equipment of a gym the caller owns. The optional payloadProfile selects how its MQTT payloads are translated; when omitted, the default format is used.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Motion sensor registered successfully",
                    content = @Content(schema = @Schema(implementation = MotionSensorResource.class))),
            @ApiResponse(responseCode = "400", description = "Invalid input data or unknown payloadProfile"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid token"),
            @ApiResponse(responseCode = "403", description = "The caller is not an ADMIN or does not own the equipment's gym"),
            @ApiResponse(responseCode = "404", description = "Equipment not found or not placed in a gym"),
            @ApiResponse(responseCode = "409", description = "Conflict - a motion sensor is already registered for this equipment")
    })
    public ResponseEntity<?> registerMotionSensor(@RequestBody RegisterMotionSensorResource resource, Authentication authentication) {
        if (resource == null || resource.equipmentId() == null || resource.equipmentId().isBlank()) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.validationError("equipmentId", "equipmentId is required"));
        }
        var gymId = gymContextFacade.resolveGymIdForEquipment(resource.equipmentId());
        if (gymId.isEmpty()) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.notFound("Equipment", resource.equipmentId()));
        }
        if (!gymContextFacade.isGymOwnedByAdmin(gymId.get(), resolveAdminUserId(authentication))) {
            return ErrorResponseAssembler.toErrorResponseFromApplicationError(
                    ApplicationError.forbidden("MotionSensor", "equipmentId:" + resource.equipmentId()));
        }
        var command = RegisterMotionSensorCommandFromResource.toCommandFromResource(resource);
        var result = motionSensorCommandService.handle(command);
        return ResponseEntityAssembler.toResponseEntityFromResult(
                result,
                sensor -> MotionSensorResourceFromEntity.toResourceFromEntity(
                        sensor,
                        gymContextFacade.findEquipmentSnapshotById(sensor.getEquipmentId().uuid()).orElse(null),
                        false // just registered: no QR issued yet
                ),
                HttpStatus.CREATED
        );
    }

    private Long resolveAdminUserId(Authentication authentication) {
        return iamContextFacade.fetchUserIdByUsername(authentication.getName()).orElse(0L);
    }
}
