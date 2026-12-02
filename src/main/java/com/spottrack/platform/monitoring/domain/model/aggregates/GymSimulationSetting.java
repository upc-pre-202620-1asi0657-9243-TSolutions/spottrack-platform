package com.spottrack.platform.monitoring.domain.model.aggregates;

import com.spottrack.platform.shared.domain.model.aggregates.AbstractDomainAggregateRoot;
import lombok.Getter;

/**
 * Whether an admin turned on simulated traffic for a gym: the IoT simulator then drives every
 * motion sensor of the gym over MQTT as if it were real. Off unless an admin enables it.
 */
@Getter
public class GymSimulationSetting extends AbstractDomainAggregateRoot<GymSimulationSetting> {
    private final Long id;
    private final String gymId;
    private boolean enabled;

    public GymSimulationSetting(Long id, String gymId, boolean enabled) {
        if (gymId == null || gymId.isBlank()) {
            throw new IllegalArgumentException("gymSimulationSetting.error.gymId.notBlank");
        }
        this.id = id;
        this.gymId = gymId;
        this.enabled = enabled;
    }

    public static GymSimulationSetting disabledFor(String gymId) {
        return new GymSimulationSetting(null, gymId, false);
    }

    public void enable() {
        this.enabled = true;
    }

    public void disable() {
        this.enabled = false;
    }
}
