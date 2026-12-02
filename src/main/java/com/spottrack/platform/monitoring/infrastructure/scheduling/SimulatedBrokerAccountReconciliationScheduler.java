package com.spottrack.platform.monitoring.infrastructure.scheduling;

import com.spottrack.platform.monitoring.application.internal.simulation.SimulatedBrokerAccountReconciler;
import com.spottrack.platform.monitoring.infrastructure.messaging.mqtt.MqttBrokerPool;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs {@link SimulatedBrokerAccountReconciler}:
 * <ul>
 *   <li>every {@code simulation.reconcile-interval-ms} (default 60 s) over every broker;</li>
 *   <li>right away for a broker the backend has just (re)connected to, which is when a broker that
 *   was down comes back.</li>
 * </ul>
 * The work runs on its own single thread, never on the MQTT threads nor on Spring's shared
 * scheduler thread (a broker that is down can make one run last the dynsec timeouts). Requests
 * that arrive while the same work is already queued are merged.
 */
@Service
public class SimulatedBrokerAccountReconciliationScheduler {
    private static final Logger log = LoggerFactory.getLogger(SimulatedBrokerAccountReconciliationScheduler.class);

    private final SimulatedBrokerAccountReconciler reconciler;
    private final MqttBrokerPool mqttBrokerPool;
    private final ExecutorService executor;
    private final AtomicBoolean fullRunQueued = new AtomicBoolean();
    private final Set<String> brokerRunsQueued = ConcurrentHashMap.newKeySet();

    @Autowired
    public SimulatedBrokerAccountReconciliationScheduler(SimulatedBrokerAccountReconciler reconciler,
                                                         MqttBrokerPool mqttBrokerPool) {
        this(reconciler, mqttBrokerPool, Executors.newSingleThreadExecutor(runnable -> {
            var thread = new Thread(runnable, "simulation-reconciler");
            thread.setDaemon(true);
            return thread;
        }));
    }

    SimulatedBrokerAccountReconciliationScheduler(SimulatedBrokerAccountReconciler reconciler,
                                                  MqttBrokerPool mqttBrokerPool, ExecutorService executor) {
        this.reconciler = reconciler;
        this.mqttBrokerPool = mqttBrokerPool;
        this.executor = executor;
    }

    @PostConstruct
    void listenToBrokerConnections() {
        mqttBrokerPool.onBrokerConnected(this::onBrokerConnected);
    }

    @Scheduled(fixedDelayString = "${simulation.reconcile-interval-ms:60000}",
            initialDelayString = "${simulation.reconcile-initial-delay-ms:30000}")
    public void reconcilePeriodically() {
        if (!fullRunQueued.compareAndSet(false, true)) return;
        submit(() -> {
            fullRunQueued.set(false);
            try {
                var checked = reconciler.reconcile();
                log.debug("Simulated broker accounts reconciled ({} checked)", checked);
            } catch (RuntimeException e) {
                log.warn("Reconciliation of the simulated broker accounts failed, retrying on the next run: {}",
                        e.getMessage());
            }
        });
    }

    /** Called on an MQTT reconnection thread: only queues the work. */
    void onBrokerConnected(String brokerUrl) {
        if (!brokerRunsQueued.add(brokerUrl)) return;
        submit(() -> {
            brokerRunsQueued.remove(brokerUrl);
            try {
                var count = reconciler.reconcileBroker(brokerUrl);
                if (count > 0) log.info("Re-created {} simulated broker account(s) on {} after it (re)connected", count, brokerUrl);
            } catch (RuntimeException e) {
                log.warn("Re-creating the simulated broker accounts on {} failed, the periodic reconciliation will retry: {}",
                        brokerUrl, e.getMessage());
            }
        });
    }

    private void submit(Runnable work) {
        try {
            executor.execute(work);
        } catch (RejectedExecutionException e) {
            log.debug("Simulated broker account reconciliation not scheduled: shutting down");
        }
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
