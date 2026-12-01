package com.spottrack.platform.maintenance.application.internal.commandservices;

import com.spottrack.platform.maintenance.domain.model.entities.SparePartMovement;
import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartMovementType;
import com.spottrack.platform.maintenance.domain.repositories.SparePartMovementRepository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

class InMemorySparePartMovementRepository implements SparePartMovementRepository {

    private final List<SparePartMovement> stored = new ArrayList<>();

    @Override
    public SparePartMovement save(SparePartMovement movement) {
        stored.add(movement);
        return movement;
    }

    @Override
    public List<SparePartMovement> findBySparePartId(String sparePartId) {
        var result = new ArrayList<>(stored.stream().filter(m -> m.getSparePartId().equals(sparePartId)).toList());
        Collections.reverse(result);
        return result;
    }

    @Override
    public List<SparePartMovement> findUsagesByTicketId(String ticketId) {
        return stored.stream().filter(m -> m.getType() == SparePartMovementType.USAGE && ticketId.equals(m.getTicketId())).toList();
    }

    List<SparePartMovement> all() {
        return List.copyOf(stored);
    }
}
