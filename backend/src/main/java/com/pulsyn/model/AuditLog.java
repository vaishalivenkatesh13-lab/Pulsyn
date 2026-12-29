package com.pulsyn.model;

import java.time.Instant;

public record AuditLog(
        Long id,
        Long organisationId,
        Long actorUserId,
        String actorType,
        String actorLabel,
        String action,
        String resourceType,
        String resourceId,
        String ipAddress,
        String detailsJson,
        Instant createdAt
) {}
