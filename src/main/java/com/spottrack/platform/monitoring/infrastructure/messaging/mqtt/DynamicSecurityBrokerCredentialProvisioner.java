package com.spottrack.platform.monitoring.infrastructure.messaging.mqtt;

import com.spottrack.platform.monitoring.application.ports.BrokerCredentialProvisioner;
import com.spottrack.platform.monitoring.application.ports.BrokerProvisioningException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Creates a device's MQTT account on every Mosquitto broker through the dynamic-security plugin.
 * <p>
 * The brokers are independent and the load balancer may route a device to any of them, but the
 * system has to keep working while only one of them is up (ADD, iteration 2). So:
 * <ul>
 *   <li>{@code provision} succeeds when at least one broker applied it. A broker that answered
 *   with an error gets a {@code deleteClient} (it may hold a half-applied account); one that could
 *   not be reached is left as is. The failed brokers are logged as a WARN. Only when no broker
 *   applied it is the account deleted from every broker and an exception thrown.</li>
 *   <li>{@code ensureProvisioned} and {@code reprovisionOn} fill in, later, the brokers that
 *   missed it (see {@code SimulatedBrokerAccountReconciler}).</li>
 * </ul>
 * The commands of one broker travel in one message and are idempotent as a unit, which is what
 * makes retrying after a transport error safe.
 * <p>
 * The secret and the commands that carry it are never logged nor included in exception messages.
 */
public class DynamicSecurityBrokerCredentialProvisioner implements BrokerCredentialProvisioner {
    private static final Logger log = LoggerFactory.getLogger(DynamicSecurityBrokerCredentialProvisioner.class);
    private static final Pattern DEVICE_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");
    /** Accounts of the platform itself: a device must never be able to overwrite them. */
    static final Set<String> RESERVED_USERNAMES = Set.of("spottrack-backend", "spottrack-dynsec-admin");

    private final DynsecBrokerClient client;
    private final DynsecProvisionerSettings settings;

    DynamicSecurityBrokerCredentialProvisioner(DynsecBrokerClient client, DynsecProvisionerSettings settings) {
        this.client = client;
        this.settings = settings;
    }

    @Override
    public void provision(String deviceId, String secret) {
        requireValidDeviceId(deviceId);
        requireSecret(deviceId, secret);
        var commands = provisionCommands(deviceId, secret);

        var failures = failuresOf(fanOut(settings.brokerUrls(), url -> commands),
                DynamicSecurityBrokerCredentialProvisioner::evaluateProvision);
        var total = settings.brokerUrls().size();
        if (failures.isEmpty()) {
            log.info("Broker credential of device_id={} created on {} broker(s)", deviceId, total);
            return;
        }

        if (failures.size() < total) {
            removeFrom(deviceId, failures.stream().filter(BrokerFailure::answered).map(BrokerFailure::brokerUrl).toList());
            log.warn("Broker credential of device_id={} created on {} of {} broker(s); not on {}", deviceId,
                    total - failures.size(), total, describe(failures));
            return;
        }

        var rollbackFailures = removeFrom(deviceId, settings.brokerUrls());
        throw new BrokerProvisioningException("Could not create the broker credential of device_id=" + deviceId
                + " on any broker: " + describe(failures) + (rollbackFailures.isEmpty()
                ? "; it was removed from every broker"
                : "; it may still exist on " + describe(rollbackFailures)));
    }

    @Override
    public void revoke(String deviceId) {
        requireValidDeviceId(deviceId);
        var failures = failuresOf(fanOut(settings.brokerUrls(), url -> List.of(DynsecCommand.deleteClient(deviceId))),
                DynamicSecurityBrokerCredentialProvisioner::evaluateDelete);
        if (failures.isEmpty()) {
            log.info("Broker credential of device_id={} removed from {} broker(s)", deviceId, settings.brokerUrls().size());
            return;
        }
        throw new BrokerProvisioningException("Could not remove the broker credential of device_id=" + deviceId
                + " from " + describe(failures));
    }

