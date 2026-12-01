package com.spottrack.platform.shared.infrastructure.persistence.resilience;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.hibernate.exception.JDBCConnectionException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.CannotCreateTransactionException;

import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientException;
import java.util.function.Supplier;

/**
 * The circuit breaker in front of MySQL (DDR-08), shared by the persistence adapters
 * that the telemetry ingestion and the usage heatmap go through.
 * <ul>
 *   <li>Closed: calls reach the database; failures that mean "the database is not there"
 *       (no connection, timeouts, broken sockets) are counted. Business errors are not.</li>
 *   <li>Open: calls fail at once with {@link PersistenceUnavailableException}, without
 *       waiting for a connection, until the breaker lets a few test calls through.</li>
 * </ul>
 * It also remembers, per thread, whether a unit of work hit a persistence failure
 * ({@link #failedDuring(Runnable)}), even when the application layer swallowed the
 * exception into a {@code Result}. The MQTT ingestion uses that to decide whether a
 * message may be acknowledged (DDR-09).
 */
public class PersistenceCircuitBreaker {

    private static final ThreadLocal<Boolean> FAILED = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private final CircuitBreaker circuitBreaker;

    public PersistenceCircuitBreaker(CircuitBreaker circuitBreaker) {
        this.circuitBreaker = circuitBreaker;
    }

    /**
     * Runs a database call through the breaker. A call nested inside another guarded call
     * runs as is, so one logical failure is counted once.
     */
    public <T> T call(Supplier<T> databaseCall) {
        if (DEPTH.get() > 0) return databaseCall.get();
        DEPTH.set(DEPTH.get() + 1);
        try {
            return circuitBreaker.executeSupplier(databaseCall);
        } catch (CallNotPermittedException e) {
            FAILED.set(true);
            throw new PersistenceUnavailableException("Database circuit is open, call rejected", e);
        } catch (RuntimeException e) {
            if (isPersistenceFailure(e)) FAILED.set(true);
            throw e;
        } finally {
            DEPTH.set(DEPTH.get() - 1);
        }
    }

    public void run(Runnable databaseCall) {
        call(() -> {
            databaseCall.run();
            return null;
        });
    }

    /** Whether calls are being rejected right now. */
    public boolean isOpen() {
        var state = circuitBreaker.getState();
        return state == CircuitBreaker.State.OPEN || state == CircuitBreaker.State.FORCED_OPEN;
    }

    public CircuitBreaker.State state() {
        return circuitBreaker.getState();
    }

    CircuitBreaker.Metrics metrics() {
        return circuitBreaker.getMetrics();
    }

    /**
     * Runs a unit of work on the current thread and tells whether any guarded database call
     * inside it failed because of the database (or was rejected by the open circuit).
     * Exceptions of the work itself propagate.
     */
    public boolean failedDuring(Runnable work) {
        var outer = FAILED.get();
        FAILED.set(false);
        try {
            work.run();
            return FAILED.get();
        } finally {
            FAILED.set(outer);
        }
    }

    /**
     * Failures that mean the database is unreachable or not answering, as opposed to a
     * constraint violation or a bad query. Looks through the whole cause chain, since
     * Spring, Hibernate and the driver wrap each other.
     */
    public static boolean isPersistenceFailure(Throwable error) {
        for (var cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof PersistenceUnavailableException
                    || cause instanceof CallNotPermittedException
                    || cause instanceof CannotCreateTransactionException
                    || cause instanceof DataAccessResourceFailureException
                    || cause instanceof TransientDataAccessException
                    || cause instanceof RecoverableDataAccessException
                    || cause instanceof JDBCConnectionException
                    || cause instanceof SQLTransientException
                    || cause instanceof SQLRecoverableException
                    || cause instanceof SQLNonTransientConnectionException) {
                return true;
            }
        }
        return false;
    }
}
