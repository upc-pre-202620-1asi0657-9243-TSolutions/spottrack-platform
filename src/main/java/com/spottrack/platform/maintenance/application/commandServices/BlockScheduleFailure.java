package com.spottrack.platform.maintenance.application.commandServices;

import com.spottrack.platform.maintenance.domain.model.valueobjects.DemandSource;
import com.spottrack.platform.maintenance.domain.model.valueobjects.PeakHours;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TimeInterval;
import com.spottrack.platform.shared.application.result.ApplicationError;

import java.util.List;

/** Why a block could not be scheduled. Times are the gym's wall clock. */
public sealed interface BlockScheduleFailure {

    /** Invalid input, unknown equipment, overlap with another block... */
    record Rejected(ApplicationError error) implements BlockScheduleFailure {
    }

    /** The interval touches peak hours; {@code alternatives} are up to three valley intervals of the same length. */
    record PeakHoursTouched(DemandSource demandSource, List<PeakHours.Slot> peakSlots,
                            List<TimeInterval> alternatives) implements BlockScheduleFailure {
        public PeakHoursTouched {
            peakSlots = List.copyOf(peakSlots);
            alternatives = List.copyOf(alternatives);
        }
    }
}
