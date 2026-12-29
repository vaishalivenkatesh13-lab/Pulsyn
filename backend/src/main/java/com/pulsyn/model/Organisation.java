package com.pulsyn.model;

import java.time.Instant;

public record Organisation(
        Long id,
        String name,
        String slug,
        String planTier,
        String timezone,
        int incidentFailureThreshold,
        int incidentRecoveryThreshold,
        int agentOfflineSeconds,
        boolean demoDataEnabled,
        Instant createdAt,
        Instant updatedAt
) {}
