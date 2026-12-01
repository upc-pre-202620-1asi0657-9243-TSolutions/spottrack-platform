package com.spottrack.platform.maintenance.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "One line of a spare part's ledger")
public record SparePartMovementResource(
        @Schema(description = "Movement identifier (UUID)") String movementId,
        @Schema(description = "Spare part identifier (UUID)") String sparePartId,
        @Schema(description = "USAGE, RESTOCK or ADJUSTMENT", example = "USAGE") String type,
        @Schema(description = "Signed units: negative for a usage", example = "-1") int quantity,
        @Schema(description = "Units in stock after the movement", example = "3") int quantityAfter,
        @Schema(description = "Ticket the part was used on; null unless USAGE", nullable = true) String ticketId,
        @Schema(description = "IAM user that made the movement", nullable = true) Long performedByUserId,
        @Schema(description = "Reason, mandatory for an ADJUSTMENT", nullable = true) String reason,
        @Schema(description = "When it happened (UTC)") Instant occurredAt
) {}
