package com.spottrack.platform.maintenance.application.commandServices;

import com.spottrack.platform.maintenance.domain.model.aggregates.SparePart;
import com.spottrack.platform.maintenance.domain.model.commands.AdjustSparePartStock;
import com.spottrack.platform.maintenance.domain.model.commands.ChangeSparePartMinimumLevel;
import com.spottrack.platform.maintenance.domain.model.commands.CreateSparePart;
import com.spottrack.platform.maintenance.domain.model.commands.RaiseLowStockAlert;
import com.spottrack.platform.maintenance.domain.model.commands.RegisterSparePartUsage;
import com.spottrack.platform.maintenance.domain.model.commands.RestockSparePart;
import com.spottrack.platform.maintenance.domain.model.entities.SparePartMovement;
import com.spottrack.platform.maintenance.domain.model.valueobjects.LowStockAlertOutcome;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;

public interface SparePartCommandService {

    Result<SparePart, ApplicationError> handle(CreateSparePart command);

    Result<SparePart, ApplicationError> handle(RestockSparePart command);

    Result<SparePart, ApplicationError> handle(AdjustSparePartStock command);

    Result<SparePart, ApplicationError> handle(ChangeSparePartMinimumLevel command);

    /** Deducts the units from the stock of the ticket's branch; the stock stays intact when it is rejected. */
    Result<SparePartMovement, ApplicationError> handle(RegisterSparePartUsage command);

    /**
     * Creates the restock alert of a part left at or below its minimum level and, only if the alert was created,
     * marks the part as alerted. A failure leaves the part unmarked so the next usage asks again. It runs in its own
     * transaction because it is called once the usage has already committed.
     */
    Result<LowStockAlertOutcome, ApplicationError> handle(RaiseLowStockAlert command);
}
