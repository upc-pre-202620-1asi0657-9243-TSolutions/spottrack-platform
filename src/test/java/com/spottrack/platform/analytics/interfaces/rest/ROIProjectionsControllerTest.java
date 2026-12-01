package com.spottrack.platform.analytics.interfaces.rest;

import com.spottrack.platform.analytics.application.commandservices.ROIProjectionCommandService;
import com.spottrack.platform.analytics.application.queryservices.ROIProjectionQueryService;
import com.spottrack.platform.analytics.domain.model.aggregates.ROIProjection;
import com.spottrack.platform.analytics.domain.model.queries.GetAllROIProjectionsQuery;
import com.spottrack.platform.analytics.domain.model.queries.GetROIProjectionsByEquipmentIdQuery;
import com.spottrack.platform.analytics.domain.model.valueobjects.ROIProjectionId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ROIProjectionsControllerTest {

    private ROIProjectionCommandService commandService;
    private ROIProjectionQueryService queryService;
    private ROIProjectionsController controller;

    @BeforeEach
    void setUp() {
        commandService = mock(ROIProjectionCommandService.class);
        queryService = mock(ROIProjectionQueryService.class);
        controller = new ROIProjectionsController(commandService, queryService, 130.0);
    }

    @Test
    void getThresholdsReturnsConfiguredBackendHours() {
        var thresholds = controller.getThresholds();
        assertEquals(130.0, thresholds.get("lowDemandThresholdHours"));
    }

    @Test
    void getAllROIProjectionsFiltersByEquipmentIdWhenProvided() {
        var projection = new ROIProjection(1L, new ROIProjectionId(100L), 10.0, 2000.0, 40.0, "LOW",
                "eq-123", "gym-1", 4000.0, 2.0, 130.0);
        when(queryService.handle(new GetROIProjectionsByEquipmentIdQuery("eq-123")))
                .thenReturn(List.of(projection));

        var result = controller.getAllROIProjections("eq-123");

        assertEquals(1, result.size());
        assertEquals("eq-123", result.getFirst().equipmentId());
        assertEquals(130.0, result.getFirst().lowDemandThresholdHours());
        assertEquals(2.0, result.getFirst().paybackMonths());
        verify(queryService).handle(new GetROIProjectionsByEquipmentIdQuery("eq-123"));
    }

    @Test
    void getAllROIProjectionsReturnsAllWhenNoFilterIsGiven() {
        var projection = new ROIProjection(2L, new ROIProjectionId(200L), 0.0, 500.0, 15.0, "NORMAL");
        when(queryService.handle(new GetAllROIProjectionsQuery())).thenReturn(List.of(projection));

        var result = controller.getAllROIProjections(null);

        assertEquals(1, result.size());
        assertEquals(130.0, result.getFirst().lowDemandThresholdHours());
        verify(queryService).handle(new GetAllROIProjectionsQuery());
    }
}
