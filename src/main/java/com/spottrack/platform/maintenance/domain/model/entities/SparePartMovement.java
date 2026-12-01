package com.spottrack.platform.maintenance.domain.model.entities;

import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartMovementType;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

/** One immutable line of a spare part's ledger: {@code quantity} is signed, negative for a usage. */
@Getter
public class SparePartMovement {

    private final String movementId;
    private final String sparePartId;
    private final SparePartMovementType type;
    private final int quantity;
    private final int quantityAfter;
    private final String ticketId;
    private final Long performedByUserId;
    private final String reason;
    private final Instant occurredAt;

    public SparePartMovement(String movementId, String sparePartId, SparePartMovementType type, int quantity,
                             int quantityAfter, String ticketId, Long performedByUserId, String reason,
                             Instant occurredAt) {
        this.movementId = movementId;
        this.sparePartId = sparePartId;
        this.type = type;
        this.quantity = quantity;
        this.quantityAfter = quantityAfter;
        this.ticketId = ticketId;
        this.performedByUserId = performedByUserId;
        this.reason = reason;
        this.occurredAt = occurredAt;
    }

    public static SparePartMovement usage(String sparePartId, int units, int quantityAfter, String ticketId,
                                          Long userId) {
        return of(sparePartId, SparePartMovementType.USAGE, -units, quantityAfter, ticketId, userId, null);
    }

    public static SparePartMovement restock(String sparePartId, int units, int quantityAfter, Long userId,
                                            String reason) {
        return of(sparePartId, SparePartMovementType.RESTOCK, units, quantityAfter, null, userId, reason);
    }

    public static SparePartMovement adjustment(String sparePartId, int delta, int quantityAfter, Long userId,
                                               String reason) {
        return of(sparePartId, SparePartMovementType.ADJUSTMENT, delta, quantityAfter, null, userId, reason);
    }

    private static SparePartMovement of(String sparePartId, SparePartMovementType type, int quantity,
                                        int quantityAfter, String ticketId, Long userId, String reason) {
        return new SparePartMovement(UUID.randomUUID().toString(), sparePartId, type, quantity, quantityAfter,
                ticketId, userId, reason, Instant.now());
    }
}
