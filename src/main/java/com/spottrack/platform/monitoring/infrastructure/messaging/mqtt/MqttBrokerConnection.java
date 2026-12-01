package com.spottrack.platform.monitoring.infrastructure.messaging.mqtt;

import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.MqttTopic;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * One subscriber connection to a single Mosquitto broker.
 * <p>
 * The brokers behind the load balancer are independent (no bridging), so a
 * device's messages only reach the broker the load balancer routed it to.
 * The backend therefore keeps one of these per broker and listens to all of them.
 * <p>
 * Delivery guarantees (QA-02, DDR-09):
 * <ul>
 *   <li>Persistent session: {@code cleanSession=false} with a stable client id, so the
 *       broker keeps the subscriptions and queues QoS 1 messages while the backend is down.</li>
 *   <li>Manual acknowledgement: a message is acknowledged only after its listener returned.
 *       When the listener throws (e.g. the database is down) the message is not acknowledged,
 *       Paho drops the connection, and the broker redelivers it when the pool reconnects.</li>
 * </ul>
 */
class MqttBrokerConnection implements MqttCallbackExtended {

    private static final Logger log = LoggerFactory.getLogger(MqttBrokerConnection.class);
    private static final int QOS = 1;

    private final String brokerUrl;
    private final Map<String, IMqttMessageListener> subscriptions;
    private final MqttClient client;
    private final MqttConnectOptions options;

    private volatile LocalDateTime lastConnectedAt;
    private volatile LocalDateTime lastDisconnectedAt;
    private volatile String lastError;

    MqttBrokerConnection(String brokerUrl, String clientId, Map<String, IMqttMessageListener> subscriptions,
                         MqttConnectionSettings settings) throws MqttException {
        this(brokerUrl, new MqttClient(brokerUrl, clientId, new MemoryPersistence()), subscriptions, settings);
    }

    MqttBrokerConnection(String brokerUrl, MqttClient client, Map<String, IMqttMessageListener> subscriptions,
                         MqttConnectionSettings settings) {
        this.brokerUrl = brokerUrl;
        this.subscriptions = subscriptions;
        this.client = client;
        this.client.setCallback(this);
        this.client.setManualAcks(true);

        this.options = new MqttConnectOptions();
        this.options.setCleanSession(false);
        this.options.setConnectionTimeout(5);
        this.options.setKeepAliveInterval(20);
        // Reconnection is driven by MqttBrokerPool, which also covers brokers
        // that were already down when the backend started.
        this.options.setAutomaticReconnect(false);
        settings.applyTo(this.options, brokerUrl);
    }

    /** Connects if not connected yet. Never throws: a broker being down must not stop the backend. */
    synchronized void ensureConnected() {
        if (client.isConnected()) return;
        try {
            client.connect(options);
        } catch (MqttException e) {
            lastError = e.getMessage();
            log.warn("MQTT broker {} unreachable: {}", brokerUrl, e.getMessage());
        }
    }

    synchronized void subscribe(String topicFilter) {
        if (!client.isConnected()) return; // applied on the next connectComplete
        try {
            // No per-subscription listener: messages are dispatched by messageArrived, which also
            // catches what the persistent session delivers before these subscriptions are renewed.
            client.subscribe(topicFilter, QOS);
        } catch (MqttException e) {
            log.warn("MQTT subscribe to {} on {} failed: {}", topicFilter, brokerUrl, e.getMessage());
        }
    }

    synchronized void disconnect() {
        try {
            if (client.isConnected()) client.disconnect();
            client.close();
        } catch (MqttException e) {
            log.debug("MQTT disconnect from {} failed: {}", brokerUrl, e.getMessage());
        }
    }

    @Override
    public void connectComplete(boolean reconnect, String serverURI) {
        lastConnectedAt = LocalDateTime.now();
        lastError = null;
        log.info("MQTT broker {} connected", brokerUrl);
        // The persistent session keeps the subscriptions; renewing them is harmless and
        // covers a broker that lost its session store.
        subscriptions.keySet().forEach(this::subscribe);
    }

    @Override
    public void connectionLost(Throwable cause) {
        lastDisconnectedAt = LocalDateTime.now();
        lastError = cause != null ? cause.getMessage() : "connection lost";
        log.warn("MQTT broker {} connection lost: {}", brokerUrl, lastError);
    }

    /**
     * Hands the message to the listener of the matching subscription, then acknowledges it.
     * A listener exception skips the acknowledgement and is rethrown, which makes Paho close
     * the connection; the broker redelivers the unacknowledged message on the next session.
     */
    @Override
    public void messageArrived(String topic, MqttMessage message) throws Exception {
        var listener = listenerFor(topic);
        if (listener != null) {
            try {
                listener.messageArrived(topic, message);
            } catch (Exception e) {
                log.warn("MQTT message {} on {} from {} not acknowledged, the broker will redeliver it: {}",
                        message.getId(), topic, brokerUrl, e.getMessage());
                throw e;
            }
        }
        client.messageArrivedComplete(message.getId(), message.getQos());
    }

    private IMqttMessageListener listenerFor(String topic) {
        for (var subscription : subscriptions.entrySet()) {
            if (MqttTopic.isMatched(subscription.getKey(), topic)) return subscription.getValue();
        }
        return null;
    }

    MqttConnectOptions connectOptions() {
        return options;
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
        // backend only subscribes
    }

    MqttBrokerStatus status() {
        return new MqttBrokerStatus(brokerUrl, client.isConnected(), lastConnectedAt, lastDisconnectedAt, lastError);
    }
}
