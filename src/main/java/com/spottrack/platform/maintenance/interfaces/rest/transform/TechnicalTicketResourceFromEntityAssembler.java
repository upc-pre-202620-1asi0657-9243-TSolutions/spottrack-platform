package com.spottrack.platform.maintenance.interfaces.rest.transform;

import com.spottrack.platform.maintenance.domain.model.aggregates.TechnicalTicket;
import com.spottrack.platform.maintenance.interfaces.rest.resources.TechnicalTicketResource;

public class TechnicalTicketResourceFromEntityAssembler {

    public static TechnicalTicketResource toResourceFromEntity(TechnicalTicket ticket) {
        return toResourceFromEntity(ticket, null, null);
    }

    /** Same resource with the equipment and branch names a technician needs to find the machine. */
    public static TechnicalTicketResource toResourceFromEntity(TechnicalTicket ticket, String equipmentName, String branchName) {
        return new TechnicalTicketResource(
                ticket.getTicketId().uuid(),
                ticket.getMaintenanceId(),
                ticket.getEquipmentId(),
                ticket.getTechnicianId(),
                ticket.getDescription(),
                ticket.getPriority(),
                ticket.getType(),
                ticket.getTicketStatus(),
                ticket.getMaintenanceStatus(),
                ticket.getCreatedAt(),
                ticket.getStartedAt(),
                equipmentName,
                branchName
        );
    }
}
