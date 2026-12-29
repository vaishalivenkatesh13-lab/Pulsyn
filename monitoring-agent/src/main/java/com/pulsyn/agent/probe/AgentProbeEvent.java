package com.pulsyn.agent.probe;

import java.math.BigDecimal;
import java.time.Instant;

public record AgentProbeEvent(
        String eventId,
        Long targetId,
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
        Instant measuredAt
) {}
