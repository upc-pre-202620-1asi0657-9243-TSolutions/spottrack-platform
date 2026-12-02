package com.spottrack.platform.reservation.interfaces.rest.resources;

import com.spottrack.platform.reservation.domain.model.valueobjects.ReservationStatus;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

/**
 * Response body for Reservation endpoints.
 * timerExpiry is null until StartReservationTimer is called.
 * holdExpiresAt is the end of the 10-minute express hold (null for non-express reservations).
 * The instants carry their UTC offset so clients do not mistake the server clock for their own.
 */
public record ReservationResource(
        String id,
        Long clientId,
        String equipmentId,
        String status,
        @Schema(description = "When the reservation was made, with its UTC offset", example = "2026-12-02T03:48:50Z")
        OffsetDateTime startedAt,
        @Schema(description = "When the usage timer ends, with its UTC offset; null until started")
        OffsetDateTime timerExpiry,
        @Schema(description = "End of the express hold; null for non-express reservations")
        OffsetDateTime holdExpiresAt,
        String startTime,   // from timeInterval
        String endTime      // from timeInterval
) {}