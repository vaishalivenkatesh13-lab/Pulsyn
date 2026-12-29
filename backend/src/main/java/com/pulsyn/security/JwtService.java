package com.pulsyn.security;

import com.pulsyn.config.PulsynProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey key;
    private final long expirationSeconds;

    public JwtService(PulsynProperties properties) {
        String raw = properties.getSecurity().getJwtSecret();
        byte[] keyBytes;
        try {
            keyBytes = Decoders.BASE64.decode(raw);
        } catch (Exception ex) {
            keyBytes = raw.getBytes(StandardCharsets.UTF_8);
        }
        if (keyBytes.length < 32) {
            byte[] padded = new byte[32];
            System.arraycopy(keyBytes, 0, padded, 0, keyBytes.length);
            keyBytes = padded;
        }
        this.key = Keys.hmacShaKeyFor(keyBytes);
        this.expirationSeconds = properties.getSecurity().getJwtExpirationMinutes() * 60L;
    }

    public String generateToken(UserPrincipal principal) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(principal.userId()))
                .claim("orgId", principal.organisationId())
                .claim("email", principal.email())
                .claim("name", principal.fullName())
                .claim("role", principal.role())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expirationSeconds)))
                .signWith(key)
                .compact();
    }

    public UserPrincipal parseToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        Long userId = Long.parseLong(claims.getSubject());
        Long orgId = claims.get("orgId", Number.class).longValue();
        String email = claims.get("email", String.class);
        String name = claims.get("name", String.class);
        String role = claims.get("role", String.class);
        return new UserPrincipal(userId, orgId, email, name, role);
    }

    public long getExpirationSeconds() {
        return expirationSeconds;
    }
}
