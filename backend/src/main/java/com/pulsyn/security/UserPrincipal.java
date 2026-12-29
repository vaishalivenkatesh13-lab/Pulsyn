package com.pulsyn.security;

public record UserPrincipal(
        Long userId,
        Long organisationId,
        String email,
        String fullName,
        String role
) {}
