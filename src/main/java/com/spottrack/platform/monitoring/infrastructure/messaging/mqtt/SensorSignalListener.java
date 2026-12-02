package com.spottrack.platform.monitoring.infrastructure.messaging.mqtt;

import com.spottrack.platform.monitoring.application.commandServices.MotionSensorCommandService;
import com.spottrack.platform.monitoring.application.commandServices.SensorPairingCommandService;
import com.spottrack.platform.monitoring.application.commandServices.SessionTrackerCommandService;
import com.spottrack.platform.monitoring.domain.model.commands.MarkSensorPairingUsedCommand;
import com.spottrack.platform.monitoring.domain.model.commands.MotionSensorCaptureCommand;
import com.spottrack.platform.monitoring.domain.model.commands.RecordMotionSensorHeartbeatCommand;
import com.spottrack.platform.monitoring.domain.model.valueobjects.MotionSensorId;
import com.spottrack.platform.monitoring.domain.repositories.MotionSensorRepository;
import com.spottrack.platform.monitoring.infrastructure.messaging.mqtt.translation.RejectedSensorSignalRegistry;
import com.spottrack.platform.monitoring.infrastructure.messaging.mqtt.translation.SensorPayloadTranslatorSelector;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceCircuitBreaker;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceUnavailableException;
import jakarta.annotation.PostConstruct;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Ingests what the IoT devices publish on any broker of the cluster:
 * <ul>
 *   <li>{@code sensors/{deviceId}/signal}: motion detected, feeds the session tracker. Its
 *   {@code durationMs} keeps the machine in use for that long. A heartbeat-type signal
 *   ({@code HEARTBEAT}, compact {@code hb}) published here only counts as a sign of life.</li>
 *   <li>{@code sensors/{deviceId}/heartbeat}: periodic sign of life, keeps the sensor online.</li>
 * </ul>
 * Any signal also counts as a sign of life. The topic names the device (the broker ACL ties
 * each account to its own topics); a payload naming another device is rejected.
 * <p>
 * A motion signal is acknowledged to the broker only once it has been persisted (DDR-09):
 * if any database call made while handling it failed because the database is unavailable
 * (or the persistence circuit is open), the handler throws, the message stays
 * unacknowledged and the broker redelivers it (QoS 1). Signals discarded on purpose
 * (unknown device, unreadable payload) are acknowledged. Heartbeats are always
 * acknowledged: the next one replaces a lost one.
 */
@Component
public class SensorSignalListener {

    private static final Logger log = LoggerFactory.getLogger(SensorSignalListener.class);
    private static final String SIGNAL_TOPIC_FILTER = "sensors/+/signal";
    private static final String HEARTBEAT_TOPIC_FILTER = "sensors/+/heartbeat";

    private final MqttBrokerPool mqttBrokerPool;
    private final MotionSensorRepository motionSensorRepository;
    private final SessionTrackerCommandService sessionTrackerCommandService;
    private final MotionSensorCommandService motionSensorCommandService;
    private final SensorPayloadTranslatorSelector payloadTranslatorSelector;
    private final RejectedSensorSignalRegistry rejectedSignals;
    private final SensorPairingCommandService sensorPairingCommandService;
    private final PersistenceCircuitBreaker persistence;

    public SensorSignalListener(MqttBrokerPool mqttBrokerPool, MotionSensorRepository motionSensorRepository,
                                SessionTrackerCommandService sessionTrackerCommandService,
                                MotionSensorCommandService motionSensorCommandService,
                                SensorPayloadTranslatorSelector payloadTranslatorSelector,
                                RejectedSensorSignalRegistry rejectedSignals,
                                SensorPairingCommandService sensorPairingCommandService,
                                PersistenceCircuitBreaker persistence) {
        this.mqttBrokerPool = mqttBrokerPool;
        this.motionSensorRepository = motionSensorRepository;
        this.sessionTrackerCommandService = sessionTrackerCommandService;
        this.motionSensorCommandService = motionSensorCommandService;
        this.payloadTranslatorSelector = payloadTranslatorSelector;
        this.rejectedSignals = rejectedSignals;
        this.sensorPairingCommandService = sensorPairingCommandService;
        this.persistence = persistence;
    }

