package com.spottrack.platform.gym.interfaces.rest.controllers;

import com.spottrack.platform.gym.application.commandServices.GymCommandService;
import com.spottrack.platform.gym.application.queryservices.EquipmentQueryService;
import com.spottrack.platform.gym.application.queryservices.GymQueryService;
import com.spottrack.platform.gym.domain.model.aggregates.Gym;
import com.spottrack.platform.gym.domain.model.entities.GymWhitelistEntry;
import com.spottrack.platform.gym.domain.model.queries.GetGymById;
import com.spottrack.platform.gym.domain.model.queries.GetWhitelistByGymIdQuery;
import com.spottrack.platform.gym.domain.model.valueobjects.Dni;
import com.spottrack.platform.gym.domain.model.valueobjects.GymId;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.gym.interfaces.rest.resources.WhitelistEntryResource;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.profiles.interfaces.acl.ClientSummary;
import com.spottrack.platform.profiles.interfaces.acl.ProfilesContextFacade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GymControllerWhitelistTest {

    private static final String GYM_ID = "gym-1";
    private static final String ADMIN_EMAIL = "admin@mail.com";
    private static final Long ADMIN_USER_ID = 42L;

    private GymQueryService gymQueryService;
    private ProfilesContextFacade profilesContextFacade;
    private GymController controller;

    @BeforeEach
    void setUp() {
        gymQueryService = mock(GymQueryService.class);
        var iamContextFacade = mock(IamContextFacade.class);
        profilesContextFacade = mock(ProfilesContextFacade.class);
        controller = new GymController(mock(GymCommandService.class), gymQueryService, iamContextFacade,
                profilesContextFacade, mock(GymContextFacade.class), mock(EquipmentQueryService.class));
        when(iamContextFacade.fetchUserIdByUsername(ADMIN_EMAIL)).thenReturn(Optional.of(ADMIN_USER_ID));
        when(gymQueryService.handle(any(GetGymById.class)))
                .thenReturn(Optional.of(new Gym(new GymId(GYM_ID), "Andes", ADMIN_USER_ID)));
    }

    @Test
    void whitelistShowsWhoSignedUpWithEachDniAndWhetherTheyJoined() {
        when(gymQueryService.handle(any(GetWhitelistByGymIdQuery.class))).thenReturn(List.of(
                new GymWhitelistEntry(GYM_ID, new Dni("11111111")),
                new GymWhitelistEntry(GYM_ID, new Dni("22222222")),
                new GymWhitelistEntry(GYM_ID, new Dni("33333333"))));
        when(profilesContextFacade.fetchClientSummaryByDni("11111111"))
                .thenReturn(Optional.of(new ClientSummary(7L, "Ana Torres", "ana@mail.com")));
        when(profilesContextFacade.hasAssociationWithGym(7L, GYM_ID)).thenReturn(true);
        when(profilesContextFacade.fetchClientSummaryByDni("22222222"))
                .thenReturn(Optional.of(new ClientSummary(8L, "Luis Rojas", "luis@mail.com")));
        when(profilesContextFacade.hasAssociationWithGym(8L, GYM_ID)).thenReturn(false);
        when(profilesContextFacade.fetchClientSummaryByDni("33333333")).thenReturn(Optional.empty());

        var response = controller.getWhitelist(admin(), GYM_ID);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(List.of(
                new WhitelistEntryResource(GYM_ID, "11111111", "Ana Torres", "ana@mail.com", true),
                new WhitelistEntryResource(GYM_ID, "22222222", "Luis Rojas", "luis@mail.com", false),
                new WhitelistEntryResource(GYM_ID, "33333333", null, null, false)), response.getBody());
    }

    private static UsernamePasswordAuthenticationToken admin() {
        return new UsernamePasswordAuthenticationToken(ADMIN_EMAIL, "n/a",
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
    }
}
