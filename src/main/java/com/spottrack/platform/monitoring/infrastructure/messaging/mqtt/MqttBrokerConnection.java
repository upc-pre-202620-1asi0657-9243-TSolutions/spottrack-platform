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

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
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
 * Reconnection (driven by {@link MqttBrokerPool}, which keeps calling {@link #ensureConnected()}):
 * <ul>
 *   <li>Every blocking Paho call is bounded ({@code setTimeToWait}). Paho has no CONNACK timeout
 *       (its keepalive only starts once connected) and {@code MqttClient} waits forever by default,
 *       so a broker that accepts the connection and then vanishes without a reset (a container
 *       killed while the broker VM boots) used to block the reconnecting thread for good: the
 *       backend never came back after the three brokers were restarted.</li>
 *   <li>After a failed attempt the Paho client is discarded and a fresh one is used next time:
 *       a client whose connect timed out still has that connect in progress and would refuse
 *       every new one.</li>
 *   <li>Connecting and renewing the subscriptions happen on the pool's thread, not on Paho's
 *       callback thread, so a subscription that fails or is refused makes the attempt fail and
 *       be retried instead of leaving a connection that receives nothing. They are renewed on
 *       every connection, so a broker that lost its session store still delivers.</li>
 * </ul>
 */
class MqttBrokerConnection implements MqttCallbackExtended {

    private static final Logger log = LoggerFactory.getLogger(MqttBrokerConnection.class);
    private static final int QOS = 1;
    private static final int SUBSCRIPTION_REFUSED = 0x80;
    static final int CONNECTION_TIMEOUT_SECONDS = 5;
    /** Default upper bound of any blocking Paho call (connect, subscribe). */
    static final Duration OPERATION_TIMEOUT = Duration.ofSeconds(CONNECTION_TIMEOUT_SECONDS + 5L);

    /** Creates the Paho client; called again each time a broken one is discarded. */
    @FunctionalInterface
    interface ClientFactory {
        MqttClient create() throws MqttException;
    }

    /** Told after every successful (re)connection, on the pool's thread. */
    @FunctionalInterface
    interface ConnectedListener {
        void connected(String brokerUrl);
    }

    private final String brokerUrl;
    private final Map<String, IMqttMessageListener> subscriptions;
    private final ClientFactory clientFactory;
    private final MqttConnectOptions options;
    private final Duration operationTimeout;
    private volatile ConnectedListener connectedListener = url -> { };

    private volatile MqttClient client;
    /** False until every subscription has been confirmed on the current connection. */
    private volatile boolean subscribed;
    private volatile int consecutiveFailures;
    private volatile LocalDateTime lastConnectedAt;
    private volatile LocalDateTime lastDisconnectedAt;
    private volatile String lastError;

    MqttBrokerConnection(String brokerUrl, String clientId, Map<String, IMqttMessageListener> subscriptions,
                         MqttConnectionSettings settings) throws MqttException {
        this(brokerUrl, () -> new MqttClient(brokerUrl, clientId, new MemoryPersistence()), subscriptions, settings,
                OPERATION_TIMEOUT);
    }

    MqttBrokerConnection(String brokerUrl, ClientFactory clientFactory, Map<String, IMqttMessageListener> subscriptions,
                         MqttConnectionSettings settings, Duration operationTimeout) throws MqttException {
        this.brokerUrl = brokerUrl;
        this.operationTimeout = operationTimeout;
        this.subscriptions = subscriptions;
        this.clientFactory = clientFactory;

        this.options = new MqttConnectOptions();
        this.options.setCleanSession(false);
        this.options.setConnectionTimeout(CONNECTION_TIMEOUT_SECONDS);
        this.options.setKeepAliveInterval(20);
        // Reconnection is driven by MqttBrokerPool, which also covers brokers
        // that were already down when the backend started.
        this.options.setAutomaticReconnect(false);
        settings.applyTo(this.options, brokerUrl);

        this.client = newClient();
    }

    void onConnected(ConnectedListener listener) {
        this.connectedListener = listener;
    }

    String brokerUrl() {
        return brokerUrl;
    }

    /**
     * Connects and renews every subscription unless that is already the case.
     * Never throws: a broker being down must not stop the backend.
     *
     * @return whether the connection is up with every subscription in place
     */
    synchronized boolean ensureConnected() {
        if (client.isConnected() && subscribed) return true;
        try {
            if (!client.isConnected()) client.connect(options);
            subscribeAll();
            subscribed = true;
            consecutiveFailures = 0;
            lastConnectedAt = LocalDateTime.now();
            lastError = null;
            log.info("MQTT broker {} connected, subscribed to {}", brokerUrl, subscriptions.keySet());
        } catch (Exception e) {
            consecutiveFailures++;
            lastError = describe(e);
            log.warn("MQTT broker {} unreachable (attempt {}): {}", brokerUrl, consecutiveFailures, lastError);
            replaceClient();
            return false;
        }
        notifyConnected();
        return true;
    }

    /** Subscribes on the live connection; when that fails, the next {@link #ensureConnected()} retries. */
    synchronized void subscribe(String topicFilter) {
        if (!client.isConnected()) return; // applied on the next connection
        try {
            subscribeOrFail(new String[]{topicFilter});
        } catch (MqttException | RuntimeException e) {
            subscribed = false;
            log.warn("MQTT subscribe to {} on {} failed, retrying on the next check: {}", topicFilter, brokerUrl, describe(e));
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

    int consecutiveFailures() {
        return consecutiveFailures;
    }

    /** Runs on Paho's callback thread: only records the state, never calls back into Paho. */
    @Override
    public void connectComplete(boolean reconnect, String serverURI) {
        lastConnectedAt = LocalDateTime.now();
    }

    @Override
    public void connectionLost(Throwable cause) {
        subscribed = false;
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

    private void subscribeAll() throws MqttException {
        var filters = subscriptions.keySet().toArray(String[]::new);
        if (filters.length > 0) subscribeOrFail(filters);
    }

    /**
     * No per-subscription listener: messages are dispatched by messageArrived, which also
     * catches what the persistent session delivers before the subscriptions are renewed.
     */
    private void subscribeOrFail(String[] filters) throws MqttException {
        var qos = new int[filters.length];
        Arrays.fill(qos, QOS);
        client.subscribe(filters, qos); // Paho writes the granted QoS back into the array
        for (int i = 0; i < filters.length; i++) {
            if (qos[i] == SUBSCRIPTION_REFUSED) {
                throw new MqttException(MqttException.REASON_CODE_SUBSCRIBE_FAILED);
            }
        }
    }

    private MqttClient newClient() throws MqttException {
        var fresh = clientFactory.create();
        fresh.setCallback(this);
        fresh.setManualAcks(true);
        fresh.setTimeToWait(operationTimeout.toMillis());
        return fresh;
    }

    /** Discards the client of a failed attempt; closing it may block, so that happens in the background. */
    private void replaceClient() {
        subscribed = false;
        MqttClient fresh;
        try {
            fresh = newClient();
        } catch (MqttException | RuntimeException e) {
            log.warn("MQTT client for {} could not be recreated, keeping the current one: {}", brokerUrl, describe(e));
            return;
        }
        var broken = client;
        client = fresh;
        if (broken == fresh) return;
        Thread.ofVirtual().name("mqtt-client-closer").start(() -> closeQuietly(broken));
    }

    private void closeQuietly(MqttClient broken) {
        try {
            broken.disconnectForcibly(0, 1000, false);
        } catch (Exception ignored) {
            // already disconnected
        }
        try {
            broken.close(true);
        } catch (Exception e) {
            log.debug("MQTT client of {} could not be closed: {}", brokerUrl, e.getMessage());
        }
    }

    private void notifyConnected() {
        try {
            connectedListener.connected(brokerUrl);
        } catch (RuntimeException e) {
            log.warn("MQTT connected listener for {} failed: {}", brokerUrl, e.getMessage());
        }
    }

    private static String describe(Exception e) {
        if (e instanceof MqttException mqtt) return "MQTT error " + mqtt.getReasonCode() + " (" + mqtt.getMessage() + ")";
        return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " (" + e.getMessage() + ")");
    }
}