    /**
     * Two messages per broker: one {@code getClient} per device, then {@code createClient} +
     * {@code addClientRole} for the missing accounts and {@code addClientRole} for the ones without
     * the sensor role. Existing accounts are not recreated, because recreating one disconnects the
     * device using it.
     */
    @Override
    public void ensureProvisioned(Map<String, String> secretsByDeviceId) {
        var devices = validDevices(secretsByDeviceId);
        if (devices.isEmpty()) return;
        var deviceIds = List.copyOf(devices.keySet());
        var lookups = fanOut(settings.brokerUrls(),
                url -> deviceIds.stream().map(DynsecCommand::getClient).toList());

        var failures = new ArrayList<BrokerFailure>();
        var repairs = new LinkedHashMap<String, List<DynsecCommand>>();
        for (var lookup : lookups) {
            if (!lookup.answered()) {
                failures.add(new BrokerFailure(lookup.brokerUrl(), lookup.transportError(), false));
                continue;
            }
            if (lookup.results().size() != deviceIds.size()) {
                failures.add(new BrokerFailure(lookup.brokerUrl(), "unexpected answer of the broker", true));
                continue;
            }
            var commands = new ArrayList<DynsecCommand>();
            for (int i = 0; i < deviceIds.size(); i++) {
                var deviceId = deviceIds.get(i);
                var result = lookup.results().get(i);
                if (result.ok()) {
                    if (!result.clientRoles().contains(settings.sensorRole())) {
                        commands.add(DynsecCommand.addClientRole(deviceId, settings.sensorRole()));
                    }
                } else if (DynsecResult.CLIENT_NOT_FOUND.equals(result.error())) {
                    commands.add(DynsecCommand.createClient(deviceId, devices.get(deviceId)));
                    commands.add(DynsecCommand.addClientRole(deviceId, settings.sensorRole()));
                } else {
                    log.warn("Could not look up the broker account of device_id={} on {}: {}", deviceId,
                            lookup.brokerUrl(), result.error());
                }
            }
            if (!commands.isEmpty()) repairs.put(lookup.brokerUrl(), commands);
        }

        for (var repair : fanOut(repairs.keySet(), repairs::get)) {
            var commands = repairs.get(repair.brokerUrl());
            var reason = evaluateRepair(repair, commands);
            if (reason != null) {
                failures.add(new BrokerFailure(repair.brokerUrl(), reason, repair.answered()));
            } else {
                log.info("Reconciled {} broker account(s) on {}: {}", accountsTouched(commands), repair.brokerUrl(),
                        commands.stream().map(c -> c.name() + " " + c.arguments().get("username")).toList());
            }
        }

        if (failures.isEmpty()) return;
        var failedBrokers = failures.stream().map(BrokerFailure::brokerUrl).distinct().count();
        if (failedBrokers == settings.brokerUrls().size()) {
            throw new BrokerProvisioningException("Could not reconcile " + devices.size()
                    + " broker credential(s) on any broker: " + describe(failures));
        }
        log.warn("Reconciliation of {} broker credential(s) incomplete on {}", devices.size(), describe(failures));
    }

    @Override
    public void reprovisionOn(String broker, Map<String, String> secretsByDeviceId) {
        var url = broker == null ? "" : broker.trim();
        if (!settings.brokerUrls().contains(url)) {
            log.debug("Not re-provisioning on {}: not a broker of the cluster", broker);
            return;
        }
        var devices = validDevices(secretsByDeviceId);
        if (devices.isEmpty()) return;
        var deviceIds = List.copyOf(devices.keySet());
        var commands = deviceIds.stream()
                .flatMap(deviceId -> provisionCommands(deviceId, devices.get(deviceId)).stream())
                .toList();

        var attempt = fanOut(List.of(url), u -> commands).getFirst();
        if (!attempt.answered()) {
            throw new BrokerProvisioningException("Could not re-provision " + devices.size()
                    + " broker credential(s) on " + url + ": " + attempt.transportError());
        }
        if (attempt.results().size() != commands.size()) {
            throw new BrokerProvisioningException("Could not re-provision " + devices.size()
                    + " broker credential(s) on " + url + ": unexpected answer of the broker");
        }
        var failed = new ArrayList<String>();
        for (int i = 0; i < deviceIds.size(); i++) {
            var reason = evaluateProvision(attempt.results().subList(i * 3, i * 3 + 3));
            if (reason != null) failed.add(deviceIds.get(i) + " (" + reason + ")");
        }
        if (failed.isEmpty()) {
            log.info("Re-provisioned {} broker credential(s) on {}", devices.size(), url);
        } else {
            log.warn("Re-provisioned {} of {} broker credential(s) on {}; failed: {}", devices.size() - failed.size(),
                    devices.size(), url, failed);
        }
    }

