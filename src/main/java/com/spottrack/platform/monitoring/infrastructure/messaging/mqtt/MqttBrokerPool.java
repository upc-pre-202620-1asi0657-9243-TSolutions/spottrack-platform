package com.spottrack.platform.monitoring.infrastructure.messaging.mqtt;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Subscribes to every MQTT broker of the cluster.
 * <p>
 * Devices publish through the TCP load balancer, which pins each connection to
 * one of the (non-bridged) brokers. Listening to all of them is the only way the
 * backend sees every device, and it also lets us report each broker's health.
 * Configure the brokers with {@code mqtt.broker-urls} (comma separated).
 * <p>
 * Each broker has its own reconnection loop that never ends: a connected broker is checked
 * every {@link Backoff#healthCheck()}, a broker that is down is retried with an exponential
 * backoff capped at {@link Backoff#max()}. Nothing thrown by one attempt stops the loop, and a
 * broker that hangs does not delay the others.
 */
public class MqttBrokerPool {

    private static final Logger log = LoggerFactory.getLogger(MqttBrokerPool.class);

    /** Delays of the reconnection loop of each broker. */
    record Backoff(Duration initial, Duration max, Duration healthCheck) {
        static final Backoff DEFAULT = new Backoff(Duration.ofSeconds(1), Duration.ofSeconds(30), Duration.ofSeconds(5));

        /** Delay before the next attempt after {@code failures} consecutive failed ones (at least 1). */
        Duration afterFailures(int failures) {
            var shift = Math.min(Math.max(failures, 1) - 1, 20);
            var delay = initial.multipliedBy(1L << shift);
            return delay.compareTo(max) > 0 ? max : delay;
        }
    }

    @FunctionalInterface
    interface ConnectionFactory {
        MqttBrokerConnection create(String brokerUrl, Map<String, IMqttMessageListener> subscriptions) throws MqttException;
    }

    private final List<String> brokerUrls;
    private final ConnectionFactory connectionFactory;
    private final Backoff backoff;
    private final Map<String, IMqttMessageListener> subscriptions = new ConcurrentHashMap<>();
    private final List<MqttBrokerConnection> connections = new ArrayList<>();
    private final List<Consumer<String>> connectedListeners = new CopyOnWriteArrayList<>();
    private ScheduledExecutorService reconnector;
    private volatile boolean stopped;

    /**
     * @param clientId stable MQTT client id of this backend instance; the brokers keep its
     *                 persistent session (and queued messages) under this id (QA-02)
     */
    public MqttBrokerPool(List<String> brokerUrls, String clientId, MqttConnectionSettings settings) {
        this(brokerUrls, connectionFactory(clientId, settings), Backoff.DEFAULT);
    }

    MqttBrokerPool(List<String> brokerUrls, ConnectionFactory connectionFactory, Backoff backoff) {
        this.brokerUrls = brokerUrls.stream().map(String::trim).filter(url -> !url.isEmpty()).distinct().toList();
        this.connectionFactory = connectionFactory;
        this.backoff = backoff;
    }

    private static ConnectionFactory connectionFactory(String clientId, MqttConnectionSettings settings) {
        if (clientId == null || clientId.isBlank()) throw new IllegalArgumentException("mqtt.client-id is required");
        var id = clientId.trim();
        return (url, subscriptions) -> new MqttBrokerConnection(url, id, subscriptions, settings);
    }

    @PostConstruct
    void start() throws MqttException {
        for (var url : brokerUrls) {
            var connection = connectionFactory.create(url, subscriptions);
            connection.onConnected(this::notifyConnected);
            connections.add(connection);
        }
        log.info("MQTT subscribing to {} broker(s): {}", connections.size(), brokerUrls);
        var threads = new AtomicInteger();
        reconnector = Executors.newScheduledThreadPool(Math.max(1, connections.size()), r -> {
            var thread = new Thread(r, "mqtt-reconnector-" + threads.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        // First attempt in line, so the subscriptions made right after startup find the brokers that are up.
        connections.forEach(connection -> schedule(connection, check(connection)));
    }

    /** Subscribes on every broker, now and after each (re)connection. */
    public void subscribe(String topicFilter, IMqttMessageListener listener) {
        subscriptions.put(topicFilter, listener);
        connections.forEach(connection -> connection.subscribe(topicFilter));
    }

    /**
     * Called with the broker URL each time the backend's connection to it is (re)established
     * and subscribed, on a reconnection thread: the listener must hand any slow work off.
     */
    public void onBrokerConnected(Consumer<String> listener) {
        connectedListeners.add(listener);
    }

    public List<MqttBrokerStatus> status() {
        return connections.stream().map(MqttBrokerConnection::status).toList();
    }

    /** One attempt of the reconnection loop; never throws. @return delay before the next one */
    Duration check(MqttBrokerConnection connection) {
        try {
            return connection.ensureConnected()
                    ? backoff.healthCheck()
                    : backoff.afterFailures(connection.consecutiveFailures());
        } catch (Throwable e) {
            log.error("MQTT reconnection check of {} failed unexpectedly, retrying in {}", connection.brokerUrl(),
                    backoff.max(), e);
            return backoff.max();
        }
    }

    private void schedule(MqttBrokerConnection connection, Duration delay) {
        if (stopped) return;
        try {
            reconnector.schedule(() -> {
                var next = backoff.max();
                try {
                    next = check(connection);
                } finally {
                    schedule(connection, next);
                }
            }, delay.toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            if (!stopped) log.error("MQTT reconnection of {} could not be scheduled", connection.brokerUrl(), e);
        }
    }

    private void notifyConnected(String brokerUrl) {
        for (var listener : connectedListeners) {
            try {
                listener.accept(brokerUrl);
            } catch (RuntimeException e) {
                log.warn("MQTT broker-connected listener failed for {}: {}", brokerUrl, e.getMessage());
            }
        }
    }

    @PreDestroy
    void stop() {
        stopped = true;
        if (reconnector != null) reconnector.shutdownNow();
        connections.forEach(MqttBrokerConnection::disconnect);
    }
}
