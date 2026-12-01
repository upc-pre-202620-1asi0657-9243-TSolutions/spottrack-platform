package com.spottrack.platform.maintenance.infrastructure.scheduling.configuration;

import com.spottrack.platform.maintenance.domain.model.valueobjects.HourRange;
import com.spottrack.platform.maintenance.domain.services.MaintenanceBlockingPolicy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;
import java.util.List;

/**
 * The numbers behind the maintenance blocking policy. They are our own decision, not a US24 criterion, and
 * every one of them can be changed through the {@code spottrack.maintenance.blocking.*} properties.
 */
@Configuration
public class MaintenanceBlockingConfiguration {

    @Bean
    public MaintenanceBlockingPolicy maintenanceBlockingPolicy(
            @Value("${spottrack.maintenance.blocking.peak-percentile:20}") double peakPercentile,
            @Value("${spottrack.maintenance.blocking.min-history-sessions:30}") int minHistorySessions,
            @Value("${spottrack.maintenance.blocking.fallback-peak-ranges:6-9,18-21}") String fallbackPeakRanges,
            @Value("${spottrack.maintenance.blocking.suggestion-count:3}") int suggestionCount,
            @Value("${spottrack.maintenance.blocking.suggestion-days:7}") int suggestionDays,
            @Value("${spottrack.maintenance.blocking.suggestion-step-minutes:30}") int stepMinutes) {
        return new MaintenanceBlockingPolicy(new MaintenanceBlockingPolicy.Settings(peakPercentile,
                minHistorySessions, parseRanges(fallbackPeakRanges), suggestionCount, suggestionDays, stepMinutes));
    }

    static List<HourRange> parseRanges(String text) {
        if (text == null || text.isBlank()) return List.of();
        return Arrays.stream(text.split(","))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .map(part -> {
                    var bounds = part.split("-");
                    if (bounds.length != 2) {
                        throw new IllegalArgumentException("Peak range '" + part + "' must look like 6-9");
                    }
                    return new HourRange(Integer.parseInt(bounds[0].trim()), Integer.parseInt(bounds[1].trim()));
                })
                .toList();
    }
}
