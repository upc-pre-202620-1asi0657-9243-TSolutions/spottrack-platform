package com.spottrack.platform.monitoring.application.internal.simulation;

import com.spottrack.platform.monitoring.application.ports.BrokerCredentialProvisioner;
import com.spottrack.platform.monitoring.application.ports.SimulationSettings;
import com.spottrack.platform.monitoring.domain.model.aggregates.GymSimulationSetting;
import com.spottrack.platform.monitoring.domain.repositories.GymSimulationSettingRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.TreeMap;

/**
 * Heals the broker accounts of the simulated sensors after broker outages.
 * <p>
 * Provisioning only needs one broker to succeed, so a broker that was down (or came back with
 * lost state) can lack accounts created meanwhile, and the load balancer may route a simulated
 * device to it ("Not authorized"). The password of a simulated sensor is recomputed from
 * {@code simulation.api-token}, so its account can be re-created at any time:
 * <ul>
 *   <li>{@link #reconcile()} (periodic) creates, on every reachable broker, the accounts that are
 *   missing for the sensors of the gyms with simulated traffic on, without touching the ones that
 *   exist (which would disconnect the devices using them).</li>
 *   <li>{@link #reconcileBroker(String)} (when the backend reconnects to a broker) re-creates all
 *   of them on that broker, which also replaces a stale password it may have kept.</li>
 * </ul>
 * Sensors with a live QR pairing are left out (see {@link SimulatedSensorDirectory}): their secret
 * is only stored hashed, so a broker that missed one of them cannot be repaired from here; the
 * device has to be paired again (new QR) if it keeps being refused by that broker.
 */
@Component
public class SimulatedBrokerAccountReconciler {
    private final GymSimulationSettingRepository settingRepository;
    private final SimulatedSensorDirectory sensorDirectory;
    private final BrokerCredentialProvisioner brokerCredentialProvisioner;
    private final SimulationSettings simulationSettings;

    public SimulatedBrokerAccountReconciler(GymSimulationSettingRepository settingRepository,
                                            SimulatedSensorDirectory sensorDirectory,
                                            @Qualifier(BrokerCredentialProvisioner.BEAN_NAME)
                                            BrokerCredentialProvisioner brokerCredentialProvisioner,
                                            SimulationSettings simulationSettings) {
        this.settingRepository = settingRepository;
        this.sensorDirectory = sensorDirectory;
        this.brokerCredentialProvisioner = brokerCredentialProvisioner;
        this.simulationSettings = simulationSettings;
    }

    /**
     * @return how many simulated accounts were checked
     * @throws com.spottrack.platform.monitoring.application.ports.BrokerProvisioningException when no broker could be reached
     */
    public int reconcile() {
        var secrets = simulatedAccounts();
        if (!secrets.isEmpty()) brokerCredentialProvisioner.ensureProvisioned(secrets);
        return secrets.size();
    }

    /**
     * @param broker the broker the backend has just (re)connected to
     * @return how many simulated accounts were re-created on it
     * @throws com.spottrack.platform.monitoring.application.ports.BrokerProvisioningException when the broker could not be reached
     */
    public int reconcileBroker(String broker) {
        var secrets = simulatedAccounts();
        if (!secrets.isEmpty()) brokerCredentialProvisioner.reprovisionOn(broker, secrets);
        return secrets.size();
    }

    /** Password by device id of every simulatable sensor of the gyms with simulated traffic on. */
    private Map<String, String> simulatedAccounts() {
        if (!simulationSettings.isConfigured()) return Map.of();
        var gymIds = settingRepository.findAllEnabled().stream().map(GymSimulationSetting::getGymId).toList();
        if (gymIds.isEmpty()) return Map.of();
        var secrets = new TreeMap<String, String>();
        sensorDirectory.sensorsOf(gymIds).forEach(sensor -> {
            var deviceId = sensor.getMotionSensorId().uuid();
            secrets.put(deviceId, simulationSettings.devicePassword(deviceId));
        });
        return secrets;
    }
}
