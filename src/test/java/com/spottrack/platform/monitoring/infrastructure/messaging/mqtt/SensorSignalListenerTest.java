package com.spottrack.platform.monitoring.infrastructure.messaging.mqtt;

import com.spottrack.platform.monitoring.application.commandServices.MotionSensorCommandService;
import com.spottrack.platform.monitoring.application.commandServices.SensorPairingCommandService;
import com.spottrack.platform.monitoring.application.commandServices.SessionTrackerCommandService;
import com.spottrack.platform.monitoring.domain.model.aggregates.MotionSensor;
import com.spottrack.platform.monitoring.domain.model.commands.MarkSensorPairingUsedCommand;
import com.spottrack.platform.monitoring.domain.model.commands.MotionSensorCaptureCommand;
import com.spottrack.platform.monitoring.domain.model.commands.RecordMotionSensorHeartbeatCommand;
import com.spottrack.platform.monitoring.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.monitoring.domain.model.valueobjects.MotionSensorId;
import com.spottrack.platform.monitoring.domain.repositories.MotionSensorRepository;
import com.spottrack.platform.monitoring.infrastructure.messaging.mqtt.translation.DefaultSensorPayloadTranslator;
import com.spottrack.platform.monitoring.infrastructure.messaging.mqtt.translation.RejectedSensorSignalRegistry;
import com.spottrack.platform.monitoring.infrastructure.messaging.mqtt.translation.SensorPayloadTranslator;
import com.spottrack.platform.monitoring.infrastructure.messaging.mqtt.translation.SensorPayloadTranslatorSelector;
import com.spottrack.platform.monitoring.infrastructure.messaging.mqtt.translation.TelemetrySignal;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceCircuitBreaker;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceResilienceConfiguration;
import com.spottrack.platform.shared.infrastructure.persistence.resilience.PersistenceUnavailableException;
import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SensorSignalListenerTest {

    private static final String TOPIC = "sensors/dev-1/signal";
    private static final String ALT_PAYLOAD = "{\"id\":\"dev-1\",\"evt\":\"mv\",\"ms\":800}";
    private static final String VALID_PAYLOAD = "{\"deviceId\":\"dev-1\",\"signalType\":\"MOTION\",\"durationMs\":800}";

    private MqttBrokerPool mqttBrokerPool;
    private MotionSensorRepository motionSensorRepository;
    private SessionTrackerCommandService sessionTrackerCommandService;
    private MotionSensorCommandService motionSensorCommandService;
    private SensorPayloadTranslator altTranslator;
    private RejectedSensorSignalRegistry rejectedSignals;
    private SensorPairingCommandService sensorPairingCommandService;
    private IMqttMessageListener signalHandler;
    private IMqttMessageListener heartbeatHandler;
    private PersistenceCircuitBreaker persistence;

    @BeforeEach
    void setUp() {
        mqttBrokerPool = mock(MqttBrokerPool.class);
        motionSensorRepository = mock(MotionSensorRepository.class);
        sessionTrackerCommandService = mock(SessionTrackerCommandService.class);
        motionSensorCommandService = mock(MotionSensorCommandService.class);
        sensorPairingCommandService = mock(SensorPairingCommandService.class);
        altTranslator = mock(SensorPayloadTranslator.class);
        when(altTranslator.profile()).thenReturn("alt");
        when(altTranslator.translate(any())).thenReturn(Result.success(new TelemetrySignal("dev-1", "MOTION", 800, null)));
        var selector = new SensorPayloadTranslatorSelector(
                List.of(new DefaultSensorPayloadTranslator(JsonMapper.builder().build()), altTranslator));

        rejectedSignals = new RejectedSensorSignalRegistry();

        persistence = new PersistenceResilienceConfiguration()
                .persistenceCircuitBreaker(50, 4, 2, Duration.ofMinutes(1), 1);

        new SensorSignalListener(mqttBrokerPool, motionSensorRepository, sessionTrackerCommandService,
                motionSensorCommandService, selector, rejectedSignals, sensorPairingCommandService, persistence).subscribe();

        var captor = ArgumentCaptor.forClass(IMqttMessageListener.class);
        verify(mqttBrokerPool).subscribe(eq("sensors/+/signal"), captor.capture());
        signalHandler = captor.getValue();

        var heartbeatCaptor = ArgumentCaptor.forClass(IMqttMessageListener.class);
        verify(mqttBrokerPool).subscribe(eq("sensors/+/heartbeat"), heartbeatCaptor.capture());
        heartbeatHandler = heartbeatCaptor.getValue();
    }

    @Test
    void unknownSensorDoesNotExecuteTheCommand() throws Exception {
        when(motionSensorRepository.findByMotionSensorId(new MotionSensorId("dev-1"))).thenReturn(Optional.empty());

        send(VALID_PAYLOAD);

        verify(sessionTrackerCommandService, never()).handle(any(MotionSensorCaptureCommand.class));
    }

    @Test
    void sensorWithoutProfileExecutesTheCaptureCommandForItsEquipment() throws Exception {
        givenRegisteredSensor("eq-7");

        send(VALID_PAYLOAD);

        verify(sessionTrackerCommandService).handle(motion("eq-7", 800));
    }

    @Test
    void sensorWithoutProfileUsesTheDefaultTranslatorNotTheAlternativeOne() throws Exception {
        givenRegisteredSensor("eq-7");

        send(VALID_PAYLOAD);

        verify(altTranslator, never()).translate(any());
        verify(sessionTrackerCommandService).handle(motion("eq-7", 800));
    }

    @Test
    void sensorWithAltProfileUsesTheAlternativeTranslatorInsteadOfTheDefault() throws Exception {
        givenRegisteredSensor("eq-7", "alt");

        send(ALT_PAYLOAD);

        verify(altTranslator).translate(ALT_PAYLOAD);
        verify(sessionTrackerCommandService).handle(motion("eq-7", 800));
        assertEquals(0, rejectedSignals.stats().total());
    }

    @Test
    void sensorWithAltProfileIsNotReadWithTheDefaultFormat() throws Exception {
        givenRegisteredSensor("eq-7", "alt");

        send(VALID_PAYLOAD);

        verify(altTranslator).translate(VALID_PAYLOAD);
        assertEquals(0, rejectedSignals.stats().total());
    }

    @Test
    void sensorWithAProfileNoTranslatorSupportsIsRejectedUnderThatProfile() throws Exception {
        givenRegisteredSensor("eq-7", "retired");

        send(VALID_PAYLOAD);

        verify(sessionTrackerCommandService, never()).handle(any(MotionSensorCaptureCommand.class));
        assertEquals(1L, rejectedSignals.stats().byProfile().get("retired"));
    }

    @Test
    void invalidPayloadDoesNotExecuteTheCommand() throws Exception {
        givenRegisteredSensor("eq-7");

        send("not a json");

        verify(sessionTrackerCommandService, never()).handle(any(MotionSensorCaptureCommand.class));
    }

    @Test
    void invalidPayloadIsRecordedWithItsDeviceAndProfile() throws Exception {
        givenRegisteredSensor("eq-7");

        send("not a json");

        var stats = rejectedSignals.stats();
        assertEquals(1, stats.total());
        assertEquals(1L, stats.byProfile().get("default"));
        assertEquals("dev-1", stats.lastRejected().deviceId());
        assertEquals("default", stats.lastRejected().payloadProfile());
    }

    @Test
    void validPayloadIsNotCountedAsRejected() throws Exception {
        givenRegisteredSensor("eq-7");

        send(VALID_PAYLOAD);

        assertEquals(0, rejectedSignals.stats().total());
    }

    @Test
    void payloadWithoutSchemaVersionDefaultsToVersion1AndExecutesDomainCommand() throws Exception {
        givenRegisteredSensor("eq-7");

        send("{\"deviceId\":\"dev-1\",\"signalType\":\"MOTION\",\"durationMs\":950}");

        verify(sessionTrackerCommandService).handle(motion("eq-7", 950));
        assertEquals(0, rejectedSignals.stats().total());
    }

    @Test
    void payloadWithExtraUnknownFieldsExecutesDomainCommand() throws Exception {
        givenRegisteredSensor("eq-7");

        send("{\"deviceId\":\"dev-1\",\"signalType\":\"MOTION\",\"durationMs\":950,\"battery\":98,\"unknownAttr\":\"val\"}");

        verify(sessionTrackerCommandService).handle(motion("eq-7", 950));
        assertEquals(0, rejectedSignals.stats().total());
    }

    @Test
    void signalOfUnknownSensorIsNotCountedAsRejected() throws Exception {
        when(motionSensorRepository.findByMotionSensorId(new MotionSensorId("dev-1"))).thenReturn(Optional.empty());

        send("not a json");

        assertEquals(0, rejectedSignals.stats().total());
    }

    @Test
    void heartbeatMarksThePairingOfTheDeviceAsUsed() throws Exception {
        when(motionSensorCommandService.handle(any(RecordMotionSensorHeartbeatCommand.class)))
                .thenReturn(Result.success(null));

        heartbeatHandler.messageArrived("sensors/dev-1/heartbeat", new MqttMessage(new byte[0]));

        verify(sensorPairingCommandService).handle(new MarkSensorPairingUsedCommand(new MotionSensorId("dev-1")));
    }

    @Test
    void ignoredHeartbeatDoesNotTouchThePairing() throws Exception {
        when(motionSensorCommandService.handle(any(RecordMotionSensorHeartbeatCommand.class)))
                .thenReturn(Result.failure(ApplicationError.notFound("MotionSensor", "dev-1")));

        heartbeatHandler.messageArrived("sensors/dev-1/heartbeat", new MqttMessage(new byte[0]));

        verify(sensorPairingCommandService, never()).handle(any(MarkSensorPairingUsedCommand.class));
    }

    @Test
    void motionSignalAlsoMarksThePairingAsUsed() throws Exception {
        givenRegisteredSensor("eq-7");
        when(motionSensorCommandService.handle(any(RecordMotionSensorHeartbeatCommand.class)))
                .thenReturn(Result.success(null));

        send(VALID_PAYLOAD);

        verify(sensorPairingCommandService).handle(new MarkSensorPairingUsedCommand(new MotionSensorId("dev-1")));
    }

    // --- DDR-09: the handler only returns normally (= message acknowledged) once the signal is persisted ---

    @Test
    void persistedSignalReturnsNormallySoItIsAcknowledged() {
        givenRegisteredSensor("eq-7");
        when(sessionTrackerCommandService.handle(any(MotionSensorCaptureCommand.class))).thenReturn(Result.success(null));

        assertDoesNotThrow(() -> send(VALID_PAYLOAD));
    }

    @Test
    void signalIsNotAcknowledgedWhenTheSensorLookupHitsADatabaseOutage() {
        when(motionSensorRepository.findByMotionSensorId(any()))
                .thenAnswer(invocation -> persistence.call(() -> {
                    throw new CannotCreateTransactionException("Connection is not available, request timed out after 3000ms");
                }));

        assertThrows(PersistenceUnavailableException.class, () -> send(VALID_PAYLOAD));
        verify(sessionTrackerCommandService, never()).handle(any(MotionSensorCaptureCommand.class));
    }

    @Test
    void signalIsNotAcknowledgedWhenTheWriteFailureWasSwallowedIntoAResult() {
        givenRegisteredSensor("eq-7");
        // The application service catches the exception of the save and returns a failure;
        // the guarded adapter call still marks the unit of work as failed.
        when(sessionTrackerCommandService.handle(any(MotionSensorCaptureCommand.class))).thenAnswer(invocation -> {
            try {
                persistence.call(() -> {
                    throw new DataAccessResourceFailureException("Communications link failure");
                });
            } catch (RuntimeException ignored) {
                // swallowed like SessionTrackerCommandServiceImpl does
            }
            return Result.failure(ApplicationError.unexpected("sessionTracker", "Communications link failure"));
        });

        assertThrows(PersistenceUnavailableException.class, () -> send(VALID_PAYLOAD));
    }

    @Test
    void signalIsNotAcknowledgedWhenAnUnguardedLookupHitsADatabaseOutage() {
        givenRegisteredSensor("eq-7");
        when(sessionTrackerCommandService.handle(any(MotionSensorCaptureCommand.class)))
                .thenThrow(new CannotCreateTransactionException("Could not open JPA EntityManager for transaction"));

        assertThrows(PersistenceUnavailableException.class, () -> send(VALID_PAYLOAD));
    }

    @Test
    void businessFailureIsAcknowledgedAndNotRedelivered() {
        givenRegisteredSensor("eq-7");
        when(sessionTrackerCommandService.handle(any(MotionSensorCaptureCommand.class)))
                .thenReturn(Result.failure(ApplicationError.notFound("Equipment", "eq-7")));

        assertDoesNotThrow(() -> send(VALID_PAYLOAD));
    }

    @Test
    void unexpectedNonDatabaseErrorIsAcknowledgedSoItCannotLoopForever() {
        givenRegisteredSensor("eq-7");
        when(sessionTrackerCommandService.handle(any(MotionSensorCaptureCommand.class)))
                .thenThrow(new IllegalStateException("bug"));

        assertDoesNotThrow(() -> send(VALID_PAYLOAD));
    }

    @Test
    void heartbeatIsAcknowledgedEvenWhenTheDatabaseIsDown() {
        when(motionSensorCommandService.handle(any(RecordMotionSensorHeartbeatCommand.class)))
                .thenThrow(new CannotCreateTransactionException("Connection is not available"));

        assertDoesNotThrow(() -> heartbeatHandler.messageArrived("sensors/dev-1/heartbeat", new MqttMessage(new byte[0])));
    }

    @Test
    void simulatorActivatedSignalCarriesItsDurationAsTheActivityWindow() throws Exception {
        givenRegisteredSensor("eq-7");

        send("{\"deviceId\":\"dev-1\",\"signalType\":\"ACTIVATED\",\"durationMs\":600000}");

        verify(sessionTrackerCommandService).handle(motion("eq-7", 600_000));
    }

    @Test
    void heartbeatTypeSignalOnTheSignalTopicIsOnlyASignOfLife() throws Exception {
        givenRegisteredSensor("eq-7");

        send("{\"deviceId\":\"dev-1\",\"signalType\":\"HEARTBEAT\"}");

        verify(motionSensorCommandService).handle(any(RecordMotionSensorHeartbeatCommand.class));
        verify(sessionTrackerCommandService, never()).handle(any(MotionSensorCaptureCommand.class));
        assertEquals(0, rejectedSignals.stats().total());
    }

    @Test
    void payloadNamingAnotherDeviceIsRejected() throws Exception {
        givenRegisteredSensor("eq-7");

        send("{\"deviceId\":\"dev-2\",\"signalType\":\"MOTION\",\"durationMs\":800}");

        verify(sessionTrackerCommandService, never()).handle(any(MotionSensorCaptureCommand.class));
        assertEquals(1L, rejectedSignals.stats().byProfile().get("default"));
        assertEquals("dev-1", rejectedSignals.stats().lastRejected().deviceId());
    }

    @Test
    void payloadWithoutDeviceIdIsAttributedToTheTopicDevice() throws Exception {
        givenRegisteredSensor("eq-7");

        send("{\"signalType\":\"MOTION\"}");

        verify(sessionTrackerCommandService).handle(motion("eq-7", 0));
    }

    private static MotionSensorCaptureCommand motion(String equipmentId, long durationMs) {
        return new MotionSensorCaptureCommand(new EquipmentId(equipmentId), true, Duration.ofMillis(durationMs));
    }

    private void givenRegisteredSensor(String equipmentId) {
        givenRegisteredSensor(equipmentId, null);
    }

    private void givenRegisteredSensor(String equipmentId, String payloadProfile) {
        var now = LocalDateTime.now();
        var sensor = new MotionSensor(1L, new MotionSensorId("dev-1"), new EquipmentId(equipmentId), now, false, now, null,
                payloadProfile);
        when(motionSensorRepository.findByMotionSensorId(new MotionSensorId("dev-1"))).thenReturn(Optional.of(sensor));
    }

    private void send(String payload) throws Exception {
        signalHandler.messageArrived(TOPIC, new MqttMessage(payload.getBytes(StandardCharsets.UTF_8)));
    }
}
