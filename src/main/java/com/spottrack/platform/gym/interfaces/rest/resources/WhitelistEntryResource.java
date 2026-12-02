package com.spottrack.platform.gym.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "DNI allowed to join a gym, with the client who signed up with it")
public record WhitelistEntryResource(
        @Schema(description = "Gym identifier") String gymId,
        @Schema(description = "Whitelisted DNI", example = "72345678") String dni,
        @Schema(description = "Name of the client who signed up with this DNI; null while nobody has")
        String fullName,
        @Schema(description = "Email of that client; null while nobody has signed up")
        String email,
        @Schema(description = "True once that client has joined this gym")
        boolean joined
) {
    public WhitelistEntryResource(String gymId, String dni) {
        this(gymId, dni, null, null, false);
    }
}
