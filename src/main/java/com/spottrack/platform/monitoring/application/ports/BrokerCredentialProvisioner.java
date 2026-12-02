package com.spottrack.platform.monitoring.application.ports;

import java.util.Map;

/**
 * Creates and removes the MQTT credential of a device on the broker cluster.
 * <p>
 * The brokers are independent and a load balancer routes a device to any of them. The system must
 * keep working while at least one broker is up (ADD, iteration 2), so provisioning does not wait
 * for every broker:
 * <ul>
 *   <li>{@link #provision} replaces any previous secret of the same device. It succeeds when at
 *   least one broker applied it; the brokers that failed are reported in the log (never the
 *   secret). It throws only when no broker applied it, and then the credential has been removed
 *   from every broker it could reach (a device that was being re-issued is left without
 *   credential, never with a mixed one).</li>
 *   <li>{@link #revoke} is idempotent: a device that has no credential is not an error. It tries
 *   every broker even when one fails and throws at the end, so a later retry can finish the job.</li>
 *   <li>{@link #ensureProvisioned} and {@link #reprovisionOn} let a reconciliation fill in the
 *   brokers that missed a provisioning (down, or restarted with lost state). They need the secret
 *   again, so they only work for devices whose secret the backend can recompute.</li>
 * </ul>
 * Exception messages must never contain the secret.
 */
public interface BrokerCredentialProvisioner {

    /**
     * Bean name shared by every implementation. They are mutually exclusive on
     * {@code pairing.provisioner.mode}, so exactly one of them is registered under it.
     */
    String BEAN_NAME = "brokerCredentialProvisioner";

    void provision(String deviceId, String secret);

    void revoke(String deviceId);

    /**
     * Makes sure every device has its account (with the sensor role) on every reachable broker,
     * without touching an account that already exists, so connected devices are not disconnected.
     * Best effort per broker and per device; brokers that are down are skipped and reported in the log.
     *
     * @throws BrokerProvisioningException when no broker could be reconciled
     */
    default void ensureProvisioned(Map<String, String> secretsByDeviceId) {
        secretsByDeviceId.forEach(this::provision);
    }

    /**
     * Recreates every given account on one broker only (replacing whatever it had), for a broker
     * that has just come back and may have missed changes. A broker that is not part of the
     * cluster is ignored.
     *
     * @param broker the broker as the messaging infrastructure names it (its URL)
     * @throws BrokerProvisioningException when the broker could not be reached
     */
    default void reprovisionOn(String broker, Map<String, String> secretsByDeviceId) {
        secretsByDeviceId.forEach(this::provision);
    }
}
