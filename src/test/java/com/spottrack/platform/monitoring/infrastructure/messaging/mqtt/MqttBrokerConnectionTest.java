package com.spottrack.platform.monitoring.infrastructure.messaging.mqtt;

import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** DDR-09 (manual acknowledgement), QA-02 (persistent session) and reconnection of the subscriber connection. */
class MqttBrokerConnectionTest {

    private static final String BROKER = "tcp://broker-1:1883";

    private MqttClient client;
    private Map<String, IMqttMessageListener> subscriptions;
    private MqttBrokerConnection connection;

    @BeforeEach
    void setUp() throws Exception {
        client = mock(MqttClient.class);
        subscriptions = new ConcurrentHashMap<>();
        connection = new MqttBrokerConnection(BROKER, () -> client, subscriptions, new MqttConnectionSettings("", "", ""),
                MqttBrokerConnection.OPERATION_TIMEOUT);
    }

    @Test
    void usesAPersistentSessionSoTheBrokerQueuesMessagesWhileTheBackendIsDown() {
        assertFalse(connection.connectOptions().isCleanSession());
    }

    @Test
    void acknowledgesMessagesManually() {
        verify(client).setManualAcks(true);
    }

    @Test
    void acknowledgesTheMessageOnlyAfterTheListenerReturned() throws Exception {
        var listener = mock(IMqttMessageListener.class);
        subscriptions.put("sensors/+/signal", listener);
        var message = message(7);

        connection.messageArrived("sensors/dev-1/signal", message);

        var order = inOrder(listener, client);
        order.verify(listener).messageArrived("sensors/dev-1/signal", message);
        order.verify(client).messageArrivedComplete(7, 1);
    }

    @Test
    void doesNotAcknowledgeWhenTheListenerFailsSoTheBrokerRedelivers() throws Exception {
        var failure = new IllegalStateException("database down");
        subscriptions.put("sensors/+/signal", (topic, message) -> {
            throw failure;
        });

        var thrown = assertThrows(IllegalStateException.class,
                () -> connection.messageArrived("sensors/dev-1/signal", message(8)));

        assertSame(failure, thrown); // Paho closes the connection on it; the message stays in flight
        verify(client, never()).messageArrivedComplete(anyInt(), anyInt());
    }

    @Test
    void dispatchesByTopicFilterToTheMatchingListener() throws Exception {
        var signal = mock(IMqttMessageListener.class);
        var heartbeat = mock(IMqttMessageListener.class);
        subscriptions.put("sensors/+/signal", signal);
        subscriptions.put("sensors/+/heartbeat", heartbeat);
        var message = message(9);

        connection.messageArrived("sensors/dev-1/heartbeat", message);

        verify(heartbeat).messageArrived("sensors/dev-1/heartbeat", message);
        verify(signal, never()).messageArrived(eq("sensors/dev-1/heartbeat"), eq(message));
        verify(client).messageArrivedComplete(9, 1);
    }

    @Test
    void acknowledgesAMessageWithNoMatchingSubscriptionSoItDoesNotBlockTheSession() throws Exception {
        connection.messageArrived("other/topic", message(10));

        verify(client).messageArrivedComplete(10, 1);
    }

    @Test
    void resubscribesEveryFilterWithoutPerSubscriptionListenersWhenItConnects() throws Exception {
        subscriptions.put("sensors/+/signal", mock(IMqttMessageListener.class));
        subscriptions.put("sensors/+/heartbeat", mock(IMqttMessageListener.class));
        connectsSuccessfully();

        assertTrue(connection.ensureConnected());

        verify(client).connect(connection.connectOptions());
        var filters = ArgumentCaptor.forClass(String[].class);
        verify(client).subscribe(filters.capture(), any(int[].class));
        assertEquals(Set.of("sensors/+/signal", "sensors/+/heartbeat"), Set.of(filters.getValue()));
    }

