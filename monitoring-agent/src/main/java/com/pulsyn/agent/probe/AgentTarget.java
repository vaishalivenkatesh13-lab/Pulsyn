package com.pulsyn.agent.probe;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AgentTarget(
        Long id,
        Long locationId,
        String name,
        String targetType,
        String host,
        Integer port,
        String urlPath,
        Integer expectedStatusCode,
        int intervalSeconds,
        int timeoutMs,
        int latencyThresholdMs,
        String executionMode,
        boolean enabled
) {}
