package com.spottrack.platform.shared.infrastructure.persistence.resilience;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.CannotCreateTransactionException;

import java.sql.SQLTransientConnectionException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** DDR-08: the circuit in front of MySQL. Window of 4 calls, opens from 2 calls at 50% failures. */
class PersistenceCircuitBreakerTest {

    private PersistenceCircuitBreaker breaker;

    @BeforeEach
    void setUp() {
        breaker = new PersistenceResilienceConfiguration()
                .persistenceCircuitBreaker(50, 4, 2, Duration.ofMinutes(1), 1);
    }

    @Test
    void closedCircuitLetsCallsReachTheDatabase() {
        assertEquals("ok", breaker.call(() -> "ok"));
        assertEquals(CircuitBreaker.State.CLOSED, breaker.state());
    }

    @Test
    void databaseOutageOpensTheCircuit() {
        failTwice();

        assertTrue(breaker.isOpen());
    }

    @Test
    void openCircuitFailsFastWithoutTouchingTheDatabase() {
        failTwice();
        var calls = new AtomicInteger();

        assertThrows(PersistenceUnavailableException.class, () -> breaker.call(calls::incrementAndGet));
        assertThrows(PersistenceUnavailableException.class, () -> breaker.run(calls::incrementAndGet));

        assertEquals(0, calls.get());
    }

    @Test
    void businessErrorsDoNotOpenTheCircuit() {
        for (int i = 0; i < 4; i++) {
            assertThrows(DataIntegrityViolationException.class, () -> breaker.call(() -> {
                throw new DataIntegrityViolationException("duplicate key");
            }));
        }

        assertFalse(breaker.isOpen());
    }

    @Test
    void circuitClosesAgainOnceTheDatabaseAnswersInHalfOpen() {
        var fastRecovery = new PersistenceResilienceConfiguration()
                .persistenceCircuitBreaker(50, 4, 2, Duration.ofMillis(50), 1);
        for (int i = 0; i < 2; i++) {
            assertThrows(CannotCreateTransactionException.class, () -> fastRecovery.call(() -> {
                throw new CannotCreateTransactionException("down");
            }));
        }
        assertTrue(fastRecovery.isOpen());

        await(() -> fastRecovery.state() == CircuitBreaker.State.HALF_OPEN);
        assertEquals("back", fastRecovery.call(() -> "back"));

        assertEquals(CircuitBreaker.State.CLOSED, fastRecovery.state());
    }

    @Test
    void failedDuringReportsAPersistenceFailureEvenWhenItWasSwallowed() {
        var failed = breaker.failedDuring(() -> {
            try {
                breaker.call(() -> {
                    throw new DataAccessResourceFailureException("Communications link failure");
                });
            } catch (RuntimeException ignored) {
                // an application service turning it into a Result
            }
        });

        assertTrue(failed);
    }

    @Test
    void failedDuringIsFalseWhenEveryCallSucceededOrFailedForBusinessReasons() {
        var failed = breaker.failedDuring(() -> {
            breaker.call(() -> "ok");
            try {
                breaker.call(() -> {
                    throw new IllegalArgumentException("invalid");
                });
            } catch (IllegalArgumentException ignored) {
                // business failure
            }
        });

        assertFalse(failed);
    }

    @Test
    void failedDuringIsScopedToItsOwnUnitOfWork() {
        assertTrue(breaker.failedDuring(() -> assertThrows(RuntimeException.class, () -> breaker.call(() -> {
            throw new CannotCreateTransactionException("down");
        }))));

        assertFalse(breaker.failedDuring(() -> breaker.call(() -> "ok")));
    }

    @Test
    void nestedGuardedCallsCountAsOne() {
        breaker.call(() -> breaker.call(() -> "inner"));

        assertEquals(1, breaker.metrics().getNumberOfSuccessfulCalls());
    }

    @Test
    void recognisesConnectionFailuresWrappedByTheDriverAndSpring() {
        var wrapped = new RuntimeException(new SQLTransientConnectionException("HikariPool-1 - Connection is not available"));

        assertTrue(PersistenceCircuitBreaker.isPersistenceFailure(wrapped));
        assertFalse(PersistenceCircuitBreaker.isPersistenceFailure(new IllegalStateException("bug")));
    }

    private void failTwice() {
        for (int i = 0; i < 2; i++) {
            assertThrows(CannotCreateTransactionException.class, () -> breaker.call(() -> {
                throw new CannotCreateTransactionException("Connection is not available, request timed out after 3000ms");
            }));
        }
    }

    private static void await(java.util.function.BooleanSupplier condition) {
        var deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) throw new AssertionError("condition not met in time");
            Thread.onSpinWait();
        }
    }
}
