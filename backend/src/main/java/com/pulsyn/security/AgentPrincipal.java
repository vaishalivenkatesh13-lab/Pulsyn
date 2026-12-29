package com.pulsyn.security;

public record AgentPrincipal(
        Long agentId,
        Long organisationId,
        Long locationId,
        String agentUid,
        String name
) {}
