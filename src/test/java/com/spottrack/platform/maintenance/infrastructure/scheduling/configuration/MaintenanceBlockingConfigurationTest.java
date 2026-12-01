package com.spottrack.platform.maintenance.infrastructure.scheduling.configuration;

import com.spottrack.platform.maintenance.domain.model.valueobjects.HourRange;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MaintenanceBlockingConfigurationTest {

    @Test
    void parsesTheConfiguredFallbackRanges() {
        assertEquals(List.of(new HourRange(6, 9), new HourRange(18, 21)),
                MaintenanceBlockingConfiguration.parseRanges(" 6-9, 18-21 "));
    }

    @Test
    void anEmptyValueMeansNoFallbackRanges() {
        assertEquals(List.of(), MaintenanceBlockingConfiguration.parseRanges(""));
    }

    @Test
    void aMalformedRangeFailsAtStartup() {
        assertThrows(IllegalArgumentException.class, () -> MaintenanceBlockingConfiguration.parseRanges("6"));
        assertThrows(IllegalArgumentException.class, () -> MaintenanceBlockingConfiguration.parseRanges("9-6"));
    }
}
