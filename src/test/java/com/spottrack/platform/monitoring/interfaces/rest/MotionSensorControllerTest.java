package com.spottrack.platform.monitoring.interfaces.rest;

import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.monitoring.application.commandServices.MotionSensorCommandService;
import com.spottrack.platform.monitoring.application.queryservices.MotionSensorQueryService;
import com.spottrack.platform.monitoring.domain.model.aggregates.MotionSensor;
import com.spottrack.platform.monitoring.domain.model.commands.RegisterMotionSensorCommand;
import com.spottrack.platform.monitoring.domain.model.queries.GetAllMotionSensorsQuery;
import com.spottrack.platform.monitoring.domain.model.queries.GetPairedMotionSensorIdsQuery;
import com.spottrack.platform.monitoring.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.monitoring.domain.model.valueobjects.MotionSensorId;
import com.spottrack.platform.monitoring.interfaces.rest.resources.RegisterMotionSensorResource;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MotionSensorControllerTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 27, 10, 0);
    private static final EquipmentSnapshot BIKE =
            new EquipmentSnapshot("eq-1", "Bike", "B-20", EquipmentStatus.OCCUPIED, "zone-1");

    private MotionSensorCommandService commandService;
    private MotionSensorQueryService queryService;
    private GymContextFacade gymContextFacade;
    private IamContextFacade iamContextFacade;
    private Authentication authentication;
    private MotionSensorController controller;

    @BeforeEach
    void setUp() {
        commandService = mock(MotionSensorCommandService.class);
        queryService = mock(MotionSensorQueryService.class);
        gymContextFacade = mock(GymContextFacade.class);
        iamContextFacade = mock(IamContextFacade.class);
        controller = new MotionSensorController(commandService, queryService, gymContextFacade, iamContextFacade);
        authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("admin@gym.pe");
        when(iamContextFacade.fetchUserIdByUsername("admin@gym.pe")).thenReturn(Optional.of(7L));
        when(gymContextFacade.findEquipmentSnapshotById("eq-1")).thenReturn(Optional.of(BIKE));
        when(gymContextFacade.findEquipmentSnapshotById("eq-2")).thenReturn(Optional.empty());
    }

    @Test
    void getAllMotionSensorsEnrichesEachSensorWithItsEquipment() {
        when(queryService.handle(any(GetAllMotionSensorsQuery.class))).thenReturn(List.of(sensor("eq-1"), sensor("eq-2")));

        var resources = controller.getAllMotionSensors();

        assertEquals(2, resources.size());
        assertEquals("Bike", resources.get(0).equipmentName());
        assertEquals("OCCUPIED", resources.get(0).equipmentStatus());
        assertNull(resources.get(1).equipmentName());
    }

    @Test
    void sensorsWithAnActiveQrPairingAreFlaggedAsPaired() {
        var paired = sensor("eq-1");
        var simulated = sensor("eq-2");
        when(queryService.handle(any(GetAllMotionSensorsQuery.class))).thenReturn(List.of(paired, simulated));
        when(queryService.handle(any(GetPairedMotionSensorIdsQuery.class)))
                .thenReturn(Set.of(paired.getMotionSensorId().uuid()));

        var resources = controller.getAllMotionSensors();

        assertTrue(resources.get(0).paired());
        assertFalse(resources.get(1).paired());
    }

    @Test
    void getMyMotionSensorsKeepsOnlyTheSensorsOfTheAdminsEquipment() {
        when(gymContextFacade.findEquipmentSnapshotsByAdminUserId(7L)).thenReturn(List.of(BIKE));
        when(queryService.handle(any(GetAllMotionSensorsQuery.class))).thenReturn(List.of(sensor("eq-1"), sensor("eq-2")));

        var resources = controller.getMyMotionSensors(authentication);

        assertEquals(1, resources.size());
        assertEquals("Bike", resources.get(0).equipmentName());
    }

    @Test
    void adminRegistersASensorOnEquipmentOfTheirOwnGym() {
        when(gymContextFacade.resolveGymIdForEquipment("eq-1")).thenReturn(Optional.of("gym-1"));
        when(gymContextFacade.isGymOwnedByAdmin("gym-1", 7L)).thenReturn(true);
        when(commandService.handle(any(RegisterMotionSensorCommand.class))).thenReturn(Result.success(sensor("eq-1")));

        var response = controller.registerMotionSensor(new RegisterMotionSensorResource("eq-1", null), authentication);

        assertEquals(201, response.getStatusCode().value());
    }

    @Test
    void registeringASensorOnAnotherAdminsGymIsForbidden() {
        when(gymContextFacade.resolveGymIdForEquipment("eq-1")).thenReturn(Optional.of("gym-2"));
        when(gymContextFacade.isGymOwnedByAdmin("gym-2", 7L)).thenReturn(false);

        var response = controller.registerMotionSensor(new RegisterMotionSensorResource("eq-1", null), authentication);

        assertEquals(403, response.getStatusCode().value());
        verify(commandService, never()).handle(any(RegisterMotionSensorCommand.class));
    }

    @Test
    void registeringASensorOnUnknownEquipmentIsNotFound() {
        when(gymContextFacade.resolveGymIdForEquipment("eq-9")).thenReturn(Optional.empty());

        var response = controller.registerMotionSensor(new RegisterMotionSensorResource("eq-9", null), authentication);

        assertEquals(404, response.getStatusCode().value());
        verify(commandService, never()).handle(any(RegisterMotionSensorCommand.class));
    }

    private static MotionSensor sensor(String equipmentId) {
        return new MotionSensor(1L, new MotionSensorId(), new EquipmentId(equipmentId), NOW, true, NOW, NOW, null);
    }
}
