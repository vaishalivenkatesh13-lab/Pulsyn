package com.pulsyn.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class AuthDtos {
    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank(message = "Organisation name is required")
            @Size(min = 2, max = 160)
            String organisationName,

            @NotBlank(message = "Full name is required")
            @Size(min = 2, max = 160)
            String fullName,

            @NotBlank(message = "Email is required")
            @Email(message = "Provide a valid email address")
            @Size(max = 190)
            String email,

            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 128, message = "Password must be at least 8 characters")
            String password,

            @Size(max = 64)
            String timezone
    ) {}

    public record LoginRequest(
            @NotBlank(message = "Email is required")
            @Email
            String email,

            @NotBlank(message = "Password is required")
            String password
    ) {}

    public record UserInfo(
            Long id,
            Long organisationId,
            String organisationName,
            String organisationSlug,
            String fullName,
            String email,
            String role,
            String timezone,
            Instant lastLoginAt
    ) {}

    public record AuthResponse(
            String token,
            String tokenType,
            long expiresInSeconds,
            UserInfo user
    ) {}

    public record UpdateSettingsRequest(
            @Size(min = 2, max = 160)
            String organisationName,
            @Size(max = 64)
            String timezone,
            Integer incidentFailureThreshold,
            Integer incidentRecoveryThreshold,
            Integer agentOfflineSeconds
    ) {}
}
