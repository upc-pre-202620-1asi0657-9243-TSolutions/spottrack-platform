package com.spottrack.platform.maintenance.interfaces.acl;

import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;

import java.util.Collection;
import java.util.Set;

public interface MaintenanceContextFacade {

    /**
     * Registers a technician in the maintenance roster linked to an IAM user and the admin that owns it.
     * Returns the technicianId used in tickets and assignments.
     */
    Result<String, ApplicationError> provisionTechnician(Long userId, Long adminUserId, String name);

    /**
     * Returns UUIDs of equipment that currently have an unresolved technical ticket,
     * so reservation alternatives do not suggest broken machines (US14).
     */
    Set<String> findEquipmentIdsWithOpenTickets();

    /**
     * Tickets, completion costs and spare part usages registered for the given equipment, so reports can show what
     * maintenance really cost. Empty when the equipment has no maintenance history.
     */
    MaintenanceActivitySnapshot findMaintenanceActivity(Collection<String> equipmentIds);
}
