package com.spottrack.platform.maintenance.domain.repositories;

import com.spottrack.platform.maintenance.domain.model.entities.SparePartMovement;

import java.util.List;

public interface SparePartMovementRepository {
    SparePartMovement save(SparePartMovement movement);

    /** Newest first. */
    List<SparePartMovement> findBySparePartId(String sparePartId);

    /** Usages registered on the ticket, newest first. */
    List<SparePartMovement> findUsagesByTicketId(String ticketId);
}
