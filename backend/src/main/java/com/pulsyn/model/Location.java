package com.pulsyn.model;

import java.time.Instant;

public record Location(
        Long id,
        Long organisationId,
        String name,
        String code,
        String city,
        String country,
        String address,
        String ispName,
        String gatewayIp,
        Integer expectedBandwidthMbps,
        String status,
        Instant createdAt,
        Instant updatedAt
) {}
