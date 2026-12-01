package com.spottrack.platform.monitoring.infrastructure.persistence.resilience;

import com.spottrack.platform.monitoring.domain.model.aggregates.MotionSensor;
import com.spottrack.platform.monitoring.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.monitoring.domain.model.valueobjects.MotionSensorId;
import com.spottrack.platform.monitoring.domain.repositories.MotionSensorRepository;
import com.spottrack.platform.monitoring.infrastructure.persistence.jpa.adapters.MotionSensorRepositoryImpl;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceCircuitBreaker;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Puts the JPA motion sensor adapter behind the persistence circuit breaker (DDR-08).
 * The telemetry ingestion looks every signal's sensor up here, so with the circuit open
 * a signal fails at once instead of waiting on the connection pool.
 */
@Primary
@Component
public class ResilientMotionSensorRepository implements MotionSensorRepository {

    private final MotionSensorRepositoryImpl delegate;
    private final PersistenceCircuitBreaker circuitBreaker;

    public ResilientMotionSensorRepository(MotionSensorRepositoryImpl delegate, PersistenceCircuitBreaker circuitBreaker) {
        this.delegate = delegate;
        this.circuitBreaker = circuitBreaker;
    }

    @Override
    public boolean existsByEquipmentId(EquipmentId equipmentId) {
        return circuitBreaker.call(() -> delegate.existsByEquipmentId(equipmentId));
    }

    @Override
    public List<MotionSensor> findAll() {
        return circuitBreaker.call(delegate::findAll);
    }

    @Override
    public Optional<MotionSensor> findById(Long id) {
        return circuitBreaker.call(() -> delegate.findById(id));
    }

    @Override
    public Optional<MotionSensor> findByMotionSensorId(MotionSensorId motionSensorId) {
        return circuitBreaker.call(() -> delegate.findByMotionSensorId(motionSensorId));
    }

    @Override
    public List<MotionSensor> findAllOnline() {
        return circuitBreaker.call(delegate::findAllOnline);
    }

    @Override
    public MotionSensor save(MotionSensor motionSensor) {
        return circuitBreaker.call(() -> delegate.save(motionSensor));
    }
}
