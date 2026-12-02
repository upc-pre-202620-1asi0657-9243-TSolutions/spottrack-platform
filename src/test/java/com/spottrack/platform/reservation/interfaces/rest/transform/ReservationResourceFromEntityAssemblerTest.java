package com.spottrack.platform.reservation.interfaces.rest.transform;

import com.spottrack.platform.reservation.domain.model.aggregates.Reservation;
import org.junit.jupiter.api.Test;

import java.sql.Time;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ReservationResourceFromEntityAssemblerTest {

    private static Reservation reservation(LocalDateTime timerExpiry) {
        return new Reservation("r-1", 5L, "eq-1", "ACTIVE",
                LocalDateTime.of(2026, 12, 2, 3, 48, 50), timerExpiry,
                LocalDateTime.of(2026, 12, 2, 3, 58, 50),
                Time.valueOf("22:48:50"), Time.valueOf("23:03:50"));
    }

    @Test
    void sendsTheServerWallClockWithItsOffset() {
        var resource = ReservationResourceFromEntityAssembler.toResourceFromEntity(reservation(null), ZoneOffset.UTC);

        assertEquals(OffsetDateTime.of(2026, 12, 2, 3, 48, 50, 0, ZoneOffset.UTC), resource.startedAt());
        assertEquals(OffsetDateTime.of(2026, 12, 2, 3, 58, 50, 0, ZoneOffset.UTC), resource.holdExpiresAt());
        assertNull(resource.timerExpiry());
        assertEquals("22:48:50", resource.startTime());
    }

    @Test
    void keepsTheSameInstantWhenTheServerRunsInAnotherZone() {
        var resource = ReservationResourceFromEntityAssembler.toResourceFromEntity(
                reservation(LocalDateTime.of(2026, 12, 1, 23, 3, 50)), ZoneId.of("America/Lima"));

        assertEquals(ZoneOffset.ofHours(-5), resource.startedAt().getOffset());
        assertEquals(OffsetDateTime.of(2026, 12, 2, 4, 3, 50, 0, ZoneOffset.UTC).toInstant(),
                resource.timerExpiry().toInstant());
    }
}
