package com.spottrack.platform.monitoring.domain.model.events;

import com.spottrack.platform.monitoring.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.monitoring.domain.model.valueobjects.SessionTrackerId;

import java.time.LocalDateTime;

/**
 * firstActivityAt/activityEndedAt bound the period the equipment was really in use;
 * both are null when the session never captured motion. trueActivitySeconds is a plain
 * count so sessions longer than a day can't wrap like a time of day would.
 */
public record SessionTimeCalculatedEvent(SessionTrackerId sessionTrackerId, EquipmentId equipmentId, long trueActivitySeconds,
                                         LocalDateTime firstActivityAt, LocalDateTime activityEndedAt) {
}
