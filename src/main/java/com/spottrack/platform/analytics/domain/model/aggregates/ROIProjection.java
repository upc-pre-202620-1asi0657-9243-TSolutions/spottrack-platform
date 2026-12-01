package com.spottrack.platform.analytics.domain.model.aggregates;

import com.spottrack.platform.analytics.domain.model.events.*;
import com.spottrack.platform.analytics.domain.model.valueobjects.ROIProjectionId;
import com.spottrack.platform.shared.domain.model.aggregates.AbstractDomainAggregateRoot;
import lombok.Getter;
import lombok.Setter;

@Getter
public class ROIProjection extends AbstractDomainAggregateRoot<ROIProjection> {

    @Setter
    private Long id;

    private ROIProjectionId roiProjectionId;

    private Double requestedDowntimeCost;
    private Double requestedEarnings;
    private Double roiIndex;
    private String demandStatus;

    private String equipmentId;
    private String gymId;
    private Double estimatedCost;
    private Double paybackMonths;
    private Double lowDemandThresholdHours;

    public ROIProjection() {
    }

    public ROIProjection(ROIProjectionId roiProjectionId) {
        this.roiProjectionId = roiProjectionId;
        this.requestedDowntimeCost = 0.0;
        this.requestedEarnings = 0.0;
        this.roiIndex = 0.0;
        this.demandStatus = "NORMAL";
    }

    public ROIProjection(Long id, ROIProjectionId roiProjectionId, Double requestedDowntimeCost,
                          Double requestedEarnings, Double roiIndex, String demandStatus) {
        this(id, roiProjectionId, requestedDowntimeCost, requestedEarnings, roiIndex, demandStatus,
                null, null, null, null, null);
    }

    public ROIProjection(Long id, ROIProjectionId roiProjectionId, Double requestedDowntimeCost,
                          Double requestedEarnings, Double roiIndex, String demandStatus,
                          String equipmentId, String gymId, Double estimatedCost,
                          Double paybackMonths, Double lowDemandThresholdHours) {
        this.id = id;
        this.roiProjectionId = roiProjectionId;
        this.requestedDowntimeCost = requestedDowntimeCost;
        this.requestedEarnings = requestedEarnings;
        this.roiIndex = roiIndex;
        this.demandStatus = demandStatus;
        this.equipmentId = equipmentId;
        this.gymId = gymId;
        this.estimatedCost = estimatedCost;
        this.paybackMonths = paybackMonths;
        this.lowDemandThresholdHours = lowDemandThresholdHours;
    }

    public void updateDowntimeCost(Double cost) {
        this.requestedDowntimeCost = cost;
        this.registerDomainEvent(new RequestedDowntimeCostEvent(this.roiProjectionId, cost));
    }

    public void updateEarnings(Double earnings) {
        this.requestedEarnings = earnings;
        this.registerDomainEvent(new RequestedEarningsEvent(this.roiProjectionId, earnings));
    }

    public void generateROIProjection(Double roiIndex) {
        this.roiIndex = roiIndex;
        this.registerDomainEvent(new ROIProjectionGeneratedEvent(this.roiProjectionId, roiIndex));
    }

    public void configureInvestmentMetrics(String equipmentId, String gymId, Double estimatedCost,
                                         Double monthlyEarnings, Double paybackMonths, Double thresholdHours) {
        this.equipmentId = equipmentId;
        this.gymId = gymId;
        this.estimatedCost = estimatedCost;
        if (monthlyEarnings != null) {
            this.requestedEarnings = monthlyEarnings;
        }
        this.paybackMonths = paybackMonths;
        this.lowDemandThresholdHours = thresholdHours;
    }

    public void markAsLowDemand(String slotInfo) {
        this.demandStatus = "LOW";
        this.registerDomainEvent(new LowDemandSlotDetectedEvent(this.roiProjectionId, slotInfo));
    }

    public void evaluateLowDemand(Double usageHours, Double thresholdHours, String slotInfo) {
        this.lowDemandThresholdHours = thresholdHours;
        if (usageHours == null || thresholdHours == null || usageHours < thresholdHours) {
            markAsLowDemand(slotInfo);
        } else {
            this.demandStatus = "NORMAL";
        }
    }

    public void markAsHighDemand(String slotInfo) {
        this.demandStatus = "HIGH";
        this.registerDomainEvent(new HighDemandSlotDetectedEvent(this.roiProjectionId, slotInfo));
    }

    public void recommendEquipmentTransfer(String detail) {
        this.registerDomainEvent(new EquipmentTransferRecommendedEvent(this.roiProjectionId, detail));
    }
}
