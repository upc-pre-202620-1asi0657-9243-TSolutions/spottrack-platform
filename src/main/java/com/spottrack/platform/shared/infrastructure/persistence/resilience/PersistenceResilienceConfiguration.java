package com.spottrack.platform.shared.infrastructure.persistence.resilience;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Builds the persistence circuit breaker from {@code resilience.persistence.*} (DDR-08).
 * Count based window: the last N database calls decide whether the circuit opens.
 */
@Configuration
public class PersistenceResilienceConfiguration {

    private static final Logger log = LoggerFactory.getLogger(PersistenceResilienceConfiguration.class);
    static final String CIRCUIT_NAME = "persistence";

    @Bean
    public PersistenceCircuitBreaker persistenceCircuitBreaker(
            @Value("${resilience.persistence.failure-rate-threshold:50}") float failureRateThreshold,
            @Value("${resilience.persistence.sliding-window-size:10}") int slidingWindowSize,
            @Value("${resilience.persistence.minimum-number-of-calls:5}") int minimumNumberOfCalls,
            @Value("${resilience.persistence.wait-duration-in-open-state:10s}") Duration waitInOpenState,
            @Value("${resilience.persistence.permitted-calls-in-half-open-state:2}") int halfOpenCalls) {
        var config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(slidingWindowSize)
                .minimumNumberOfCalls(minimumNumberOfCalls)
                .failureRateThreshold(failureRateThreshold)
                .waitDurationInOpenState(waitInOpenState)
                .permittedNumberOfCallsInHalfOpenState(halfOpenCalls)
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .recordException(PersistenceCircuitBreaker::isPersistenceFailure)
                .build();
        var circuitBreaker = CircuitBreaker.of(CIRCUIT_NAME, config);
        circuitBreaker.getEventPublisher().onStateTransition(event ->
                log.warn("Persistence circuit breaker {}", event.getStateTransition()));
        return new PersistenceCircuitBreaker(circuitBreaker);
    }
}
