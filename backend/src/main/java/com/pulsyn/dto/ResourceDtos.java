package com.pulsyn.dto;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;

public final class ResourceDtos {
    private ResourceDtos() {}

    public record LocationRequest(
            @NotBlank @Size(min = 2, max = 160) String name,
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9_-]{2,40}$", message = "Code must be 2-40 alphanumeric, dash or underscore characters") String code,
            @Size(max = 100) String city,
            @Size(max = 100) String country,
            @Size(max = 255) String address,
            @Size(max = 120) String ispName,
            @Size(max = 64) String gatewayIp,
            @Min(1) @Max(1000000) Integer expectedBandwidthMbps
    ) {}

    public record TargetRequest(
            @NotNull Long locationId,
            @NotBlank @Size(min = 2, max = 160) String name,
            @NotBlank @Pattern(regexp = "^(TCP|DNS|HTTP|ICMP)$", message = "targetType must be TCP, DNS, HTTP, or ICMP") String targetType,
            @NotBlank @Size(min = 1, max = 255) String host,
            @Min(1) @Max(65535) Integer port,
            @Size(max = 512) String urlPath,
            @Min(100) @Max(599) Integer expectedStatusCode,
            @Min(10) @Max(3600) Integer intervalSeconds,
            @Min(500) @Max(30000) Integer timeoutMs,
            @Min(10) @Max(30000) Integer latencyThresholdMs,
            @Min(1) @Max(20) Integer failureThreshold,
            @Min(1) @Max(20) Integer recoveryThreshold,
            @Pattern(regexp = "^(AGENT|CLOUD)$", message = "executionMode must be AGENT or CLOUD") String executionMode,
            Boolean enabled,
            Boolean critical
    ) {}

    public record AgentRegisterRequest(
            @NotNull Long locationId,
            @NotBlank @Size(min = 2, max = 160) String name,
            @Size(max = 255) String hostname,
            @Size(max = 160) String osInfo,
            @Size(max = 40) String agentVersion
    ) {}

    public record AgentRegisterResponse(
            Long id,
            String agentUid,
            String name,
            Long locationId,
            String apiKey,
            String apiKeyPrefix,
            String status,
            String message,
            Instant createdAt
    ) {}

    public record AgentHeartbeatRequest(
            @Size(max = 255) String hostname,
            @Size(max = 160) String osInfo,
            @Size(max = 40) String agentVersion,
            @Min(0) Integer queuedEventsCount,
            @Min(0) Integer activeThreads
    ) {}

    public record PageResponse<T>(
            List<T> items,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {}
}
