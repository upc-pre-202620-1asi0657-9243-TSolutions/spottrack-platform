package com.spottrack.platform.maintenance.application.internal.blocking;

import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.maintenance.domain.repositories.TechnicalTicketRepository;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** What a block may do to the equipment it covers, and when. */
@Component
public class BlockEquipmentGateway {

    private final GymContextFacade gymContextFacade;
    private final TechnicalTicketRepository ticketRepository;
    private final BlockTransitionGuard guard;

    public BlockEquipmentGateway(GymContextFacade gymContextFacade, TechnicalTicketRepository ticketRepository,
                                 BlockTransitionGuard guard) {
        this.gymContextFacade = gymContextFacade;
        this.ticketRepository = ticketRepository;
        this.guard = guard;
    }

    public Optional<EquipmentSnapshot> snapshotOf(String equipmentId) {
        return gymContextFacade.findEquipmentSnapshotById(equipmentId);
    }

    public boolean hasOpenTicket(String equipmentId) {
        return ticketRepository.hasOpenTicketForEquipment(equipmentId);
    }

    public void putUnderMaintenance(String equipmentId) {
        guard.runAsBlock(() -> gymContextFacade.updateEquipmentStatus(equipmentId, EquipmentStatus.MAINTENANCE));
    }

    /**
     * Gives the equipment back, but only when it is still in the MAINTENANCE the block left it in and no ticket
     * is open on it: a ticket, or anybody else's change, owns the status from then on.
     */
    public void releaseIfStillOurs(String equipmentId, boolean blockCausedUnavailability) {
        if (!blockCausedUnavailability) return;
        var status = snapshotOf(equipmentId).map(EquipmentSnapshot::status).orElse(null);
        if (status != EquipmentStatus.MAINTENANCE || hasOpenTicket(equipmentId)) return;
        guard.runAsBlock(() -> gymContextFacade.updateEquipmentStatus(equipmentId, EquipmentStatus.AVAILABLE));
    }
}
