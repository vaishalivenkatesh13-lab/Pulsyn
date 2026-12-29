package com.pulsyn.model;

import java.math.BigDecimal;
import java.time.Instant;

public record ProbeResult(
        Long id,
        String eventId,
        Long organisationId,
        Long locationId,
        String locationName,
        Long targetId,
        String targetName,
        String targetHost,
        Long agentId,
        String probeType,
        String status,
        boolean success,
        BigDecimal latencyMs,
        BigDecimal dnsLatencyMs,
        BigDecimal tcpLatencyMs,
        Integer httpStatusCode,
        BigDecimal packetLossPct,
        String resolvedIp,
        String errorType,
        String errorMessage,
        String source,
        Instant measuredAt,
        Instant receivedAt,
        boolean lateArrival
) {}