    private List<DynsecCommand> provisionCommands(String deviceId, String secret) {
        return List.of(
                DynsecCommand.deleteClient(deviceId),
                DynsecCommand.createClient(deviceId, secret),
                DynsecCommand.addClientRole(deviceId, settings.sensorRole()));
    }

    /** Deletes the account from the given brokers; returns the brokers where that failed. */
    private List<BrokerFailure> removeFrom(String deviceId, Collection<String> brokerUrls) {
        if (brokerUrls.isEmpty()) return List.of();
        var failures = failuresOf(fanOut(brokerUrls, url -> List.of(DynsecCommand.deleteClient(deviceId))),
                DynamicSecurityBrokerCredentialProvisioner::evaluateDelete);
        if (!failures.isEmpty()) {
            log.error("Removal of the broker credential of device_id={} failed on {}; revoke it again", deviceId,
                    describe(failures));
        }
        return failures;
    }

    /** Valid device ids with a secret, in a stable order; the others are skipped with a WARN. */
    private static Map<String, String> validDevices(Map<String, String> secretsByDeviceId) {
        var devices = new LinkedHashMap<String, String>();
        secretsByDeviceId.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> {
                    if (isValidDeviceId(entry.getKey()) && entry.getValue() != null && !entry.getValue().isBlank()) {
                        devices.put(entry.getKey(), entry.getValue());
                    } else {
                        log.warn("Skipping the broker credential of device_id={}: invalid id or empty secret",
                                isValidDeviceId(entry.getKey()) ? entry.getKey() : "<invalid>");
                    }
                });
        return devices;
    }

    private static boolean isValidDeviceId(String deviceId) {
        return deviceId != null && DEVICE_ID.matcher(deviceId).matches() && !RESERVED_USERNAMES.contains(deviceId);
    }

    private static void requireValidDeviceId(String deviceId) {
        if (!isValidDeviceId(deviceId)) {
            throw new BrokerProvisioningException("Invalid device_id for a broker credential");
        }
    }

    private static void requireSecret(String deviceId, String secret) {
        if (secret == null || secret.isBlank()) {
            throw new BrokerProvisioningException("The broker secret of device_id=" + deviceId + " is empty");
        }
    }

    /** @return null when the results are what we expected, otherwise why not */
    private static String evaluateProvision(List<DynsecResult> results) {
        if (results.size() != 3) return "unexpected answer of the broker";
        var deleted = results.get(0);
        if (!deleted.ok() && !DynsecResult.CLIENT_NOT_FOUND.equals(deleted.error())) return "deleteClient: " + deleted.error();
        for (var result : results.subList(1, results.size())) {
            if (!result.ok()) return result.command() + ": " + result.error();
        }
        return null;
    }

    private static String evaluateDelete(List<DynsecResult> results) {
        if (results.size() != 1) return "unexpected answer of the broker";
        var result = results.get(0);
        if (result.ok() || DynsecResult.CLIENT_NOT_FOUND.equals(result.error())) return null;
        return "deleteClient: " + result.error();
    }

    /** A concurrent creation ("Client already exists") is as good as ours. */
    private static String evaluateRepair(Attempt attempt, List<DynsecCommand> commands) {
        if (!attempt.answered()) return attempt.transportError();
        if (attempt.results().size() != commands.size()) return "unexpected answer of the broker";
        var errors = new ArrayList<String>();
        for (var result : attempt.results()) {
            if (!result.ok() && !DynsecResult.CLIENT_ALREADY_EXISTS.equals(result.error())) {
                errors.add(result.command() + ": " + result.error());
            }
        }
        return errors.isEmpty() ? null : String.join(", ", errors.stream().distinct().toList());
    }

    private static long accountsTouched(List<DynsecCommand> commands) {
        return commands.stream().map(command -> command.arguments().get("username")).distinct().count();
    }

    private static List<BrokerFailure> failuresOf(List<Attempt> attempts, Function<List<DynsecResult>, String> evaluator) {
        var failures = new ArrayList<BrokerFailure>();
        for (var attempt : attempts) {
            if (!attempt.answered()) {
                failures.add(new BrokerFailure(attempt.brokerUrl(), attempt.transportError(), false));
                continue;
            }
            var reason = evaluator.apply(attempt.results());
            if (reason != null) failures.add(new BrokerFailure(attempt.brokerUrl(), reason, true));
        }
        return failures;
    }

    /** Runs each broker's commands on it, all brokers in parallel, within the total timeout. */
    private List<Attempt> fanOut(Collection<String> brokerUrls, Function<String, List<DynsecCommand>> commandsFor) {
        var urls = List.copyOf(brokerUrls);
        if (urls.isEmpty()) return List.of();
        List<Callable<Attempt>> tasks = urls.stream()
                .<Callable<Attempt>>map(url -> () -> runOnBroker(url, commandsFor.apply(url)))
                .toList();

        var attempts = new ArrayList<Attempt>();
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        try {
            var futures = executor.invokeAll(tasks, settings.totalTimeout().toMillis(), TimeUnit.MILLISECONDS);
            for (int i = 0; i < urls.size(); i++) {
                var future = futures.get(i);
                if (future.isCancelled()) {
                    attempts.add(Attempt.unreachable(urls.get(i), "timed out"));
                    continue;
                }
                try {
                    attempts.add(future.get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    attempts.add(Attempt.unreachable(urls.get(i), "interrupted"));
                } catch (Exception e) {
                    attempts.add(Attempt.unreachable(urls.get(i), "unexpected error " + e.getClass().getSimpleName()));
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            attempts.clear();
            urls.forEach(url -> attempts.add(Attempt.unreachable(url, "interrupted")));
        } finally {
            executor.shutdownNow();
        }
        return attempts;
    }

    private Attempt runOnBroker(String url, List<DynsecCommand> commands) {
        String lastError = "unreachable";
        for (int attempt = 1; attempt <= settings.maxAttempts(); attempt++) {
            try {
                return new Attempt(url, client.execute(url, commands), null);
            } catch (DynsecTransportException e) {
                lastError = e.getMessage();
                log.debug("Dynsec attempt {}/{} on {} failed: {}", attempt, settings.maxAttempts(), url, e.getMessage());
                if (attempt < settings.maxAttempts() && !pause()) return Attempt.unreachable(url, "interrupted");
            }
        }
        return Attempt.unreachable(url, lastError);
    }

    private boolean pause() {
        try {
            Thread.sleep(settings.retryDelay());
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static String describe(List<BrokerFailure> failures) {
        return String.join(", ", failures.stream().map(BrokerFailure::toString).toList());
    }

    /** What one broker answered, or why it could not be asked ({@code transportError} not null). */
    private record Attempt(String brokerUrl, List<DynsecResult> results, String transportError) {
        static Attempt unreachable(String brokerUrl, String reason) {
            return new Attempt(brokerUrl, List.of(), reason == null || reason.isBlank() ? "unreachable" : reason);
        }

        boolean answered() {
            return transportError == null;
        }
    }

    /** @param answered whether the broker answered (with an error) rather than being unreachable */
    private record BrokerFailure(String brokerUrl, String reason, boolean answered) {
        @Override
        public String toString() {
            return brokerUrl + " (" + reason + ")";
        }
    }
}
