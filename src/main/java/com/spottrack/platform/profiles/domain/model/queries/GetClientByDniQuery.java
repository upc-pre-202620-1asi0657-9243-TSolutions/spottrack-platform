package com.spottrack.platform.profiles.domain.model.queries;

public record GetClientByDniQuery(String dni) {
    public GetClientByDniQuery {
        if (dni == null || dni.isBlank()) {
            throw new IllegalArgumentException("DNI is required");
        }
    }
}
