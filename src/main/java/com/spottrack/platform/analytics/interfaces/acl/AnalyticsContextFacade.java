package com.spottrack.platform.analytics.interfaces.acl;

public interface AnalyticsContextFacade {

    /**
     * Demand over the last {@code weeks} full weeks, ending yesterday on the gym's clock (today is still
     * running). Scoped to the branch when {@code branchId} is not null, otherwise to the gym.
     */
    DemandSnapshot fetchDemand(String gymId, String branchId, int weeks);
}
