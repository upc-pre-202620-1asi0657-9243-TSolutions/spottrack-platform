package com.spottrack.platform.monitoring.application.commandServices;

import com.spottrack.platform.monitoring.domain.model.commands.ProvisionSimulatedSensorCommand;
import com.spottrack.platform.monitoring.domain.model.commands.UpdateGymSimulationCommand;
import com.spottrack.platform.monitoring.domain.model.valueobjects.GymSimulationStatus;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;

public interface GymSimulationCommandService {
    Result<GymSimulationStatus, ApplicationError> handle(UpdateGymSimulationCommand command);

    /** Success(false) when there was nothing to provision (gym not simulated, sensor paired...). */
    Result<Boolean, ApplicationError> handle(ProvisionSimulatedSensorCommand command);
}