    @Test
    void neverCallsPahoFromTheCallbackThreadWhenTheConnectionCompletes() throws Exception {
        subscriptions.put("sensors/+/signal", mock(IMqttMessageListener.class));
        when(client.isConnected()).thenReturn(true);

        connection.connectComplete(true, BROKER);

        verify(client, never()).subscribe(any(String[].class), any(int[].class));
        verify(client, never()).subscribe(anyString(), anyInt());
    }

    @Test
    void boundsEveryBlockingPahoCall() {
        verify(client).setTimeToWait(MqttBrokerConnection.OPERATION_TIMEOUT.toMillis());
    }

    @Test
    void aFailedAttemptIsReportedAndRetriedWithAFreshClient() throws Exception {
        var clients = new ArrayDeque<MqttClient>();
        var stuck = mock(MqttClient.class);
        var fresh = mock(MqttClient.class);
        clients.add(stuck);
        clients.add(fresh);
        doThrow(new MqttException(MqttException.REASON_CODE_CLIENT_DISCONNECTING)).when(stuck).connect(any());
        subscriptions.put("sensors/+/signal", mock(IMqttMessageListener.class));
        var connection = new MqttBrokerConnection(BROKER, clients::poll, subscriptions, new MqttConnectionSettings("", "", ""),
                MqttBrokerConnection.OPERATION_TIMEOUT);
        var connected = new ArrayList<String>();
        connection.onConnected(connected::add);
        var isConnected = new boolean[1];
        doAnswer(invocation -> isConnected[0] = true).when(fresh).connect(any());
        when(fresh.isConnected()).thenAnswer(invocation -> isConnected[0]);

        assertFalse(connection.ensureConnected());
        assertEquals(1, connection.consecutiveFailures());
        assertTrue(connection.status().lastError().contains("32102"));

        assertTrue(connection.ensureConnected());
        verify(fresh).connect(any());
        verify(fresh).subscribe(any(String[].class), any(int[].class));
        assertEquals(0, connection.consecutiveFailures());
        assertEquals(List.of(BROKER), connected);
    }

    @Test
    void aRefusedSubscriptionIsAFailedAttempt() throws Exception {
        subscriptions.put("sensors/+/signal", mock(IMqttMessageListener.class));
        when(client.isConnected()).thenReturn(true);
        doAnswer(invocation -> {
            int[] granted = invocation.getArgument(1);
            granted[0] = 0x80;
            return null;
        }).when(client).subscribe(any(String[].class), any(int[].class));

        assertFalse(connection.ensureConnected());
        assertEquals(1, connection.consecutiveFailures());
    }

    @Test
    void afterTheConnectionIsLostTheNextCheckReconnectsAndResubscribes() throws Exception {
        subscriptions.put("sensors/+/signal", mock(IMqttMessageListener.class));
        var isConnected = connectsSuccessfully();
        assertTrue(connection.ensureConnected());

        isConnected[0] = false;
        connection.connectionLost(new MqttException(MqttException.REASON_CODE_CONNECTION_LOST));
        assertFalse(connection.status().connected());

        assertTrue(connection.ensureConnected());
        verify(client, times(2)).connect(any());
        verify(client, times(2)).subscribe(any(String[].class), any(int[].class));
    }

    @Test
    void aConnectedClientIsNotTouchedAgainOnceSubscribed() throws Exception {
        subscriptions.put("sensors/+/signal", mock(IMqttMessageListener.class));
        connectsSuccessfully();
        assertTrue(connection.ensureConnected());

        assertTrue(connection.ensureConnected());

        verify(client, times(1)).connect(any());
        verify(client, times(1)).subscribe(any(String[].class), any(int[].class));
    }

    private boolean[] connectsSuccessfully() throws Exception {
        var isConnected = new boolean[1];
        doAnswer(invocation -> isConnected[0] = true).when(client).connect(any());
        when(client.isConnected()).thenAnswer(invocation -> isConnected[0]);
        return isConnected;
    }

    private static MqttMessage message(int id) {
        var message = new MqttMessage("{}".getBytes(StandardCharsets.UTF_8));
        message.setId(id);
        message.setQos(1);
        return message;
    }
}
