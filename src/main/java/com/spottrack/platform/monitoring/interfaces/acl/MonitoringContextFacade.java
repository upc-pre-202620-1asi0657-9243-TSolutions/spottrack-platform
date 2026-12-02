package com.spottrack.platform.monitoring.interfaces.acl;

import java.util.Collection;
import java.util.List;

public interface MonitoringContextFacade {

    /**
     * Use in progress on the given equipment, so reports can count it before the session ends. Only trackers that
     * already captured motion are returned; a finished session is no longer open.
     */
    List<OpenUsageSnapshot> findOpenUsage(Collection<String> equipmentIds);
}
