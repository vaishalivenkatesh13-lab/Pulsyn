package com.pulsyn.model;

import java.time.Instant;

public record UserAccount(
        Long id,
        Long organisationId,
        String email,
        String fullName,
        String passwordHash,
        String role,
        boolean active,
        Instant lastLoginAt,
        Instant createdAt,
        Instant updatedAt
) {}
