package com.spottrack.platform.maintenance.interfaces.rest.transform;

import com.spottrack.platform.maintenance.application.commandServices.BlockScheduleFailure;
import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.interfaces.rest.resources.MaintenanceBlockResource;
import com.spottrack.platform.maintenance.interfaces.rest.resources.PeakHoursBlockedResource;
import com.spottrack.platform.shared.application.time.GymClock;

public class MaintenanceBlockResourceFromEntityAssembler {

    public static MaintenanceBlockResource toResourceFromEntity(MaintenanceBlock block, GymClock clock) {
        return new MaintenanceBlockResource(block.getBlockId().uuid(), block.getEquipmentId(),
                clock.fromInstant(block.getStartsAt()), clock.fromInstant(block.getEndsAt()), clock.zone().getId(),
                block.getReason(), block.getStatus().name(), block.isCausedUnavailability());
    }

    public static PeakHoursBlockedResource toResourceFromPeakFailure(BlockScheduleFailure.PeakHoursTouched failure, GymClock clock) {
        var advice = failure.alternatives().isEmpty()
                ? "No free valley interval of that length was found in the next days."
                : "Pick one of the alternatives, which avoid every peak hour.";
        return new PeakHoursBlockedResource(
                "MAINTENANCE_BLOCK_PEAK_HOURS",
                "The requested interval falls in peak hours",
                "Preventive maintenance cannot block a machine while the branch is busy. " + advice,
                failure.demandSource().name(),
                clock.zone().getId(),
                failure.peakSlots().stream()
                        .map(s -> new PeakHoursBlockedResource.PeakSlot(s.day().name(), s.hour())).toList(),
                failure.alternatives().stream()
                        .map(i -> new PeakHoursBlockedResource.Alternative(i.start(), i.end())).toList());
    }
}
