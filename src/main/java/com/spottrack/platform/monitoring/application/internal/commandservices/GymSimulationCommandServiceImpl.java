package com.spottrack.platform.monitoring.application.internal.commandservices;

import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.monitoring.application.commandServices.GymSimulationCommandService;
import com.spottrack.platform.monitoring.application.internal.simulation.SimulatedSensorDirectory;
import com.spottrack.platform.monitoring.application.ports.BrokerCredentialProvisioner;
import com.spottrack.platform.monitoring.application.ports.BrokerProvisioningException;
import com.spottrack.platform.monitoring.application.ports.SimulationSettings;
import com.spottrack.platform.monitoring.domain.model.aggregates.GymSimulationSetting;
import com.spottrack.platform.monitoring.domain.model.commands.ProvisionSimulatedSensorCommand;
import com.spottrack.platform.monitoring.domain.model.commands.UpdateGymSimulationCommand;
import com.spottrack.platform.monitoring.domain.model.valueobjects.GymSimulationStatus;
import com.spottrack.platform.monitoring.domain.repositories.GymSimulationSettingRepository;
import com.spottrack.platform.monitoring.domain.repositories.MotionSensorRepository;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Turning simulated traffic on creates the broker account of every simulatable sensor of the gym
 * (password derived from simulation.api-token, see SimulationSettings); turning it off removes them.
 * Broker calls happen outside any database transaction.
 * <p>
 * Enabling works while at least one broker is up: each account only has to reach one broker, and
 * {@code SimulatedBrokerAccountReconciler} fills in the brokers (and the sensors) that were missed.
 * It only fails when no account could be created at all.
 */
@Service
public class GymSimulationCommandServiceImpl implements GymSimulationCommandService {
    private static final Logger log = LoggerFactory.getLogger(GymSimulationCommandServiceImpl.class);

    private final GymSimulationSettingRepository settingRepository;
    private final MotionSensorRepository motionSensorRepository;
    private final SimulatedSensorDirectory sensorDirectory;
    private final BrokerCredentialProvisioner brokerCredentialProvisioner;
    private final SimulationSettings simulationSettings;
    private final GymContextFacade gymContextFacade;

    public GymSimulationCommandServiceImpl(GymSimulationSettingRepository settingRepository,
                                           MotionSensorRepository motionSensorRepository,
                                           SimulatedSensorDirectory sensorDirectory,
                                           @Qualifier(BrokerCredentialProvisioner.BEAN_NAME)
                                           BrokerCredentialProvisioner brokerCredentialProvisioner,
                                           SimulationSettings simulationSettings,
                                           GymContextFacade gymContextFacade) {
        this.settingRepository = settingRepository;
        this.motionSensorRepository = motionSensorRepository;
        this.sensorDirectory = sensorDirectory;
        this.brokerCredentialProvisioner = brokerCredentialProvisioner;
        this.simulationSettings = simulationSettings;
        this.gymContextFacade = gymContextFacade;
    }

    @Override
    public Result<GymSimulationStatus, ApplicationError> handle(UpdateGymSimulationCommand command) {
        if (command.gymId() == null || command.gymId().isBlank()) {
            return Result.failure(ApplicationError.validationError("gymId", "gymId is required"));
        }
        if (command.enabled() && !simulationSettings.isConfigured()) {
            return Result.failure(ApplicationError.businessRuleViolation(
                    "Simulated traffic is configured", "simulation.api-token is not configured"));
        }
        try {
            var setting = settingRepository.findByGymId(command.gymId())
                    .orElseGet(() -> GymSimulationSetting.disabledFor(command.gymId()));
            var deviceIds = sensorDirectory.sensorsOf(List.of(command.gymId())).stream()
                    .map(sensor -> sensor.getMotionSensorId().uuid())
                    .toList();
            if (command.enabled()) {
                var failure = provisionAll(deviceIds);
                if (failure != null) return Result.failure(failure);
                setting.enable();
                settingRepository.save(setting);
            } else {
                // Saved first so the simulator feed stops listing the gym even if a revoke fails.
                setting.disable();
                settingRepository.save(setting);
                var failure = revokeAll(deviceIds);
                if (failure != null) return Result.failure(failure);
            }
            log.info("Simulated traffic {} for gym {} ({} sensors)",
                    command.enabled() ? "enabled" : "disabled", command.gymId(), deviceIds.size());
            return Result.success(new GymSimulationStatus(command.gymId(), setting.isEnabled(), deviceIds.size()));
        } catch (IllegalArgumentException e) {
            return Result.failure(ApplicationError.validationError("gymSimulation", e.getMessage()));
        } catch (Exception e) {
            return Result.failure(ApplicationError.unexpected("Gym simulation", e.getMessage()));
        }
    }