    @PostConstruct
    public void subscribe() {
        mqttBrokerPool.subscribe(SIGNAL_TOPIC_FILTER, (topic, message) -> handleSignal(topic, message));
        mqttBrokerPool.subscribe(HEARTBEAT_TOPIC_FILTER, (topic, message) -> handleHeartbeat(topic));
    }

    /** @throws PersistenceUnavailableException when the signal could not be persisted: do not acknowledge it */
    private void handleSignal(String topic, MqttMessage message) {
        try {
            if (!persistence.failedDuring(() -> processSignal(topic, message))) return;
        } catch (RuntimeException e) {
            // only persistence failures escape processSignal
            log.warn("MQTT sensor signal on {} not processed, database unavailable: {}", topic, e.getMessage());
        }
        throw new PersistenceUnavailableException("Signal on " + topic + " not persisted, database unavailable", null);
    }

    private void processSignal(String topic, MqttMessage message) {
        try {
            var deviceId = deviceIdFromTopic(topic);
            var sensor = motionSensorRepository.findByMotionSensorId(new MotionSensorId(deviceId));

            if (sensor.isEmpty()) {
                log.warn("Received MQTT signal for unknown device_id={}", deviceId);
                return;
            }

            recordHeartbeat(deviceId);

            var payloadProfile = sensor.get().getPayloadProfile();
            var translation = payloadTranslatorSelector.select(payloadProfile)
                    .flatMap(translator -> translator.translate(new String(message.getPayload(), StandardCharsets.UTF_8)));
            if (translation instanceof Result.Failure<?, ApplicationError> failure) {
                rejectedSignals.record(deviceId, payloadProfile, failure.error());
                return;
            }

            var signal = translation.getOrElse(null);
            if (signal.deviceId() != null && !signal.deviceId().isBlank() && !signal.deviceId().equals(deviceId)) {
                rejectedSignals.record(deviceId, payloadProfile, ApplicationError.validationError(
                        "sensorPayload", "Payload deviceId '" + signal.deviceId() + "' does not match the topic device"));
                return;
            }
            if (isHeartbeat(signal.signalType())) {
                return;
            }

            var command = new MotionSensorCaptureCommand(sensor.get().getEquipmentId(), true,
                    Duration.ofMillis(Math.max(0, signal.durationMs())));
            var result = sessionTrackerCommandService.handle(command);

            if (result instanceof Result.Failure<?, ?> failure) {
                log.warn("Failed to record motion sensor reading for equipmentId={}: {}",
                        sensor.get().getEquipmentId().uuid(), failure.error());
            }
        } catch (RuntimeException e) {
            if (PersistenceCircuitBreaker.isPersistenceFailure(e)) throw e;
            log.error("Error processing MQTT sensor signal", e);
        }
    }

    private void handleHeartbeat(String topic) {
        try {
            recordHeartbeat(deviceIdFromTopic(topic));
        } catch (Exception e) {
            log.error("Error processing MQTT sensor heartbeat on {}", topic, e);
        }
    }

    private void recordHeartbeat(String deviceId) {
        var result = motionSensorCommandService.handle(
                new RecordMotionSensorHeartbeatCommand(new MotionSensorId(deviceId), LocalDateTime.now()));
        if (result instanceof Result.Failure<?, ?> failure) {
            log.debug("Heartbeat ignored for device_id={}: {}", deviceId, failure.error());
            return;
        }
        var pairing = sensorPairingCommandService.handle(new MarkSensorPairingUsedCommand(new MotionSensorId(deviceId)));
        if (pairing instanceof Result.Success<?, ?>) {
            log.info("Sensor pairing used by its first heartbeat, device_id={}", deviceId);
        }
    }

    private static boolean isHeartbeat(String signalType) {
        return "HEARTBEAT".equalsIgnoreCase(signalType) || "hb".equalsIgnoreCase(signalType);
    }

    /** {@code sensors/{deviceId}/<kind>} → {@code deviceId} */
    private static String deviceIdFromTopic(String topic) {
        var parts = topic.split("/");
        if (parts.length != 3) throw new IllegalArgumentException("Unexpected MQTT topic: " + topic);
        return parts[1];
    }
}
