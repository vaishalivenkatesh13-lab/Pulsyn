package com.pulsyn.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class ProbeDtos {
    private ProbeDtos() {}

    public record ProbeEventItem(
            @NotBlank @Size(max = 80) String eventId,
            @NotNull Long targetId,
            @NotBlank @Pattern(regexp = "^(TCP|DNS|HTTP|ICMP)$") String probeType,
            @NotBlank @Pattern(regexp = "^(UP|DEGRADED|DOWN|TIMEOUT|ERROR|BLOCKED)$") String status,
            boolean success,
            @DecimalMin("0.0") BigDecimal latencyMs,
            @DecimalMin("0.0") BigDecimal dnsLatencyMs,
            @DecimalMin("0.0") BigDecimal tcpLatencyMs,
            Integer httpStatusCode,
            @DecimalMin("0.0") @DecimalMax("100.0") BigDecimal packetLossPct,
            @Size(max = 64) String resolvedIp,
            @Size(max = 64) String errorType,
            @Size(max = 500) String errorMessage,
            @NotNull Instant measuredAt
    ) {}

    public record ProbeBatchRequest(
            @NotEmpty @Size(max = 250) @Valid List<ProbeEventItem> results
    ) {}

    public record ProbeBatchResponse(
            int received,
            int accepted,
            int duplicatesSkipped,
            int rejected,
            List<String> rejectedReasons
    ) {}

    public record LiveProbeTriggerResponse(
            Long targetId,
            String probeType,
            String status,
            boolean success,
            BigDecimal latencyMs,
            Integer httpStatusCode,
            String resolvedIp,
            String errorType,
            String errorMessage,
            Instant measuredAt,
            String eventId
    ) {}
}
