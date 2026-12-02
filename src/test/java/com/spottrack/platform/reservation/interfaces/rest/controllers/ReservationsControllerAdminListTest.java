package com.spottrack.platform.reservation.interfaces.rest.controllers;

import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.profiles.interfaces.acl.ProfilesContextFacade;
import com.spottrack.platform.reservation.application.commandServices.ReservationCommandService;
import com.spottrack.platform.reservation.application.queryservices.ReservationQueryService;
import com.spottrack.platform.reservation.domain.model.aggregates.Reservation;
import com.spottrack.platform.reservation.domain.model.queries.GetAllReservationsQuery;
import com.spottrack.platform.reservation.interfaces.rest.resources.ReservationResource;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import com.spottrack.platform.shared.interfaces.rest.guards.GymMembershipAccessGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.sql.Time;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReservationsControllerAdminListTest {

    private static final String ADMIN_EMAIL = "admin@gym.com";
    private static final Long ADMIN_USER_ID = 42L;

    private IamContextFacade iamContextFacade;
    private GymContextFacade gymContextFacade;
    private ReservationQueryService queryService;
    private ReservationsController controller;

    @BeforeEach
    void setUp() {
        iamContextFacade = mock(IamContextFacade.class);
        gymContextFacade = mock(GymContextFacade.class);
        queryService = mock(ReservationQueryService.class);
        controller = new ReservationsController(mock(ReservationCommandService.class), queryService, iamContextFacade,
                mock(ProfilesContextFacade.class), mock(GymMembershipAccessGuard.class), gymContextFacade);
    }

    @Test
    void adminOnlySeesReservationsOnTheirOwnEquipment() {
        when(iamContextFacade.fetchUserIdByUsername(ADMIN_EMAIL)).thenReturn(Optional.of(ADMIN_USER_ID));
        when(gymContextFacade.findEquipmentSnapshotsByAdminUserId(ADMIN_USER_ID)).thenReturn(List.of(
                new EquipmentSnapshot("eq-own", "Treadmill", "T5", EquipmentStatus.AVAILABLE, "zone-1")));
        when(queryService.handle(any(GetAllReservationsQuery.class))).thenReturn(List.of(
                reservation("r-own", "eq-own"), reservation("r-other-gym", "eq-other")));

        var response = controller.getAllReservations(admin());

        assertEquals(200, response.getStatusCode().value());
        var ids = ((List<?>) response.getBody()).stream().map(r -> ((ReservationResource) r).id()).toList();
        assertEquals(List.of("r-own"), ids);
    }

    @Test
    void unknownAdminGetsNotFound() {
        when(iamContextFacade.fetchUserIdByUsername(ADMIN_EMAIL)).thenReturn(Optional.empty());

        assertEquals(404, controller.getAllReservations(admin()).getStatusCode().value());
        verify(queryService, never()).handle(any(GetAllReservationsQuery.class));
    }

    private static Reservation reservation(String id, String equipmentId) {
        return new Reservation(id, 5L, equipmentId, "ENDED", LocalDateTime.of(2026, 12, 1, 10, 0), null, null,
                Time.valueOf("10:00:00"), Time.valueOf("10:30:00"));
    }

    private static UsernamePasswordAuthenticationToken admin() {
        return new UsernamePasswordAuthenticationToken(ADMIN_EMAIL, "n/a", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
    }
}
