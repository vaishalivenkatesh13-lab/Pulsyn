package com.pulsyn.model;

import java.time.Instant;

public record MonitoringAgent(
        Long id,
        Long organisationId,
        Long locationId,
        String locationName,
        String agentUid,
        String name,
        String apiKeyHash,
        String apiKeyPrefix,
        String hostname,
        String osInfo,
        String agentVersion,
        String status,
        Instant lastHeartbeatAt,
        String lastIp,
        int queuedEventsCount,
        int activeThreads,
        Instant createdAt,
        Instant updatedAt
) {}
