package com.spottrack.platform.monitoring.interfaces.rest;

import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.application.internal.outboundservices.tokens.TokenService;
import com.spottrack.platform.iam.infrastructure.authorization.sfs.configuration.WebSecurityConfiguration;
import com.spottrack.platform.iam.infrastructure.authorization.sfs.pipeline.BearerAuthorizationRequestFilter;
import com.spottrack.platform.iam.infrastructure.authorization.sfs.pipeline.UnauthorizedRequestHandlerEntryPoint;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.monitoring.application.commandServices.GymSimulationCommandService;
import com.spottrack.platform.monitoring.application.ports.SimulationSettings;
import com.spottrack.platform.monitoring.application.queryservices.GymSimulationQueryService;
import com.spottrack.platform.monitoring.domain.model.commands.UpdateGymSimulationCommand;
import com.spottrack.platform.monitoring.domain.model.queries.GetGymSimulationQuery;
import com.spottrack.platform.monitoring.domain.model.queries.GetSimulatedDevicesQuery;
import com.spottrack.platform.monitoring.domain.model.valueobjects.GymSimulationStatus;
import com.spottrack.platform.monitoring.domain.model.valueobjects.SimulatedDevice;
import com.spottrack.platform.shared.application.result.Result;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest
@AutoConfigureMockMvc(addFilters = false)
@Import({SimulationController.class,
        WebSecurityConfiguration.class, UnauthorizedRequestHandlerEntryPoint.class, BearerAuthorizationRequestFilter.class})
class SimulationControllerSecurityTest {

    /** Keeps PlatformApplication (and its @EnableJpaAuditing) out of this web slice. */
    @SpringBootConfiguration
    static class WebSliceConfiguration {
    }

    private static final String DEVICES_URL = "/api/v1/monitoring/simulation/devices";
    private static final String GYM_URL = "/api/v1/monitoring/simulation/gyms/gym-1";
    private static final String DEVICE = "066dd222-31ed-496a-bddf-e4711b0ee957";

    @Autowired
    private WebApplicationContext context;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;

    private MockMvc mockMvc;

    @MockitoBean private TokenService tokenService;
    @MockitoBean private UserDetailsService userDetailsService;
    @MockitoBean private GymSimulationCommandService commandService;
    @MockitoBean private GymSimulationQueryService queryService;
    @MockitoBean private SimulationSettings simulationSettings;
    @MockitoBean private GymContextFacade gymContextFacade;
    @MockitoBean private IamContextFacade iamContextFacade;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).addFilters(springSecurityFilterChain).build();

        when(tokenService.validateToken("admin-token")).thenReturn(true);
        when(tokenService.getUsernameFromToken("admin-token")).thenReturn("admin");
        when(userDetailsService.loadUserByUsername("admin"))
                .thenReturn(User.withUsername("admin").password("x").roles("ADMIN").build());
        when(tokenService.validateToken("client-token")).thenReturn(true);
        when(tokenService.getUsernameFromToken("client-token")).thenReturn("client");
        when(userDetailsService.loadUserByUsername("client"))
                .thenReturn(User.withUsername("client").password("x").roles("CLIENT").build());
        when(iamContextFacade.fetchUserIdByUsername("admin")).thenReturn(Optional.of(7L));
        when(gymContextFacade.findGymName("gym-1")).thenReturn(Optional.of("Gym One"));
        when(gymContextFacade.isGymOwnedByAdmin("gym-1", 7L)).thenReturn(true);

        when(simulationSettings.isConfigured()).thenReturn(true);
        when(simulationSettings.tokenMatches("sim-token")).thenReturn(true);
        when(queryService.handle(any(GetSimulatedDevicesQuery.class)))
                .thenReturn(List.of(new SimulatedDevice(DEVICE, DEVICE, "derived-secret", "default")));
    }

    // --- device feed: X-Simulator-Token, not a JWT ---

    @Test
    void feedWithTheSimulatorTokenListsTheDevices() throws Exception {
        mockMvc.perform(get(DEVICES_URL).header(SimulationController.TOKEN_HEADER, "sim-token"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$[0].deviceId").value(DEVICE))
                .andExpect(jsonPath("$[0].username").value(DEVICE))
                .andExpect(jsonPath("$[0].password").value("derived-secret"))
                .andExpect(jsonPath("$[0].payloadProfile").value("default"));
    }

    @Test
    void feedWithoutTheTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(DEVICES_URL)).andExpect(status().isUnauthorized());

        verifyNoInteractions(queryService);
    }

    @Test
    void feedWithAWrongTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(DEVICES_URL).header(SimulationController.TOKEN_HEADER, "nope"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(queryService);
    }

    @Test
    void feedDoesNotAcceptAnAdminJwtInsteadOfTheToken() throws Exception {
        mockMvc.perform(get(DEVICES_URL).header("Authorization", "Bearer admin-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void feedIsUnavailableWhileTheTokenIsNotConfigured() throws Exception {
        when(simulationSettings.isConfigured()).thenReturn(false);

        mockMvc.perform(get(DEVICES_URL).header(SimulationController.TOKEN_HEADER, "sim-token"))
                .andExpect(status().isServiceUnavailable());

        verifyNoInteractions(queryService);
    }

    // --- per-gym setting: ADMIN owning the gym ---

    @Test
    void ownerReadsTheGymSetting() throws Exception {
        when(queryService.handle(new GetGymSimulationQuery("gym-1"))).thenReturn(new GymSimulationStatus("gym-1", false, 4));

        mockMvc.perform(get(GYM_URL).header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gymId").value("gym-1"))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.sensorCount").value(4));
    }

    @Test
    void ownerEnablesSimulatedTraffic() throws Exception {
        when(commandService.handle(new UpdateGymSimulationCommand("gym-1", true)))
                .thenReturn(Result.success(new GymSimulationStatus("gym-1", true, 4)));

        mockMvc.perform(put(GYM_URL).header("Authorization", "Bearer admin-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.sensorCount").value(4));

        verify(commandService).handle(new UpdateGymSimulationCommand("gym-1", true));
    }

    @Test
    void updateWithoutEnabledIsABadRequest() throws Exception {
        mockMvc.perform(put(GYM_URL).header("Authorization", "Bearer admin-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(commandService);
    }

    @Test
    void gymSettingWithoutJwtIsUnauthorized() throws Exception {
        mockMvc.perform(get(GYM_URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(put(GYM_URL).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void gymSettingAsClientIsForbidden() throws Exception {
        mockMvc.perform(put(GYM_URL).header("Authorization", "Bearer client-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(commandService);
    }

    @Test
    void gymOfAnotherAdminIsForbidden() throws Exception {
        when(gymContextFacade.isGymOwnedByAdmin("gym-1", 7L)).thenReturn(false);

        mockMvc.perform(put(GYM_URL).header("Authorization", "Bearer admin-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(commandService);
    }

    @Test
    void unknownGymIsNotFound() throws Exception {
        when(gymContextFacade.findGymName("gym-x")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/monitoring/simulation/gyms/gym-x").header("Authorization", "Bearer admin-token"))
                .andExpect(status().isNotFound());
    }
}
