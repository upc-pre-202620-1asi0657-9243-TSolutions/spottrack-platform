package com.spottrack.platform.monitoring.interfaces.events;

import java.time.LocalDateTime;

/**
 * startedAt/endedAt place the session on the timeline so Analytics can tell when
 * equipment was used, not just for how long. Both are null when the session never
 * captured motion. trueActivitySeconds is never negative.
 */
public record SessionTimeCalculatedAnalyticsIntegrationEvent(
        String sessionTrackerId,
        String equipmentId,
        long trueActivitySeconds,
        LocalDateTime startedAt,
        LocalDateTime endedAt
) {
}