    @Override
    public Result<Boolean, ApplicationError> handle(ProvisionSimulatedSensorCommand command) {
        if (!simulationSettings.isConfigured()) return Result.success(false);
        try {
            var sensor = motionSensorRepository.findByMotionSensorId(command.motionSensorId());
            if (sensor.isEmpty()) {
                return Result.failure(ApplicationError.notFound("MotionSensor", command.motionSensorId().uuid()));
            }
            var gymId = gymContextFacade.resolveGymIdForEquipment(sensor.get().getEquipmentId().uuid());
            var simulated = gymId.flatMap(settingRepository::findByGymId).map(GymSimulationSetting::isEnabled).orElse(false);
            if (!simulated || !sensorDirectory.isSimulatable(sensor.get())) return Result.success(false);
            var deviceId = command.motionSensorId().uuid();
            brokerCredentialProvisioner.provision(deviceId, simulationSettings.devicePassword(deviceId));
            log.info("Provisioned the simulated broker account of device_id={} in gym {}", deviceId, gymId.get());
            return Result.success(true);
        } catch (BrokerProvisioningException e) {
            log.warn("Could not provision the simulated broker account of device_id={} (the reconciliation will retry): {}",
                    command.motionSensorId().uuid(), e.getMessage());
            return Result.failure(ApplicationError.unexpected("Broker credential provisioning", e.getMessage()));
        } catch (Exception e) {
            return Result.failure(ApplicationError.unexpected("Gym simulation", e.getMessage()));
        }
    }

    /**
     * Best effort: a device whose account reached no broker is left to the reconciliation once the
     * gym is enabled. Fails (and enables nothing) only when no device got its account.
     */
    private ApplicationError provisionAll(List<String> deviceIds) {
        var failed = new ArrayList<String>();
        String lastError = null;
        for (var deviceId : deviceIds) {
            try {
                brokerCredentialProvisioner.provision(deviceId, simulationSettings.devicePassword(deviceId));
            } catch (BrokerProvisioningException e) {
                log.warn("Could not provision the simulated broker account of device_id={}: {}", deviceId, e.getMessage());
                failed.add(deviceId);
                lastError = e.getMessage();
            }
        }
        if (!deviceIds.isEmpty() && failed.size() == deviceIds.size()) {
            return ApplicationError.unexpected("Broker credential provisioning", lastError);
        }
        if (!failed.isEmpty()) {
            log.warn("{} of {} simulated broker accounts not provisioned yet; the reconciliation will retry {}",
                    failed.size(), deviceIds.size(), failed);
        }
        return null;
    }

    /** Tries every device; revoke is idempotent, so disabling again retries the ones that failed. */
    private ApplicationError revokeAll(List<String> deviceIds) {
        var failed = 0;
        for (var deviceId : deviceIds) {
            if (!revokeQuietly(deviceId)) failed++;
        }
        return failed == 0 ? null : ApplicationError.unexpected("Broker credential revocation",
                "%d of %d simulated accounts could not be removed; disable again to retry".formatted(failed, deviceIds.size()));
    }

    private boolean revokeQuietly(String deviceId) {
        try {
            brokerCredentialProvisioner.revoke(deviceId);
            return true;
        } catch (BrokerProvisioningException e) {
            log.warn("Could not revoke the simulated broker account of device_id={}: {}", deviceId, e.getMessage());
            return false;
        }
    }
}
