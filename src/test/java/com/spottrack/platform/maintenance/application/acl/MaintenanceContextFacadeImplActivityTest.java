package com.spottrack.platform.maintenance.application.acl;

import com.spottrack.platform.maintenance.application.commandServices.MaintenanceCommandService;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartMovementType;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TicketType;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities.MaintenanceLogPersistenceEntity;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities.SparePartMovementPersistenceEntity;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities.TechnicalTicketPersistenceEntity;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories.MaintenanceLogJpaRepository;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories.SparePartMovementJpaRepository;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories.TechnicalTicketJpaRepository;
import com.spottrack.platform.shared.application.time.GymClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MaintenanceContextFacadeImplActivityTest {

    private TechnicalTicketJpaRepository tickets;
    private MaintenanceLogJpaRepository logs;
    private SparePartMovementJpaRepository movements;
    private MaintenanceContextFacadeImpl facade;

    @BeforeEach
    void setUp() {
        tickets = mock(TechnicalTicketJpaRepository.class);
        logs = mock(MaintenanceLogJpaRepository.class);
        movements = mock(SparePartMovementJpaRepository.class);
        var gymClock = new GymClock(ZoneId.of("America/Lima"), Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC),
                () -> ZoneOffset.UTC);
        facade = new MaintenanceContextFacadeImpl(mock(MaintenanceCommandService.class), tickets, logs, movements, gymClock);
    }

    @Test
    void joinsCompletionCostsAndPartUsagesToTheEquipmentOfTheirTicket() {
        when(tickets.findByEquipmentIdIn(List.of("eq-1"))).thenReturn(List.of(
                ticket("t-1", "eq-1", TicketType.CORRECTIVE, "RESOLVED"),
                ticket("t-2", "eq-1", TicketType.PREVENTIVE, "OPEN")));
        when(logs.findByTicketIdIn(Set.of("t-1", "t-2"))).thenReturn(List.of(
                log("t-1", new BigDecimal("180.50"), LocalDateTime.of(2026, 11, 20, 15, 0))));
        when(movements.findByTicketIdInAndType(Set.of("t-1", "t-2"), SparePartMovementType.USAGE)).thenReturn(List.of(
                usage("t-1", -2, Instant.parse("2026-11-20T14:00:00Z"))));

        var activity = facade.findMaintenanceActivity(List.of("eq-1"));

        assertEquals(2, activity.tickets().size());
        assertTrue(activity.tickets().stream().filter(t -> t.ticketId().equals("t-1")).findFirst().orElseThrow().resolved());
        assertFalse(activity.tickets().stream().filter(t -> t.ticketId().equals("t-2")).findFirst().orElseThrow().resolved());

        var completion = activity.completions().getFirst();
        assertEquals("eq-1", completion.equipmentId());
        assertEquals("CORRECTIVE", completion.type());
        assertEquals(new BigDecimal("180.50"), completion.cost());
        assertEquals(Instant.parse("2026-11-20T15:00:00Z"), completion.completedAt(), "stored on the UTC storage clock");

        var usage = activity.partUsages().getFirst();
        assertEquals("eq-1", usage.equipmentId());
        assertEquals(2, usage.units(), "usage movements are negative in the ledger");
    }

    @Test
    void equipmentWithoutTicketsHasNoActivityAndSkipsTheOtherLookups() {
        when(tickets.findByEquipmentIdIn(any())).thenReturn(List.of());

        var activity = facade.findMaintenanceActivity(List.of("eq-9"));

        assertTrue(activity.tickets().isEmpty());
        assertTrue(activity.completions().isEmpty());
        verify(logs, never()).findByTicketIdIn(anyCollection());
        verify(movements, never()).findByTicketIdInAndType(anyCollection(), eq(SparePartMovementType.USAGE));
    }

    @Test
    void noEquipmentMeansNoQuery() {
        assertTrue(facade.findMaintenanceActivity(List.of()).tickets().isEmpty());
        verify(tickets, never()).findByEquipmentIdIn(anyCollection());
    }

    private static TechnicalTicketPersistenceEntity ticket(String id, String equipmentId, TicketType type, String status) {
        var entity = new TechnicalTicketPersistenceEntity();
        entity.setTicketId(id);
        entity.setEquipmentId(equipmentId);
        entity.setType(type);
        entity.setTicketStatus(status);
        return entity;
    }

    private static MaintenanceLogPersistenceEntity log(String ticketId, BigDecimal cost, LocalDateTime completedAt) {
        var entity = new MaintenanceLogPersistenceEntity();
        entity.setTicketId(ticketId);
        entity.setCost(cost);
        entity.setCompletedAt(completedAt);
        return entity;
    }

    private static SparePartMovementPersistenceEntity usage(String ticketId, int quantity, Instant occurredAt) {
        var entity = new SparePartMovementPersistenceEntity();
        entity.setTicketId(ticketId);
        entity.setType(SparePartMovementType.USAGE);
        entity.setQuantity(quantity);
        entity.setOccurredAt(occurredAt);
        return entity;
    }
}
