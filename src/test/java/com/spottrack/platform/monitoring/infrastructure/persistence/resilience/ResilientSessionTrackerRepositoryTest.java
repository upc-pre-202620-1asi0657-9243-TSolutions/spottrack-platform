package com.spottrack.platform.monitoring.infrastructure.persistence.resilience;

import com.spottrack.platform.monitoring.domain.model.aggregates.SessionTracker;
import com.spottrack.platform.monitoring.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.monitoring.infrastructure.persistence.jpa.adapters.MotionSensorRepositoryImpl;
import com.spottrack.platform.monitoring.infrastructure.persistence.jpa.adapters.SessionTrackerRepositoryImpl;
import com.spottrack.platform.monitoring.domain.model.valueobjects.MotionSensorId;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceCircuitBreaker;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceResilienceConfiguration;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.CannotCreateTransactionException;

import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** DDR-08: the ingestion adapters behind the circuit. */
class ResilientSessionTrackerRepositoryTest {

    private SessionTrackerRepositoryImpl sessionTrackers;
    private MotionSensorRepositoryImpl motionSensors;
    private PersistenceCircuitBreaker circuitBreaker;
    private ResilientSessionTrackerRepository repository;
    private ResilientMotionSensorRepository sensorRepository;

    @BeforeEach
    void setUp() {
        sessionTrackers = mock(SessionTrackerRepositoryImpl.class);
        motionSensors = mock(MotionSensorRepositoryImpl.class);
        circuitBreaker = new PersistenceResilienceConfiguration()
                .persistenceCircuitBreaker(50, 4, 2, Duration.ofMinutes(1), 1);
        repository = new ResilientSessionTrackerRepository(sessionTrackers, circuitBreaker);
        sensorRepository = new ResilientMotionSensorRepository(motionSensors, circuitBreaker);
    }

    @Test
    void closedCircuitWritesThroughTheJpaAdapter() {
        var tracker = mock(SessionTracker.class);
        when(sessionTrackers.save(tracker)).thenReturn(tracker);

        assertSame(tracker, repository.save(tracker));
    }

    @Test
    void repeatedConnectionFailuresOpenTheCircuit() {
        when(sessionTrackers.findActiveByEquipmentId(any()))
                .thenThrow(new CannotCreateTransactionException("Connection is not available"));

        for (int i = 0; i < 2; i++) {
            assertThrows(CannotCreateTransactionException.class,
                    () -> repository.findActiveByEquipmentId(new EquipmentId("eq-1")));
        }

        assertTrue(circuitBreaker.isOpen());
    }

    @Test
    void openCircuitMakesWritesFailFastWithoutReachingTheDatabase() {
        when(sessionTrackers.findActiveByEquipmentId(any()))
                .thenThrow(new CannotCreateTransactionException("Connection is not available"));
        for (int i = 0; i < 2; i++) {
            assertThrows(CannotCreateTransactionException.class,
                    () -> repository.findActiveByEquipmentId(new EquipmentId("eq-1")));
        }

        assertThrows(PersistenceUnavailableException.class, () -> repository.save(mock(SessionTracker.class)));
        verify(sessionTrackers, never()).save(any());
    }

    @Test
    void theCircuitIsSharedByEveryAdapterOfTheSameDatabase() {
        when(sessionTrackers.findActiveByEquipmentId(any()))
                .thenThrow(new CannotCreateTransactionException("Connection is not available"));
        for (int i = 0; i < 2; i++) {
            assertThrows(CannotCreateTransactionException.class,
                    () -> repository.findActiveByEquipmentId(new EquipmentId("eq-1")));
        }

        assertThrows(PersistenceUnavailableException.class,
                () -> sensorRepository.findByMotionSensorId(new MotionSensorId("dev-1")));
        verify(motionSensors, never()).findByMotionSensorId(any());
    }

    @Test
    void closedCircuitReadsThroughTheJpaAdapter() {
        when(motionSensors.findByMotionSensorId(any())).thenReturn(Optional.empty());

        assertTrue(sensorRepository.findByMotionSensorId(new MotionSensorId("dev-1")).isEmpty());
    }
}
