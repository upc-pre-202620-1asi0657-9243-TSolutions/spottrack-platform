package com.spottrack.platform.monitoring.application.acl;

import com.spottrack.platform.monitoring.domain.repositories.SessionTrackerRepository;
import com.spottrack.platform.monitoring.interfaces.acl.MonitoringContextFacade;
import com.spottrack.platform.monitoring.interfaces.acl.OpenUsageSnapshot;
import com.spottrack.platform.shared.application.time.GymClock;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

@Service
public class MonitoringContextFacadeImpl implements MonitoringContextFacade {

    private final SessionTrackerRepository sessionTrackerRepository;
    private final GymClock gymClock;

    public MonitoringContextFacadeImpl(SessionTrackerRepository sessionTrackerRepository, GymClock gymClock) {
        this.sessionTrackerRepository = sessionTrackerRepository;
        this.gymClock = gymClock;
    }

    @Override
    public List<OpenUsageSnapshot> findOpenUsage(Collection<String> equipmentIds) {
        if (equipmentIds == null || equipmentIds.isEmpty()) return List.of();
        var ids = new HashSet<>(equipmentIds);
        // Trackers live in the storage zone, like the finished sessions they turn into.
        var now = gymClock.storageOf(gymClock.now());
        // Trackers are deleted as soon as their session is reported, so only open ones are left in the table.
        return sessionTrackerRepository.findAll().stream()
                .filter(t -> t.getFirstActivityAt() != null)
                .filter(t -> t.getEquipmentId() != null && ids.contains(t.getEquipmentId().uuid()))
                .map(t -> {
                    var end = t.activityEndAsOf(now);
                    if (end == null || end.isBefore(t.getFirstActivityAt())) return null;
                    return new OpenUsageSnapshot(t.getSessionTrackerId().uuid(), t.getEquipmentId().uuid(),
                            t.getFirstActivityAt(), end);
                })
                .filter(Objects::nonNull)
                .toList();
    }
}
