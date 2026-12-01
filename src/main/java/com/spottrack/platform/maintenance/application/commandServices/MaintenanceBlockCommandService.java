package com.spottrack.platform.maintenance.application.commandServices;

import com.spottrack.platform.maintenance.domain.model.aggregates.MaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.commands.CancelMaintenanceBlock;
import com.spottrack.platform.maintenance.domain.model.commands.ScheduleMaintenanceBlock;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;

public interface MaintenanceBlockCommandService {

    Result<MaintenanceBlock, BlockScheduleFailure> handle(ScheduleMaintenanceBlock command);

    Result<MaintenanceBlock, ApplicationError> handle(CancelMaintenanceBlock command);
}
