package com.spottrack.platform.monitoring.infrastructure.messaging.mqtt;

import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** DDR-09 (manual acknowledgement) and QA-02 (persistent session) of the subscriber connection. */
class MqttBrokerConnectionTest {

    private static final String BROKER = "tcp://broker-1:1883";

    private MqttClient client;
    private Map<String, IMqttMessageListener> subscriptions;
    private MqttBrokerConnection connection;

    @BeforeEach
    void setUp() {
        client = mock(MqttClient.class);
        subscriptions = new ConcurrentHashMap<>();
        connection = new MqttBrokerConnection(BROKER, client, subscriptions, new MqttConnectionSettings("", "", ""));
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
    void resubscribesWithoutPerSubscriptionListenersAfterConnecting() throws Exception {
        subscriptions.put("sensors/+/signal", mock(IMqttMessageListener.class));
        when(client.isConnected()).thenReturn(true);

        connection.connectComplete(false, BROKER);

        verify(client).subscribe("sensors/+/signal", 1);
    }

    private static MqttMessage message(int id) {
        var message = new MqttMessage("{}".getBytes(StandardCharsets.UTF_8));
        message.setId(id);
        message.setQos(1);
        return message;
    }
}
