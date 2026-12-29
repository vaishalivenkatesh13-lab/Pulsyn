package com.pulsyn.networking;

import java.math.BigDecimal;
import java.time.Instant;

public record ProbeMeasurement(
        String probeType,
        String status, // UP | DEGRADED | DOWN | TIMEOUT | ERROR | BLOCKED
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
