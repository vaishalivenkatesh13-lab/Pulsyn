package com.pulsyn.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PulsynIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectMapper mapper;

    @BeforeAll
    void initSchema() {
        // H2 MySQL-compatible schema bootstrap matching V1__init_schema.sql
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS organisations (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    name VARCHAR(160) NOT NULL,
                    slug VARCHAR(100) NOT NULL UNIQUE,
                    plan_tier VARCHAR(32) NOT NULL DEFAULT 'STARTER',
                    timezone VARCHAR(64) NOT NULL DEFAULT 'UTC',
                    incident_failure_threshold INT NOT NULL DEFAULT 3,
                    incident_recovery_threshold INT NOT NULL DEFAULT 2,
                    agent_offline_seconds INT NOT NULL DEFAULT 90,
                    demo_data_enabled TINYINT(1) NOT NULL DEFAULT 0,
                    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS users (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    organisation_id BIGINT NOT NULL,
                    email VARCHAR(190) NOT NULL UNIQUE,
                    full_name VARCHAR(160) NOT NULL,
                    password_hash VARCHAR(255) NOT NULL,
                    role VARCHAR(32) NOT NULL DEFAULT 'ADMIN',
                    active TINYINT(1) NOT NULL DEFAULT 1,
                    last_login_at TIMESTAMP(3) NULL,
                    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    FOREIGN KEY (organisation_id) REFERENCES organisations(id) ON DELETE CASCADE
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS locations (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    organisation_id BIGINT NOT NULL,
                    name VARCHAR(160) NOT NULL,
                    code VARCHAR(40) NOT NULL,
                    city VARCHAR(100) NULL,
                    country VARCHAR(100) NULL,
                    address VARCHAR(255) NULL,
                    isp_name VARCHAR(120) NULL,
                    gateway_ip VARCHAR(64) NULL,
                    expected_bandwidth_mbps INT NULL,
                    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
                    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    UNIQUE (organisation_id, code),
                    FOREIGN KEY (organisation_id) REFERENCES organisations(id) ON DELETE CASCADE
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS monitoring_agents (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    organisation_id BIGINT NOT NULL,
                    location_id BIGINT NOT NULL,
                    agent_uid VARCHAR(64) NOT NULL UNIQUE,
                    name VARCHAR(160) NOT NULL,
                    api_key_hash VARCHAR(255) NOT NULL,
                    api_key_prefix VARCHAR(24) NOT NULL UNIQUE,
                    hostname VARCHAR(255) NULL,
                    os_info VARCHAR(160) NULL,
                    agent_version VARCHAR(40) NULL,
                    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
                    last_heartbeat_at TIMESTAMP(3) NULL,
                    last_ip VARCHAR(64) NULL,
                    queued_events_count INT NOT NULL DEFAULT 0,
                    active_threads INT NOT NULL DEFAULT 0,
                    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    FOREIGN KEY (organisation_id) REFERENCES organisations(id) ON DELETE CASCADE,
                    FOREIGN KEY (location_id) REFERENCES locations(id) ON DELETE CASCADE
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS network_targets (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    organisation_id BIGINT NOT NULL,
                    location_id BIGINT NOT NULL,
                    name VARCHAR(160) NOT NULL,
                    target_type VARCHAR(24) NOT NULL,
                    host VARCHAR(255) NOT NULL,
                    port INT NULL,
                    url_path VARCHAR(512) NULL,
                    expected_status_code INT NULL DEFAULT 200,
                    interval_seconds INT NOT NULL DEFAULT 30,
                    timeout_ms INT NOT NULL DEFAULT 5000,
                    latency_threshold_ms INT NOT NULL DEFAULT 300,
                    failure_threshold INT NOT NULL DEFAULT 3,
                    recovery_threshold INT NOT NULL DEFAULT 2,
                    execution_mode VARCHAR(24) NOT NULL DEFAULT 'AGENT',
                    enabled TINYINT(1) NOT NULL DEFAULT 1,
                    is_critical TINYINT(1) NOT NULL DEFAULT 0,
                    consecutive_failures INT NOT NULL DEFAULT 0,
                    consecutive_successes INT NOT NULL DEFAULT 0,
                    last_status VARCHAR(24) NOT NULL DEFAULT 'UNKNOWN',
                    last_latency_ms DECIMAL(10,2) NULL,
                    last_checked_at TIMESTAMP(3) NULL,
                    last_error VARCHAR(500) NULL,
                    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    FOREIGN KEY (organisation_id) REFERENCES organisations(id) ON DELETE CASCADE,
                    FOREIGN KEY (location_id) REFERENCES locations(id) ON DELETE CASCADE
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS probe_results (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    event_id VARCHAR(80) NOT NULL UNIQUE,
                    organisation_id BIGINT NOT NULL,
                    location_id BIGINT NOT NULL,
                    target_id BIGINT NOT NULL,
                    agent_id BIGINT NULL,
                    probe_type VARCHAR(24) NOT NULL,
                    status VARCHAR(24) NOT NULL,
                    success TINYINT(1) NOT NULL,
                    latency_ms DECIMAL(10,2) NULL,
                    dns_latency_ms DECIMAL(10,2) NULL,
                    tcp_latency_ms DECIMAL(10,2) NULL,
                    http_status_code INT NULL,
                    packet_loss_pct DECIMAL(5,2) NULL,
                    resolved_ip VARCHAR(64) NULL,
                    error_type VARCHAR(64) NULL,
                    error_message VARCHAR(500) NULL,
                    source VARCHAR(24) NOT NULL DEFAULT 'AGENT',
                    measured_at TIMESTAMP(3) NOT NULL,
                    received_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    is_late_arrival TINYINT(1) NOT NULL DEFAULT 0
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS incidents (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    incident_code VARCHAR(40) NOT NULL UNIQUE,
                    organisation_id BIGINT NOT NULL,
                    location_id BIGINT NOT NULL,
                    target_id BIGINT NULL,
                    agent_id BIGINT NULL,
                    incident_type VARCHAR(48) NOT NULL,
                    status VARCHAR(24) NOT NULL DEFAULT 'OPEN',
                    severity VARCHAR(24) NOT NULL DEFAULT 'HIGH',
                    title VARCHAR(220) NOT NULL,
                    classification VARCHAR(64) NOT NULL,
                    observed_fact TEXT NOT NULL,
                    diagnostic_interpretation TEXT NOT NULL,
                    possible_cause TEXT NOT NULL,
                    confidence_level VARCHAR(24) NOT NULL DEFAULT 'MEDIUM',
                    uncertainty_note TEXT NULL,
                    started_at TIMESTAMP(3) NOT NULL,
                    resolved_at TIMESTAMP(3) NULL,
                    acknowledged_at TIMESTAMP(3) NULL,
                    acknowledged_by_user_id BIGINT NULL,
                    duration_seconds BIGINT NULL,
                    failed_probe_count INT NOT NULL DEFAULT 0,
                    peak_latency_ms DECIMAL(10,2) NULL,
                    avg_packet_loss_pct DECIMAL(5,2) NULL,
                    is_demo TINYINT(1) NOT NULL DEFAULT 0,
                    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS incident_evidence (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    incident_id BIGINT NOT NULL,
                    organisation_id BIGINT NOT NULL,
                    probe_result_id BIGINT NULL,
                    evidence_type VARCHAR(48) NOT NULL,
                    summary VARCHAR(500) NOT NULL,
                    details_json TEXT NULL,
                    observed_at TIMESTAMP(3) NOT NULL,
                    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                )""");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS audit_logs (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    organisation_id BIGINT NOT NULL,
                    actor_user_id BIGINT NULL,
                    actor_type VARCHAR(32) NOT NULL,
                    actor_label VARCHAR(160) NOT NULL,
                    action VARCHAR(80) NOT NULL,
                    resource_type VARCHAR(64) NOT NULL,
                    resource_id VARCHAR(64) NULL,
                    ip_address VARCHAR(64) NULL,
                    details_json TEXT NULL,
                    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                )""");
    }

    @Test
    void fullEndToEndIncidentLifecycleDuplicatePreventionAndTenantIsolation() throws Exception {
        // 1. Unauthorized access rejected
        mockMvc.perform(get("/api/dashboard/summary")).andExpect(status().isUnauthorized());

        // 2. Register Org A
        String regRes = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "organisationName", "Apex Hospital",
                                "fullName", "Dr. Maya Patel",
                                "email", "maya@apexhospital.test",
                                "password", "StrongPass!2026"
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String tokenA = mapper.readTree(regRes).get("token").asText();

        // 3. Create location
        String locRes = mockMvc.perform(post("/api/locations")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "name", "Main Campus",
                                "code", "MAIN-01",
                                "city", "Bengaluru",
                                "ispName", "Airtel Fiber",
                                "gatewayIp", "192.168.10.1"
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long locId = mapper.readTree(locRes).get("id").asLong();

        // 4. Reject SSRF private target in CLOUD mode
        mockMvc.perform(post("/api/targets")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "locationId", locId,
                                "name", "Metadata Probe",
                                "targetType", "HTTP",
                                "host", "169.254.169.254",
                                "executionMode", "CLOUD"
                        ))))
                .andExpect(status().isForbidden());

        // 5. Create legitimate AGENT target
        String tgtRes = mockMvc.perform(post("/api/targets")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "locationId", locId,
                                "name", "Primary DNS",
                                "targetType", "DNS",
                                "host", "portal.apexhospital.test",
                                "failureThreshold", 3,
                                "recoveryThreshold", 2,
                                "executionMode", "AGENT",
                                "critical", true
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long targetId = mapper.readTree(tgtRes).get("id").asLong();

        // 6. Register Monitoring Agent & obtain API key
        String agtRes = mockMvc.perform(post("/api/agents/register")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "locationId", locId,
                                "name", "Campus-Agent-1",
                                "hostname", "netmon-01"
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String agentKey = mapper.readTree(agtRes).get("apiKey").asText();
        assertThat(agentKey).startsWith("pls_");

        // 7. Agent heartbeat succeeds
        mockMvc.perform(post("/api/agents/heartbeat")
                        .header("X-Agent-Key", agentKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "hostname", "netmon-01",
                                "agentVersion", "1.0.0",
                                "queuedEventsCount", 0,
                                "activeThreads", 2
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ONLINE"));

        // 8. Submit 3 consecutive failures + duplicate event ID
        Instant base = Instant.now().minusSeconds(60);
        List<Map<String, Object>> batch = List.of(
                Map.of("eventId", "evt-fail-1", "targetId", targetId, "probeType", "DNS", "status", "DOWN", "success", false, "errorType", "DNS_RESOLUTION_FAILURE", "errorMessage", "NXDOMAIN", "measuredAt", base.toString()),
                Map.of("eventId", "evt-fail-2", "targetId", targetId, "probeType", "DNS", "status", "DOWN", "success", false, "errorType", "DNS_RESOLUTION_FAILURE", "errorMessage", "NXDOMAIN", "measuredAt", base.plusSeconds(10).toString()),
                Map.of("eventId", "evt-fail-3", "targetId", targetId, "probeType", "DNS", "status", "DOWN", "success", false, "errorType", "DNS_RESOLUTION_FAILURE", "errorMessage", "NXDOMAIN", "measuredAt", base.plusSeconds(20).toString()),
                Map.of("eventId", "evt-fail-3", "targetId", targetId, "probeType", "DNS", "status", "DOWN", "success", false, "errorType", "DNS_RESOLUTION_FAILURE", "errorMessage", "NXDOMAIN", "measuredAt", base.plusSeconds(20).toString())
        );

        String ingestRes = mockMvc.perform(post("/api/agent/probe-results")
                        .header("X-Agent-Key", agentKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("results", batch))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode ingestJson = mapper.readTree(ingestRes);
        assertThat(ingestJson.get("accepted").asInt()).isEqualTo(3);
        assertThat(ingestJson.get("duplicatesSkipped").asInt()).isEqualTo(1);

        // 9. Verify exactly 1 OPEN incident exists with DNS classification
        String incList = mockMvc.perform(get("/api/incidents")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode items = mapper.readTree(incList).get("items");
        assertThat(items.size()).isEqualTo(1);
        long incidentId = items.get(0).get("id").asLong();
        assertThat(items.get(0).get("status").asText()).isEqualTo("OPEN");
        assertThat(items.get(0).get("classification").asText()).isEqualTo("DNS_RESOLUTION_FAILURE");

        // 10. Acknowledge incident
        mockMvc.perform(post("/api/incidents/" + incidentId + "/acknowledge")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("note", "Investigating local DNS forwarder"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));

        // 11. Two consecutive healthy recovery checks resolve the incident
        List<Map<String, Object>> recovery = List.of(
                Map.of("eventId", "evt-ok-1", "targetId", targetId, "probeType", "DNS", "status", "UP", "success", true, "latencyMs", 19.4, "resolvedIp", "10.10.0.5", "measuredAt", base.plusSeconds(35).toString()),
                Map.of("eventId", "evt-ok-2", "targetId", targetId, "probeType", "DNS", "status", "UP", "success", true, "latencyMs", 17.2, "resolvedIp", "10.10.0.5", "measuredAt", base.plusSeconds(45).toString())
        );
        mockMvc.perform(post("/api/agent/probe-results")
                        .header("X-Agent-Key", agentKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("results", recovery))))
                .andExpect(status().isOk());

        // 12. Verify report contains evidence timeline
        mockMvc.perform(get("/api/reports/" + incidentId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.diagnostic.classification").value("DNS_RESOLUTION_FAILURE"))
                .andExpect(jsonPath("$.timeline").isNotEmpty());

        // 13. Register Org B and verify strict tenant isolation
        String regB = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "organisationName", "Beta Retail",
                                "fullName", "Alex Kim",
                                "email", "alex@betaretail.test",
                                "password", "AnotherPass!2026"
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String tokenB = mapper.readTree(regB).get("token").asText();

        mockMvc.perform(get("/api/incidents/" + incidentId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/reports/" + incidentId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
    }
}
