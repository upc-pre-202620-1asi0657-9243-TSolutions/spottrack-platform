package com.spottrack.platform.monitoring.infrastructure.simulation;

import com.spottrack.platform.monitoring.application.ports.SimulationSettings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SimulationConfiguration {

    @Bean
    public SimulationSettings simulationSettings(@Value("${simulation.api-token:}") String apiToken) {
        return new SimulationSettings(apiToken);
    }
}
