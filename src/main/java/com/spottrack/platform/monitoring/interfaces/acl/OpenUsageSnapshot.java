package com.spottrack.platform.monitoring.interfaces.acl;

import java.time.LocalDateTime;

/**
 * Equipment use that is still going on: a session tracker that has captured motion but has not been reported as a
 * finished session yet. Timestamps are wall clocks of the storage zone, exactly like the finished sessions they
 * will become.
 *
 * @param sessionTrackerId tracker the use belongs to; the finished session will carry the same id
 * @param equipmentId      equipment being used
 * @param startedAt        first motion captured
 * @param endedAt          end of the activity so far: the later of the last signal and the window it announced,
 *                         never past the present
 */
public record OpenUsageSnapshot(String sessionTrackerId, String equipmentId,
                                LocalDateTime startedAt, LocalDateTime endedAt) {
}
