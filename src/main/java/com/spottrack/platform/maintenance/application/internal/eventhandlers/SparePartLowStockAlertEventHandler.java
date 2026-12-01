package com.spottrack.platform.maintenance.application.internal.eventhandlers;

import com.spottrack.platform.maintenance.application.commandServices.SparePartCommandService;
import com.spottrack.platform.maintenance.domain.model.commands.RaiseLowStockAlert;
import com.spottrack.platform.maintenance.interfaces.events.SparePartBelowMinimumIntegrationEvent;
import com.spottrack.platform.shared.application.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Asks for the restock alert once the usage that left the stock at or below the minimum has committed, so an alert
 * never exists for a deduction that was rolled back. Nothing here can undo the usage: a failure is logged and the
 * part stays unmarked, so the next usage asks again.
 */
@Service
@Slf4j
public class SparePartLowStockAlertEventHandler {

    private final SparePartCommandService sparePartCommandService;

    public SparePartLowStockAlertEventHandler(SparePartCommandService sparePartCommandService) {
        this.sparePartCommandService = sparePartCommandService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(SparePartBelowMinimumIntegrationEvent event) {
        try {
            var result = sparePartCommandService.handle(
                    new RaiseLowStockAlert(event.sparePartId(), event.ticketId(), event.equipmentId()));
            if (result instanceof Result.Failure<?, ?> failure) {
                log.warn("Low stock alert for spare part {} is pending a retry: {}", event.sparePartId(), failure.error());
            }
        } catch (RuntimeException e) {
            log.error("Low stock alert for spare part {} failed and is pending a retry on the next usage. Reason: {}",
                    event.sparePartId(), e.toString(), e);
        }
    }
}
