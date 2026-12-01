package com.spottrack.platform.maintenance.application.internal.eventhandlers;

import com.spottrack.platform.maintenance.application.commandServices.SparePartCommandService;
import com.spottrack.platform.maintenance.domain.model.commands.RaiseLowStockAlert;
import com.spottrack.platform.maintenance.interfaces.events.SparePartBelowMinimumIntegrationEvent;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SparePartLowStockAlertEventHandlerTest {

    private final SparePartCommandService service = mock(SparePartCommandService.class);
    private final SparePartLowStockAlertEventHandler handler = new SparePartLowStockAlertEventHandler(service);
    private final SparePartBelowMinimumIntegrationEvent event =
            new SparePartBelowMinimumIntegrationEvent("part-1", "gym-1", "branch-1", "Banda", 3, 3, "ticket-1", "eq-1");

    @Test
    void asksTheCommandServiceForTheAlertOfTheEvent() {
        handler.on(event);
        verify(service).handle(new RaiseLowStockAlert("part-1", "ticket-1", "eq-1"));
    }

    @Test
    void aFailureResultNeverPropagates() {
        when(service.handle(any(RaiseLowStockAlert.class)))
                .thenReturn(Result.failure(ApplicationError.unexpected("Low stock alert", "boom")));
        assertDoesNotThrow(() -> handler.on(event));
    }

    @Test
    void anExceptionNeverPropagatesSoTheCommittedUsageIsNotAffected() {
        when(service.handle(any(RaiseLowStockAlert.class))).thenThrow(new IllegalStateException("commit failed"));
        assertDoesNotThrow(() -> handler.on(event));
        verify(service).handle(eq(new RaiseLowStockAlert("part-1", "ticket-1", "eq-1")));
    }
}
