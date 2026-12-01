package com.spottrack.platform.maintenance.domain.model.queries;

public record GetSparePartsByBranchQuery(String branchId) {
    public GetSparePartsByBranchQuery {
        if (branchId == null || branchId.isBlank()) {
            throw new IllegalArgumentException("branchId is required");
        }
    }
}
