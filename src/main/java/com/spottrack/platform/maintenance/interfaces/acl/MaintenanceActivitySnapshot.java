package com.spottrack.platform.maintenance.interfaces.acl;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Read-only view of the maintenance work recorded for a set of equipment, for contexts that report on it.
 * Every figure is what technicians and admins actually registered: nothing is estimated here.
 *
 * @param tickets     every technical ticket of the equipment
 * @param completions completion logs, with the cost registered when the work was closed
 * @param partUsages  spare parts taken from stock for those tickets
 */
public record MaintenanceActivitySnapshot(List<Ticket> tickets, List<Completion> completions, List<PartUsage> partUsages) {

    public MaintenanceActivitySnapshot {
        tickets = List.copyOf(tickets);
        completions = List.copyOf(completions);
        partUsages = List.copyOf(partUsages);
    }

    public static MaintenanceActivitySnapshot empty() {
        return new MaintenanceActivitySnapshot(List.of(), List.of(), List.of());
    }

    /**
     * @param type     CORRECTIVE or PREVENTIVE
     * @param resolved whether the ticket is closed
     * @param openedAt when it was created, null when unknown
     */
    public record Ticket(String ticketId, String equipmentId, String type, boolean resolved, Instant openedAt) {
    }

    /**
     * @param type CORRECTIVE or PREVENTIVE, the type of the ticket the log belongs to
     * @param cost cost registered on the completion log (no currency is recorded with it)
     */
    public record Completion(String ticketId, String equipmentId, String type, BigDecimal cost, Instant completedAt) {
    }

    /** @param units units of one spare part taken from stock for the ticket */
    public record PartUsage(String ticketId, String equipmentId, int units, Instant occurredAt) {
    }
}
