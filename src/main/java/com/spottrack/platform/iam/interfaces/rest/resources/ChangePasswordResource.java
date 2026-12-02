package com.spottrack.platform.iam.interfaces.rest.resources;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Resource for changing the authenticated user's password")
public record ChangePasswordResource(
        @Schema(description = "Current password", example = "OldP4ssword!")
        @NotBlank(message = "must not be blank")
        String currentPassword,

        @Schema(description = "New password to set (8 to 72 characters)", example = "N3wP4ssword!")
        @NotBlank(message = "must not be blank")
        @Size(min = 8, max = 72, message = "must be between 8 and 72 characters")
        String newPassword
) {
}
