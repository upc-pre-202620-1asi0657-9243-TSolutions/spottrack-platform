package com.spottrack.platform.analytics.application.internal.commandservices;

import com.spottrack.platform.analytics.domain.model.aggregates.ROIProjection;
import com.spottrack.platform.analytics.domain.model.commands.DetectLowDemandSlotCommand;
import com.spottrack.platform.analytics.domain.model.commands.RequestRoiCommand;
import com.spottrack.platform.analytics.domain.model.valueobjects.ROIProjectionId;
import com.spottrack.platform.analytics.domain.repositories.ROIProjectionRepository;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ROIProjectionCommandServiceImplTest {

    private ROIProjectionRepository repository;
    private ROIProjectionCommandServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(ROIProjectionRepository.class);
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        service = new ROIProjectionCommandServiceImpl(repository, 130.0);
    }

    @Test
    void handleRequestRoiCalculatesPaybackAndRoiFromInvestmentMetrics() {
        var command = new RequestRoiCommand(null, "eq-1", "gym-1", 5000.0, 100.0, 25.0);

        var saved = service.handle(command).orElseThrow();

        assertEquals("eq-1", saved.getEquipmentId());
        assertEquals("gym-1", saved.getGymId());
        assertEquals(5000.0, saved.getEstimatedCost());
        assertEquals(2500.0, saved.getRequestedEarnings());
        assertEquals(2.0, saved.getPaybackMonths());
        assertEquals(300.0, saved.getRoiIndex());
        assertEquals(130.0, saved.getLowDemandThresholdHours());
    }

    @Test
    void detectLowDemandMarksLowWhenUsageHoursIsBelowConfiguredThreshold() {
        var existing = new ROIProjection(1L, new ROIProjectionId(10L), 0.0, 0.0, 0.0, "NORMAL");
        when(repository.findById(1L)).thenReturn(Optional.of(existing));

        var result = service.handle(1L, new DetectLowDemandSlotCommand("10:00-14:00", 4, 85.0));

        var success = assertInstanceOf(Result.Success.class, result);
        var updated = (ROIProjection) success.value();
        assertEquals("LOW", updated.getDemandStatus());
        assertEquals(130.0, updated.getLowDemandThresholdHours());
    }

    @Test
    void detectLowDemandKeepsNormalWhenUsageHoursMeetsThreshold() {
        var existing = new ROIProjection(2L, new ROIProjectionId(20L), 0.0, 0.0, 0.0, "LOW");
        when(repository.findById(2L)).thenReturn(Optional.of(existing));

        var result = service.handle(2L, new DetectLowDemandSlotCommand("18:00-21:00", 25, 145.0));

        var success = assertInstanceOf(Result.Success.class, result);
        var updated = (ROIProjection) success.value();
        assertEquals("NORMAL", updated.getDemandStatus());
    }

    @Test
    void detectLowDemandReturnsNotFoundWhenProjectionDoesNotExist() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        var result = service.handle(99L, new DetectLowDemandSlotCommand("09:00-12:00", 2, 10.0));

        var failure = assertInstanceOf(Result.Failure.class, result);
        var error = (ApplicationError) failure.error();
        assertTrue(error.message().contains("99"));
    }
}
