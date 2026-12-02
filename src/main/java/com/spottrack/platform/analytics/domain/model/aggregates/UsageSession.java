package com.spottrack.platform.analytics.domain.model.aggregates;

import com.spottrack.platform.analytics.domain.model.valueobjects.UsageSessionId;
import com.spottrack.platform.shared.domain.model.aggregates.AbstractDomainAggregateRoot;
import lombok.Getter;
import lombok.Setter;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One finished period of real equipment use, as measured by its sensors. Every usage figure of the
 * analytics context (occupancy, heat, utilization, the PDF report) is built from these sessions.
 */
@Getter
public class UsageSession extends AbstractDomainAggregateRoot<UsageSession> {

    /**
     * Longest session a sensor can report. Anything longer is a broken reading (a session that was never closed, or
     * clocks out of sync) and would swamp every occupancy figure, so it is rejected instead of stored.
     */
    public static final Duration MAX_DURATION = Duration.ofHours(24);

    @Setter
    private Long id;

    private UsageSessionId usageSessionId;
    private String sessionTrackerId;
    private String equipmentId;
    private LocalDateTime startedAt;
    private LocalDateTime endedAt;

    public UsageSession(String sessionTrackerId, String equipmentId, LocalDateTime startedAt, LocalDateTime endedAt) {
        if (equipmentId == null || equipmentId.isBlank()) {
            throw new IllegalArgumentException("equipmentId must not be blank");
        }
        if (startedAt == null || endedAt == null || endedAt.isBefore(startedAt)) {
            throw new IllegalArgumentException("A usage session needs a start before its end");
        }
        if (Duration.between(startedAt, endedAt).compareTo(MAX_DURATION) > 0) {
            throw new IllegalArgumentException("A usage session cannot last more than " + MAX_DURATION.toHours() + " hours");
        }
        this.usageSessionId = new UsageSessionId(UUID.randomUUID().toString());
        this.sessionTrackerId = sessionTrackerId;
        this.equipmentId = equipmentId;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
    }

    public UsageSession(Long id, UsageSessionId usageSessionId, String sessionTrackerId, String equipmentId,
                        LocalDateTime startedAt, LocalDateTime endedAt) {
        this.id = id;
        this.usageSessionId = usageSessionId;
        this.sessionTrackerId = sessionTrackerId;
        this.equipmentId = equipmentId;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
    }
}
