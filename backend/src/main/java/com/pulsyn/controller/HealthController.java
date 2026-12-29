package com.pulsyn.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final JdbcTemplate jdbc;

    public HealthController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public Map<String, Object> health() {
        String dbStatus = "UP";
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
        } catch (Exception ex) {
            dbStatus = "DOWN";
        }
        return Map.of(
                "service", "Pulsyn Backend",
                "tagline", "Every connection has a pulse.",
                "status", "UP".equals(dbStatus) ? "UP" : "DEGRADED",
                "database", dbStatus,
                "timestamp", Instant.now().toString()
        );
    }
}
