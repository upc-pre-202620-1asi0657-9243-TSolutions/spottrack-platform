package com.spottrack.platform.maintenance.interfaces.events;

/** A usage left a spare part at or below its minimum level and its restock alert was not raised yet. */
public record SparePartBelowMinimumIntegrationEvent(String sparePartId, String gymId, String branchId,
                                                    String partName, int quantityOnHand, int minimumLevel,
                                                    String ticketId, String equipmentId) {
}
