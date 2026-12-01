package com.spottrack.platform.monitoring.infrastructure.persistence.resilience;

import com.spottrack.platform.monitoring.domain.model.aggregates.SessionTracker;
import com.spottrack.platform.monitoring.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.monitoring.domain.model.valueobjects.ReservationId;
import com.spottrack.platform.monitoring.domain.model.valueobjects.SessionTrackerId;
import com.spottrack.platform.monitoring.domain.repositories.SessionTrackerRepository;
import com.spottrack.platform.monitoring.infrastructure.persistence.jpa.adapters.SessionTrackerRepositoryImpl;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceCircuitBreaker;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Puts the JPA session tracker adapter behind the persistence circuit breaker (DDR-08).
 * It is where a motion signal is finally written; with the circuit open the write fails
 * at once and the MQTT message is left unacknowledged so the broker redelivers it.
 */
@Primary
@Component
public class ResilientSessionTrackerRepository implements SessionTrackerRepository {

    private final SessionTrackerRepositoryImpl delegate;
    private final PersistenceCircuitBreaker circuitBreaker;

    public ResilientSessionTrackerRepository(SessionTrackerRepositoryImpl delegate, PersistenceCircuitBreaker circuitBreaker) {
        this.delegate = delegate;
        this.circuitBreaker = circuitBreaker;
    }

    @Override
    public Optional<SessionTracker> findSessionByUuid(SessionTrackerId uuid) {
        return circuitBreaker.call(() -> delegate.findSessionByUuid(uuid));
    }

    @Override
    public Optional<SessionTracker> findByReservationId(ReservationId reservationId) {
        return circuitBreaker.call(() -> delegate.findByReservationId(reservationId));
    }

    @Override
    public Optional<SessionTracker> findActiveByEquipmentId(EquipmentId equipmentId) {
        return circuitBreaker.call(() -> delegate.findActiveByEquipmentId(equipmentId));
    }

    @Override
    public List<SessionTracker> findAllBySessionIsActive(SessionTrackerId uuid, boolean active) {
        return circuitBreaker.call(() -> delegate.findAllBySessionIsActive(uuid, active));
    }

    @Override
    public List<SessionTracker> findAll() {
        return circuitBreaker.call(delegate::findAll);
    }

    @Override
    public SessionTracker save(SessionTracker sessionTracker) {
        return circuitBreaker.call(() -> delegate.save(sessionTracker));
    }

    @Override
    public void deleteBySessionTrackerId(SessionTrackerId sessionTrackerId) {
        circuitBreaker.run(() -> delegate.deleteBySessionTrackerId(sessionTrackerId));
    }
}
