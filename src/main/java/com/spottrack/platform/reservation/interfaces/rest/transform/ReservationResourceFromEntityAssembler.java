package com.spottrack.platform.reservation.interfaces.rest.transform;

import com.spottrack.platform.reservation.domain.model.aggregates.Reservation;
import com.spottrack.platform.reservation.interfaces.rest.resources.ReservationResource;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * Converts the Reservation aggregate into the HTTP response resource.
 * Unwraps the ReservationId value object to a plain string for the response.
 */
public class ReservationResourceFromEntityAssembler {

    public static ReservationResource toResourceFromEntity(Reservation reservation) {
        return toResourceFromEntity(reservation, ZoneId.systemDefault());
    }

    /**
     * The aggregate keeps wall-clock times of the server clock (Clock.systemDefaultZone()), so they are
     * placed in that zone before being sent with their offset.
     */
    public static ReservationResource toResourceFromEntity(Reservation reservation, ZoneId serverZone) {
        return new ReservationResource(
                reservation.getId().uuid(),
                reservation.getClientId().clientId(),
                reservation.getEquipmentId().uuid(),
                reservation.getStatus().name(),
                withOffset(reservation.getStartedAt(), serverZone),
                withOffset(reservation.getTimerExpiry(), serverZone),
                withOffset(reservation.getHoldExpiresAt(), serverZone),
                reservation.getTimeInterval().startTime().toString(),
                reservation.getTimeInterval().endTime().toString()
        );
    }

    private static OffsetDateTime withOffset(LocalDateTime wallClock, ZoneId zone) {
        return wallClock == null ? null : wallClock.atZone(zone).toOffsetDateTime();
    }
}
