package com.spottrack.platform.analytics.interfaces.rest;

import com.spottrack.platform.analytics.application.queryservices.EquipmentPerformanceQueryService;
import com.spottrack.platform.analytics.domain.model.queries.GetEquipmentPerformanceQuery;
import com.spottrack.platform.analytics.domain.model.valueobjects.EquipmentPerformanceReport;
import com.spottrack.platform.analytics.interfaces.rest.resources.EquipmentPerformanceResource;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.iam.interfaces.acl.IamContextFacade;
import com.spottrack.platform.shared.application.time.GymClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EquipmentPerformanceControllerTest {

    /** 03:00 UTC on Dec 1st is still Nov 30th in Lima. */
    private static final GymClock GYM_CLOCK = new GymClock(ZoneId.of("America/Lima"),
            Clock.fixed(Instant.parse("2026-12-01T03:00:00Z"), ZoneOffset.UTC), () -> ZoneOffset.UTC);
    private static final String GYM_ID = "gym-1";
    private static final String ADMIN_EMAIL = "owner@gym.com";
    private static final LocalDate FROM = LocalDate.of(2026, 11, 1);
    private static final LocalDate TO = LocalDate.of(2026, 11, 30);

    private EquipmentPerformanceQueryService queryService;
    private GymContextFacade gymContextFacade;
    private EquipmentPerformanceController controller;

    @BeforeEach
    void setUp() {
        queryService = mock(EquipmentPerformanceQueryService.class);
        gymContextFacade = mock(GymContextFacade.class);
        var iamContextFacade = mock(IamContextFacade.class);
        controller = new EquipmentPerformanceController(queryService, gymContextFacade, iamContextFacade, GYM_CLOCK);
        when(iamContextFacade.fetchUserIdByUsername(ADMIN_EMAIL)).thenReturn(Optional.of(42L));
        when(gymContextFacade.isGymOwnedByAdmin(GYM_ID, 42L)).thenReturn(true);
        when(queryService.handle(any(GetEquipmentPerformanceQuery.class))).thenReturn(report());
    }

    @Test
    void ownerAdminGetsThePerformanceOfTheRequestedRange() {
        var response = controller.getEquipmentPerformance(admin(ADMIN_EMAIL), GYM_ID, FROM, TO);

        assertEquals(200, response.getStatusCode().value());
        var body = assertInstanceOf(EquipmentPerformanceResource.class, response.getBody());
        assertEquals(20.0, body.thresholds().underusedRate());
        var captor = ArgumentCaptor.forClass(GetEquipmentPerformanceQuery.class);
        verify(queryService).handle(captor.capture());
        assertEquals(FROM, captor.getValue().from());
        assertEquals(TO, captor.getValue().to());
    }

    @Test
    void defaultWindowEndsTodayOnTheGymsClock() {
        controller.getEquipmentPerformance(admin(ADMIN_EMAIL), GYM_ID, null, null);

        var captor = ArgumentCaptor.forClass(GetEquipmentPerformanceQuery.class);
        verify(queryService).handle(captor.capture());
        assertEquals(LocalDate.of(2026, 11, 30), captor.getValue().to());
        assertEquals(LocalDate.of(2026, 11, 24), captor.getValue().from());
    }

    @Test
    void anAdminWhoDoesNotOwnTheGymGets403() {
        var response = controller.getEquipmentPerformance(admin("intruder@gym.com"), GYM_ID, FROM, TO);

        assertEquals(403, response.getStatusCode().value());
        verify(queryService, never()).handle(any());
    }

    @Test
    void aClientGets403() {
        var client = new UsernamePasswordAuthenticationToken("ana@mail.com", null, List.of(new SimpleGrantedAuthority("ROLE_CLIENT")));

        assertEquals(403, controller.getEquipmentPerformance(client, GYM_ID, FROM, TO).getStatusCode().value());
        verify(queryService, never()).handle(any());
    }

    @Test
    void aRangeLongerThan366DaysIsRejected() {
        assertEquals(400, controller.getEquipmentPerformance(admin(ADMIN_EMAIL), GYM_ID, TO.minusDays(366), TO).getStatusCode().value());
        assertEquals(400, controller.getEquipmentPerformance(admin(ADMIN_EMAIL), GYM_ID, TO, FROM).getStatusCode().value());
        verify(queryService, never()).handle(any());
    }

    private static EquipmentPerformanceReport report() {
        var totals = new EquipmentPerformanceReport.Totals(0, 0, 0, null, 0, 0, 0, 0, List.of(),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, 0, 0, null);
        return new EquipmentPerformanceReport(GYM_ID, "Lima", FROM, TO, 6, 22, 20, 50, totals, List.of());
    }

    private static Authentication admin(String email) {
        return new UsernamePasswordAuthenticationToken(email, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
    }
}
