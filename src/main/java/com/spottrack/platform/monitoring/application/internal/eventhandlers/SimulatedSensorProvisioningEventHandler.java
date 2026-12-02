package com.spottrack.platform.monitoring.application.internal.eventhandlers;

import com.spottrack.platform.monitoring.application.commandServices.GymSimulationCommandService;
import com.spottrack.platform.monitoring.domain.model.commands.ProvisionSimulatedSensorCommand;
import com.spottrack.platform.monitoring.domain.model.events.MotionSensorRegisteredEvent;
import com.spottrack.platform.shared.application.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * A sensor registered in a gym that already has simulated traffic on gets its broker account
 * right away, so the simulator can connect it on its next feed poll. Runs after the commit:
 * the registration never fails because of the brokers.
 */
@Service
@Slf4j
public class SimulatedSensorProvisioningEventHandler {
    private final GymSimulationCommandService gymSimulationCommandService;

    public SimulatedSensorProvisioningEventHandler(GymSimulationCommandService gymSimulationCommandService) {
        this.gymSimulationCommandService = gymSimulationCommandService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(MotionSensorRegisteredEvent event) {
        var result = gymSimulationCommandService.handle(new ProvisionSimulatedSensorCommand(event.motionSensorId()));
        if (result instanceof Result.Failure<?, ?> failure) {
            log.warn("Simulated broker account of new sensor {} not provisioned: {}",
                    event.motionSensorId().uuid(), failure.error());
        }
    }
}
