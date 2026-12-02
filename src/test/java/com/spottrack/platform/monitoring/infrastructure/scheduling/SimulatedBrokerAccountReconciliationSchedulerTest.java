package com.spottrack.platform.monitoring.infrastructure.scheduling;

import com.spottrack.platform.monitoring.application.internal.simulation.SimulatedBrokerAccountReconciler;
import com.spottrack.platform.monitoring.application.ports.BrokerProvisioningException;
import com.spottrack.platform.monitoring.infrastructure.messaging.mqtt.MqttBrokerPool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SimulatedBrokerAccountReconciliationSchedulerTest {
    private static final String BROKER = "ssl://10.0.0.2:8883";

    private SimulatedBrokerAccountReconciler reconciler;
    private MqttBrokerPool pool;
    private ExecutorService executor;
    private SimulatedBrokerAccountReconciliationScheduler scheduler;
    private Consumer<String> brokerConnected;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        reconciler = mock(SimulatedBrokerAccountReconciler.class);
        pool = mock(MqttBrokerPool.class);
        executor = Executors.newSingleThreadExecutor();
        scheduler = new SimulatedBrokerAccountReconciliationScheduler(reconciler, pool, executor);
        scheduler.listenToBrokerConnections();
        ArgumentCaptor<Consumer<String>> listener = ArgumentCaptor.forClass(Consumer.class);
        verify(pool).onBrokerConnected(listener.capture());
        brokerConnected = listener.getValue();
    }

    @AfterEach
    void tearDown() {
        scheduler.stop();
    }

    @Test
    void aBrokerReconnectionRecreatesTheSimulatedAccountsOnThatBroker() {
        brokerConnected.accept(BROKER);

        verify(reconciler, timeout(2_000)).reconcileBroker(BROKER);
        verify(reconciler, never()).reconcile();
    }

    @Test
    void theReconnectionWorkNeverRunsOnTheCallingMqttThread() throws Exception {
        var release = new CountDownLatch(1);
        var ranOn = new Thread[1];
        when(reconciler.reconcileBroker(BROKER)).thenAnswer(invocation -> {
            ranOn[0] = Thread.currentThread();
            release.await(5, TimeUnit.SECONDS);
            return 3;
        });

        var start = System.nanoTime();
        brokerConnected.accept(BROKER);
        var elapsed = Duration.ofNanos(System.nanoTime() - start);
        release.countDown();

        assertTrue(elapsed.compareTo(Duration.ofSeconds(1)) < 0, "the MQTT thread was held for " + elapsed);
        verify(reconciler, timeout(2_000)).reconcileBroker(BROKER);
        assertNotEquals(Thread.currentThread(), ranOn[0]);
    }

    @Test
    void thePeriodicRunReconcilesEveryEnabledGym() {
        scheduler.reconcilePeriodically();

        verify(reconciler, timeout(2_000)).reconcile();
    }

    @Test
    void aFailedRunIsLoggedAndTheNextOneStillHappens() {
        when(reconciler.reconcile()).thenThrow(new BrokerProvisioningException("no broker reachable")).thenReturn(2);
        when(reconciler.reconcileBroker(BROKER)).thenThrow(new BrokerProvisioningException("unreachable"));

        assertDoesNotThrow(() -> {
            scheduler.reconcilePeriodically();
            brokerConnected.accept(BROKER);
        });
        verify(reconciler, timeout(2_000)).reconcileBroker(BROKER);
        scheduler.reconcilePeriodically();

        verify(reconciler, timeout(2_000).times(2)).reconcile();
    }
}
