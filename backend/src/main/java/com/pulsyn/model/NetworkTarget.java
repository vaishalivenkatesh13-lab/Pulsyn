package com.pulsyn.model;

import java.math.BigDecimal;
import java.time.Instant;

public record NetworkTarget(
        Long id,
        Long organisationId,
        Long locationId,
        String locationName,
        String name,
        String targetType,
        String host,
        Integer port,
        String urlPath,
        Integer expectedStatusCode,
        int intervalSeconds,
        int timeoutMs,
        int latencyThresholdMs,
        int failureThreshold,
        int recoveryThreshold,
        String executionMode,
        boolean enabled,
        boolean critical,
        int consecutiveFailures,
        int consecutiveSuccesses,
        String lastStatus,
        BigDecimal lastLatencyMs,
        Instant lastCheckedAt,
        String lastError,
        Instant createdAt,
        Instant updatedAt
) {}
