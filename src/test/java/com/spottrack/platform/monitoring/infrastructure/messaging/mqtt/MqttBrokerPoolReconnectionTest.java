package com.spottrack.platform.monitoring.infrastructure.messaging.mqtt;

import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The backend's subscriptions survive every broker going down and coming back (incident: after the
 * three brokers were restarted the backend never reconnected until it was restarted itself).
 * Real Paho clients against {@link FakeMqttBroker}s.
 */
class MqttBrokerPoolReconnectionTest {
    private static final String SIGNAL = "sensors/+/signal";
    private static final String HEARTBEAT = "sensors/+/heartbeat";
    private static final Duration DEADLINE = Duration.ofSeconds(20);
    private static final Duration OPERATION_TIMEOUT = Duration.ofMillis(700);
    private static final MqttBrokerPool.Backoff FAST =
            new MqttBrokerPool.Backoff(Duration.ofMillis(50), Duration.ofMillis(300), Duration.ofMillis(100));

    private final List<FakeMqttBroker> brokers = new ArrayList<>();
    private final List<String> connectedEvents = new CopyOnWriteArrayList<>();
    private MqttBrokerPool pool;

    @BeforeEach
    void setUp() throws Exception {
        for (int i = 0; i < 3; i++) brokers.add(new FakeMqttBroker());
        var settings = new MqttConnectionSettings("", "", "");
        pool = new MqttBrokerPool(brokers.stream().map(FakeMqttBroker::url).toList(),
                (url, subscriptions) -> new MqttBrokerConnection(url,
                        () -> new MqttClient(url, "spottrack-backend-test", new MemoryPersistence()),
                        subscriptions, settings, OPERATION_TIMEOUT),
                FAST);
        pool.onBrokerConnected(connectedEvents::add);
        pool.start();
        pool.subscribe(SIGNAL, mock(IMqttMessageListener.class));
        pool.subscribe(HEARTBEAT, mock(IMqttMessageListener.class));
        await("initial subscriptions", () -> brokers.stream().allMatch(this::hasBothFilters));
    }

    @AfterEach
    void tearDown() throws Exception {
        pool.stop();
        for (var broker : brokers) broker.close();
    }

    @Test
    void reconnectsAndResubscribesAfterEveryBrokerWasDown() {
        brokers.forEach(FakeMqttBroker::stop);
        await("every broker seen as down", () -> pool.status().stream().noneMatch(MqttBrokerStatus::connected));
        brokers.forEach(broker -> broker.subscriptions.clear());
        connectedEvents.clear();
        sleep(Duration.ofMillis(800)); // several failed attempts while they are down

        brokers.forEach(FakeMqttBroker::start);

        await("every broker reconnected and resubscribed",
                () -> brokers.stream().allMatch(this::hasBothFilters)
                        && pool.status().stream().allMatch(MqttBrokerStatus::connected));
        assertEquals(Set.copyOf(brokers.stream().map(FakeMqttBroker::url).toList()), Set.copyOf(connectedEvents));
    }

    @Test
    void aConnectThatNeverGetsItsConnackDoesNotFreezeTheReconnectionOfAnyBroker() {
        brokers.forEach(FakeMqttBroker::stop);
        await("every broker seen as down", () -> pool.status().stream().noneMatch(MqttBrokerStatus::connected));
        brokers.forEach(broker -> broker.subscriptions.clear());
        // Paho has no CONNACK timeout: these attempts used to block the reconnecting thread forever.
        brokers.get(0).ignoreNextConnects(2);
        brokers.get(1).ignoreNextConnects(1);

        brokers.forEach(FakeMqttBroker::start);

        await("every broker reconnected and resubscribed",
                () -> brokers.stream().allMatch(this::hasBothFilters)
                        && pool.status().stream().allMatch(MqttBrokerStatus::connected));
        assertTrue(brokers.get(0).connects.get() >= 3, "connects: " + brokers.get(0).connects.get());
    }

    @Test
    void keepsRetryingWhenTheConnectionDropsWhileResubscribing() {
        var broker = brokers.get(0);
        broker.stop();
        await("broker seen as down", () -> !pool.status().get(0).connected());
        broker.subscriptions.clear();
        // Connected, SUBSCRIBE sent, connection gone before the SUBACK: not subscribed, so not done.
        broker.dropConnectionOnNextSubscribes(2);

        broker.start();

        await("broker reconnected and resubscribed", () -> hasBothFilters(broker) && pool.status().get(0).connected());
        assertTrue(broker.connects.get() >= 3, "connects: " + broker.connects.get());
    }

    @Test
    void oneBrokerDownDoesNotAffectTheOthers() {
        brokers.get(1).stop();
        await("broker 2 seen as down", () -> !pool.status().get(1).connected());

        assertTrue(pool.status().get(0).connected());
        assertTrue(pool.status().get(2).connected());

        brokers.get(1).subscriptions.clear();
        brokers.get(1).start();
        await("broker 2 back", () -> hasBothFilters(brokers.get(1)));
    }

    @Test
    void anUnexpectedErrorInOneAttemptDoesNotStopTheLoop() throws Exception {
        var connection = mock(MqttBrokerConnection.class);
        when(connection.brokerUrl()).thenReturn("tcp://broken:1883");
        when(connection.ensureConnected()).thenThrow(new IllegalStateException("boom")).thenReturn(false);
        when(connection.consecutiveFailures()).thenReturn(3);

        assertEquals(FAST.max(), pool.check(connection));
        assertEquals(Duration.ofMillis(200), pool.check(connection));
    }

    @Test
    void backoffDoublesUpToTheCap() {
        var backoff = MqttBrokerPool.Backoff.DEFAULT;
        assertEquals(Duration.ofSeconds(1), backoff.afterFailures(1));
        assertEquals(Duration.ofSeconds(2), backoff.afterFailures(2));
        assertEquals(Duration.ofSeconds(16), backoff.afterFailures(5));
        assertEquals(Duration.ofSeconds(30), backoff.afterFailures(6));
        assertEquals(Duration.ofSeconds(30), backoff.afterFailures(1_000));
    }

    private boolean hasBothFilters(FakeMqttBroker broker) {
        var seen = broker.subscriptions.stream().flatMap(List::stream).toList();
        return seen.contains(SIGNAL) && seen.contains(HEARTBEAT);
    }

    private static void await(String what, BooleanSupplier condition) {
        var deadline = System.nanoTime() + DEADLINE.toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) return;
            sleep(Duration.ofMillis(25));
        }
        fail("timed out waiting for: " + what);
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
