package com.spottrack.platform.analytics.interfaces.rest.resources;

public record ROIProjectionResource(
        Long id,
        Long roiProjectionId,
        Double requestedDowntimeCost,
        Double requestedEarnings,
        Double roiIndex,
        String demandStatus,
        String equipmentId,
        String gymId,
        Double estimatedCost,
        Double paybackMonths,
        Double lowDemandThresholdHours
) {
    public ROIProjectionResource(Long id, Long roiProjectionId, Double requestedDowntimeCost,
                                 Double requestedEarnings, Double roiIndex, String demandStatus) {
        this(id, roiProjectionId, requestedDowntimeCost, requestedEarnings, roiIndex, demandStatus,
                null, null, null, null, null);
    }
}
