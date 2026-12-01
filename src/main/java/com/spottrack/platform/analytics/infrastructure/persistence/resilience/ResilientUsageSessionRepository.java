package com.spottrack.platform.analytics.infrastructure.persistence.resilience;

import com.spottrack.platform.analytics.domain.model.aggregates.UsageSession;
import com.spottrack.platform.analytics.domain.repositories.UsageSessionRepository;
import com.spottrack.platform.analytics.infrastructure.persistence.jpa.adapters.UsageSessionRepositoryImpl;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceCircuitBreaker;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * Puts the JPA usage session adapter behind the persistence circuit breaker (DDR-08).
 * Ended sessions are written here and the heatmap reads them from here; with the circuit
 * open both fail at once. The heatmap's degraded read is served by
 * {@link com.spottrack.platform.analytics.infrastructure.resilience.LastKnownUsageHeatmapQueryService}.
 */
@Primary
@Component
public class ResilientUsageSessionRepository implements UsageSessionRepository {

    private final UsageSessionRepositoryImpl delegate;
    private final PersistenceCircuitBreaker circuitBreaker;

    public ResilientUsageSessionRepository(UsageSessionRepositoryImpl delegate, PersistenceCircuitBreaker circuitBreaker) {
        this.delegate = delegate;
        this.circuitBreaker = circuitBreaker;
    }

    @Override
    public UsageSession save(UsageSession usageSession) {
        return circuitBreaker.call(() -> delegate.save(usageSession));
    }

    @Override
    public List<UsageSession> saveAll(List<UsageSession> usageSessions) {
        return circuitBreaker.call(() -> delegate.saveAll(usageSessions));
    }

    @Override
    public List<UsageSession> findOverlapping(Collection<String> equipmentIds, LocalDateTime from, LocalDateTime to) {
        return circuitBreaker.call(() -> delegate.findOverlapping(equipmentIds, from, to));
    }

    @Override
    public boolean existsByEquipmentId(String equipmentId) {
        return circuitBreaker.call(() -> delegate.existsByEquipmentId(equipmentId));
    }
}
