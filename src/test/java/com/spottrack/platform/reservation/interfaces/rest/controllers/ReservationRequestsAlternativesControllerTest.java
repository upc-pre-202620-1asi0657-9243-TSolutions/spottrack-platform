package com.spottrack.platform.reservation.interfaces.rest.controllers;

import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.maintenance.interfaces.acl.MaintenanceContextFacade;
import com.spottrack.platform.profiles.interfaces.acl.ProfilesContextFacade;
import com.spottrack.platform.reservation.application.commandServices.ReservationRequestCommandService;
import com.spottrack.platform.reservation.application.queryservices.ReservationRequestQueryService;
import com.spottrack.platform.reservation.domain.model.aggregates.ReservationRequest;
import com.spottrack.platform.reservation.domain.model.queries.GetReservationRequestByUuidQuery;
import com.spottrack.platform.reservation.domain.model.valueobjects.ClientId;
import com.spottrack.platform.reservation.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.reservation.interfaces.rest.resources.AlternativeEquipmentResource;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import com.spottrack.platform.shared.domain.model.valueobjects.MuscleGroup;
import com.spottrack.platform.shared.interfaces.rest.guards.GymMembershipAccessGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.TestingAuthenticationToken;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReservationRequestsAlternativesControllerTest {

    private ReservationRequestQueryService queryService;
    private ProfilesContextFacade profilesContextFacade;
    private GymContextFacade gymContextFacade;
    private MaintenanceContextFacade maintenanceContextFacade;
    private ReservationRequestsController controller;
    private TestingAuthenticationToken clientAuth;

    @BeforeEach
    void setUp() {
        queryService = mock(ReservationRequestQueryService.class);
        profilesContextFacade = mock(ProfilesContextFacade.class);
        gymContextFacade = mock(GymContextFacade.class);
        maintenanceContextFacade = mock(MaintenanceContextFacade.class);
        controller = new ReservationRequestsController(
                mock(ReservationRequestCommandService.class),
                queryService,
                mock(IamContextFacade.class),
                profilesContextFacade,
                gymContextFacade,
                mock(GymMembershipAccessGuard.class),
                maintenanceContextFacade);
        clientAuth = new TestingAuthenticationToken("member@spottrack.com", null, "ROLE_CLIENT");

        when(profilesContextFacade.fetchClientIdByEmail("member@spottrack.com")).thenReturn(15L);
        var request = mock(ReservationRequest.class);
        when(request.getClientId()).thenReturn(new ClientId(15L));
        when(request.getEquipmentId()).thenReturn(new EquipmentId("eq-busy-chest"));
        when(queryService.handle(new GetReservationRequestByUuidQuery("req-1"))).thenReturn(Optional.of(request));
        when(gymContextFacade.findEquipmentSnapshotById("eq-busy-chest"))
                .thenReturn(Optional.of(new EquipmentSnapshot(
                        "eq-busy-chest", "Banco Press", "BP-1", EquipmentStatus.OCCUPIED, "zone-1", MuscleGroup.CHEST)));
        when(gymContextFacade.resolveGymIdForEquipment("eq-busy-chest")).thenReturn(Optional.of("gym-1"));
    }

    @Test
    void returnsAvailableMachinesOfSameMuscleGroupExcludingOpenTickets() {
        when(gymContextFacade.findAvailableAlternativeSnapshots(MuscleGroup.CHEST, "gym-1", "eq-busy-chest"))
                .thenReturn(List.of(
                        new EquipmentSnapshot("eq-free-chest", "Polea Cruzada", "PC-1", EquipmentStatus.AVAILABLE, "zone-1", MuscleGroup.CHEST),
                        new EquipmentSnapshot("eq-broken-chest", "Press Inclinado", "PI-2", EquipmentStatus.AVAILABLE, "zone-1", MuscleGroup.CHEST)));
        when(maintenanceContextFacade.findEquipmentIdsWithOpenTickets()).thenReturn(Set.of("eq-broken-chest"));

        var response = controller.viewAlternatives(clientAuth, "req-1", null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        @SuppressWarnings("unchecked")
        var body = (List<AlternativeEquipmentResource>) response.getBody();
        assertEquals(1, body.size());
        assertEquals("eq-free-chest", body.getFirst().equipmentId());
        assertEquals(MuscleGroup.CHEST, body.getFirst().muscleGroup());
    }

    @Test
    void respectsExplicitMuscleGroupFilterQueryParam() {
        when(gymContextFacade.findAvailableAlternativeSnapshots(MuscleGroup.BACK, "gym-1", "eq-busy-chest"))
                .thenReturn(List.of(
                        new EquipmentSnapshot("eq-free-back", "Jalón al Pecho", "JP-1", EquipmentStatus.AVAILABLE, "zone-2", MuscleGroup.BACK)));
        when(maintenanceContextFacade.findEquipmentIdsWithOpenTickets()).thenReturn(Set.of());

        var response = controller.viewAlternatives(clientAuth, "req-1", MuscleGroup.BACK);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        @SuppressWarnings("unchecked")
        var body = (List<AlternativeEquipmentResource>) response.getBody();
        assertEquals(1, body.size());
        assertEquals(MuscleGroup.BACK, body.getFirst().muscleGroup());
        verify(gymContextFacade).findAvailableAlternativeSnapshots(MuscleGroup.BACK, "gym-1", "eq-busy-chest");
    }

    @Test
    void returnsEmptyListWhenAllMatchingAlternativesAreBusyOrBroken() {
        when(gymContextFacade.findAvailableAlternativeSnapshots(MuscleGroup.CHEST, "gym-1", "eq-busy-chest"))
                .thenReturn(List.of());
        when(maintenanceContextFacade.findEquipmentIdsWithOpenTickets()).thenReturn(Set.of());

        var response = controller.viewAlternatives(clientAuth, "req-1", null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        @SuppressWarnings("unchecked")
        var body = (List<AlternativeEquipmentResource>) response.getBody();
        assertTrue(body.isEmpty());
    }
}
