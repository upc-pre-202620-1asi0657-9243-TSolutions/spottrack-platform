package com.spottrack.platform.analytics.infrastructure.resilience;

import com.spottrack.platform.analytics.application.internal.queryservices.UsageAnalyticsQueryServiceImpl;
import com.spottrack.platform.analytics.application.queryservices.UsageAnalyticsQueryService;
import com.spottrack.platform.analytics.domain.model.queries.GetUsageHeatmapQuery;
import com.spottrack.platform.analytics.domain.model.valueobjects.UsageHeatmap;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceCircuitBreaker;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Degraded read of the usage heatmap (CRN-07, DDR-08).
 * <p>
 * Every heatmap computed while the database answers is kept in memory, one per
 * gym/branch/date range (least recently used ones are dropped past the capacity).
 * When the persistence circuit is open, or the computation fails because the database
 * is unreachable, the last known heatmap of that same query is returned instead of an error.
 * With nothing cached for the query the failure propagates.
 * <p>
 * The whole computation goes through the persistence circuit breaker, so the equipment
 * lookup in the gym context also fails fast while the circuit is open.
 */
@Primary
@Component
public class LastKnownUsageHeatmapQueryService implements UsageAnalyticsQueryService {

    private static final Logger log = LoggerFactory.getLogger(LastKnownUsageHeatmapQueryService.class);

    private final UsageAnalyticsQueryService delegate;
    private final PersistenceCircuitBreaker circuitBreaker;
    private final Map<GetUsageHeatmapQuery, UsageHeatmap> lastKnown;

    @Autowired
    public LastKnownUsageHeatmapQueryService(UsageAnalyticsQueryServiceImpl delegate,
                                             PersistenceCircuitBreaker circuitBreaker,
                                             @Value("${resilience.heatmap.last-known-capacity:256}") int capacity) {
        this((UsageAnalyticsQueryService) delegate, circuitBreaker, capacity);
    }

    LastKnownUsageHeatmapQueryService(UsageAnalyticsQueryService delegate, PersistenceCircuitBreaker circuitBreaker,
                                      int capacity) {
        this.delegate = delegate;
        this.circuitBreaker = circuitBreaker;
        this.lastKnown = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<GetUsageHeatmapQuery, UsageHeatmap> eldest) {
                return size() > capacity;
            }
        });
    }

    @Override
    public UsageHeatmap handle(GetUsageHeatmapQuery query) {
        try {
            var heatmap = circuitBreaker.call(() -> delegate.handle(query));
            lastKnown.put(query, heatmap);
            return heatmap;
        } catch (RuntimeException e) {
            if (!PersistenceCircuitBreaker.isPersistenceFailure(e)) throw e;
            var cached = lastKnown.get(query);
            if (cached == null) {
                throw e instanceof PersistenceUnavailableException unavailable ? unavailable
                        : new PersistenceUnavailableException("Database unavailable and no heatmap cached for " + query, e);
            }
            log.warn("Database unavailable ({}), serving last known heatmap for {}", circuitBreaker.state(), query);
            return cached;
        }
    }
}
