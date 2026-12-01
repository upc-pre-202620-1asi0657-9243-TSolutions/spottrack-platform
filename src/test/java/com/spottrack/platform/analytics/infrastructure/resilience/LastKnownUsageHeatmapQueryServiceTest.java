package com.spottrack.platform.analytics.infrastructure.resilience;

import com.spottrack.platform.analytics.application.queryservices.UsageAnalyticsQueryService;
import com.spottrack.platform.analytics.domain.model.queries.GetUsageHeatmapQuery;
import com.spottrack.platform.analytics.domain.model.valueobjects.UsageHeatmap;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceCircuitBreaker;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceResilienceConfiguration;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.CannotCreateTransactionException;

import java.time.Duration;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** CRN-07: with the database down the heatmap falls back to the last known state in memory. */
class LastKnownUsageHeatmapQueryServiceTest {

    private static final GetUsageHeatmapQuery QUERY =
            new GetUsageHeatmapQuery("gym-1", null, LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 30));
    private static final GetUsageHeatmapQuery OTHER_QUERY =
            new GetUsageHeatmapQuery("gym-2", null, LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 30));

    private UsageAnalyticsQueryService delegate;
    private PersistenceCircuitBreaker circuitBreaker;
    private LastKnownUsageHeatmapQueryService service;

    @BeforeEach
    void setUp() {
        delegate = mock(UsageAnalyticsQueryService.class);
        circuitBreaker = new PersistenceResilienceConfiguration()
                .persistenceCircuitBreaker(50, 4, 2, Duration.ofMinutes(1), 1);
        service = new LastKnownUsageHeatmapQueryService(delegate, circuitBreaker, 16);
    }

    @Test
    void returnsTheFreshHeatmapWhileTheDatabaseAnswers() {
        var fresh = mock(UsageHeatmap.class);
        when(delegate.handle(QUERY)).thenReturn(fresh);

        assertSame(fresh, service.handle(QUERY));
    }

    @Test
    void returnsTheLastKnownHeatmapWhenTheDatabaseFails() {
        var lastKnown = mock(UsageHeatmap.class);
        when(delegate.handle(QUERY)).thenReturn(lastKnown);
        service.handle(QUERY);

        when(delegate.handle(QUERY)).thenThrow(new CannotCreateTransactionException("Connection is not available"));

        assertSame(lastKnown, service.handle(QUERY));
    }

    @Test
    void openCircuitServesTheLastKnownHeatmapWithoutQueryingTheDatabase() {
        var lastKnown = mock(UsageHeatmap.class);
        when(delegate.handle(QUERY)).thenReturn(lastKnown);
        service.handle(QUERY);
        openCircuit();
        reset(delegate);

        assertSame(lastKnown, service.handle(QUERY));
        verify(delegate, never()).handle(any());
    }

    @Test
    void withNothingCachedForTheQueryTheOutageIsReported() {
        when(delegate.handle(QUERY)).thenReturn(mock(UsageHeatmap.class));
        service.handle(QUERY);
        openCircuit();

        assertThrows(PersistenceUnavailableException.class, () -> service.handle(OTHER_QUERY));
    }

    @Test
    void databaseFailureWithNothingCachedIsReportedAsUnavailable() {
        when(delegate.handle(QUERY)).thenThrow(new CannotCreateTransactionException("Connection is not available"));

        var thrown = assertThrows(PersistenceUnavailableException.class, () -> service.handle(QUERY));
        assertTrue(thrown.getCause() instanceof CannotCreateTransactionException);
    }

    @Test
    void nonDatabaseErrorsAreNotHiddenByTheCache() {
        when(delegate.handle(QUERY)).thenReturn(mock(UsageHeatmap.class));
        service.handle(QUERY);
        when(delegate.handle(QUERY)).thenThrow(new IllegalArgumentException("bad range"));

        assertThrows(IllegalArgumentException.class, () -> service.handle(QUERY));
    }

    @Test
    void theCacheIsRefreshedWithEveryFreshHeatmap() {
        var older = mock(UsageHeatmap.class);
        var newer = mock(UsageHeatmap.class);
        when(delegate.handle(QUERY)).thenReturn(older).thenReturn(newer);
        service.handle(QUERY);
        service.handle(QUERY);
        openCircuit();

        assertSame(newer, service.handle(QUERY));
    }

    private void openCircuit() {
        for (int i = 0; i < 4 && !circuitBreaker.isOpen(); i++) {
            try {
                circuitBreaker.call(() -> {
                    throw new CannotCreateTransactionException("down");
                });
            } catch (RuntimeException ignored) {
                // counted by the breaker
            }
        }
        assertTrue(circuitBreaker.isOpen());
    }
}
