package com.pulsyn.model;

import java.time.Instant;

public record IncidentEvidence(
        Long id,
        Long incidentId,
        Long organisationId,
        Long probeResultId,
        String evidenceType,
        String summary,
        String detailsJson,
        Instant observedAt,
        Instant createdAt
) {}
