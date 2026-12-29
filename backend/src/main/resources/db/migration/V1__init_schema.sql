-- ============================================================================
-- Pulsyn Database Schema — V1 (MySQL 8.0 / 8.4 compatible)
-- Every connection has a pulse.
-- Multi-tenant B2B schema with strict organisation_id isolation.
-- ============================================================================

CREATE TABLE organisations (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    name            VARCHAR(160) NOT NULL,
    slug            VARCHAR(100) NOT NULL,
    plan_tier       VARCHAR(32)  NOT NULL DEFAULT 'STARTER',
    timezone        VARCHAR(64)  NOT NULL DEFAULT 'UTC',
    incident_failure_threshold INT NOT NULL DEFAULT 3,
    incident_recovery_threshold INT NOT NULL DEFAULT 2,
    agent_offline_seconds INT NOT NULL DEFAULT 90,
    demo_data_enabled TINYINT(1) NOT NULL DEFAULT 0,
    created_at      TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT uk_organisations_slug UNIQUE (slug)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE users (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    organisation_id BIGINT       NOT NULL,
    email           VARCHAR(190) NOT NULL,
    full_name       VARCHAR(160) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    role            VARCHAR(32)  NOT NULL DEFAULT 'ADMIN',
    active          TINYINT(1)   NOT NULL DEFAULT 1,
    last_login_at   TIMESTAMP(3) NULL,
    created_at      TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT fk_users_org FOREIGN KEY (organisation_id) REFERENCES organisations(id) ON DELETE CASCADE,
    INDEX idx_users_org (organisation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE locations (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    organisation_id BIGINT       NOT NULL,
    name            VARCHAR(160) NOT NULL,
    code            VARCHAR(40)  NOT NULL,
    city            VARCHAR(100) NULL,
    country         VARCHAR(100) NULL,
    address         VARCHAR(255) NULL,
    isp_name        VARCHAR(120) NULL,
    gateway_ip      VARCHAR(64)  NULL,
    expected_bandwidth_mbps INT  NULL,
    status          VARCHAR(32)  NOT NULL DEFAULT 'ACTIVE',
    created_at      TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT uk_locations_org_code UNIQUE (organisation_id, code),
    CONSTRAINT fk_locations_org FOREIGN KEY (organisation_id) REFERENCES organisations(id) ON DELETE CASCADE,
    INDEX idx_locations_org (organisation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE monitoring_agents (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    organisation_id     BIGINT       NOT NULL,
    location_id         BIGINT       NOT NULL,
    agent_uid           VARCHAR(64)  NOT NULL,
    name                VARCHAR(160) NOT NULL,
    api_key_hash        VARCHAR(255) NOT NULL,
    api_key_prefix      VARCHAR(24)  NOT NULL,
    hostname            VARCHAR(255) NULL,
    os_info             VARCHAR(160) NULL,
    agent_version       VARCHAR(40)  NULL,
    status              VARCHAR(32)  NOT NULL DEFAULT 'PENDING',
    last_heartbeat_at   TIMESTAMP(3) NULL,
    last_ip             VARCHAR(64)  NULL,
    queued_events_count INT          NOT NULL DEFAULT 0,
    active_threads      INT          NOT NULL DEFAULT 0,
    created_at          TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at          TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT uk_agents_uid UNIQUE (agent_uid),
    CONSTRAINT uk_agents_key_prefix UNIQUE (api_key_prefix),
    CONSTRAINT fk_agents_org FOREIGN KEY (organisation_id) REFERENCES organisations(id) ON DELETE CASCADE,
    CONSTRAINT fk_agents_loc FOREIGN KEY (location_id) REFERENCES locations(id) ON DELETE CASCADE,
    INDEX idx_agents_org_status (organisation_id, status),
    INDEX idx_agents_loc (location_id),
    INDEX idx_agents_heartbeat (last_heartbeat_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE network_targets (
    id                      BIGINT AUTO_INCREMENT PRIMARY KEY,
    organisation_id         BIGINT        NOT NULL,
    location_id             BIGINT        NOT NULL,
    name                    VARCHAR(160)  NOT NULL,
    target_type             VARCHAR(24)   NOT NULL, -- TCP | DNS | HTTP | ICMP
    host                    VARCHAR(255)  NOT NULL,
    port                    INT           NULL,
    url_path                VARCHAR(512)  NULL,
    expected_status_code    INT           NULL DEFAULT 200,
    interval_seconds        INT           NOT NULL DEFAULT 30,
    timeout_ms              INT           NOT NULL DEFAULT 5000,
    latency_threshold_ms    INT           NOT NULL DEFAULT 300,
    failure_threshold       INT           NOT NULL DEFAULT 3,
    recovery_threshold      INT           NOT NULL DEFAULT 2,
    execution_mode          VARCHAR(24)   NOT NULL DEFAULT 'AGENT', -- AGENT | CLOUD
    enabled                 TINYINT(1)    NOT NULL DEFAULT 1,
    is_critical             TINYINT(1)    NOT NULL DEFAULT 0,
    consecutive_failures    INT           NOT NULL DEFAULT 0,
    consecutive_successes   INT           NOT NULL DEFAULT 0,
    last_status             VARCHAR(24)   NOT NULL DEFAULT 'UNKNOWN',
    last_latency_ms         DECIMAL(10,2) NULL,
    last_checked_at         TIMESTAMP(3)  NULL,
    last_error              VARCHAR(500)  NULL,
    created_at              TIMESTAMP(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at              TIMESTAMP(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT fk_targets_org FOREIGN KEY (organisation_id) REFERENCES organisations(id) ON DELETE CASCADE,
    CONSTRAINT fk_targets_loc FOREIGN KEY (location_id) REFERENCES locations(id) ON DELETE CASCADE,
    INDEX idx_targets_org_enabled (organisation_id, enabled),
    INDEX idx_targets_loc (location_id),
    INDEX idx_targets_mode_enabled (execution_mode, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE probe_results (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_id            VARCHAR(80)   NOT NULL, -- Idempotency key preventing duplicate uploads
    organisation_id     BIGINT        NOT NULL,
    location_id         BIGINT        NOT NULL,
    target_id           BIGINT        NOT NULL,
    agent_id            BIGINT        NULL,
    probe_type          VARCHAR(24)   NOT NULL, -- TCP | DNS | HTTP | ICMP
    status              VARCHAR(24)   NOT NULL, -- UP | DEGRADED | DOWN | TIMEOUT | ERROR | BLOCKED
    success             TINYINT(1)    NOT NULL,
    latency_ms          DECIMAL(10,2) NULL,
    dns_latency_ms      DECIMAL(10,2) NULL,
    tcp_latency_ms      DECIMAL(10,2) NULL,
    http_status_code    INT           NULL,
    packet_loss_pct     DECIMAL(5,2)  NULL,
    resolved_ip         VARCHAR(64)   NULL,
    error_type          VARCHAR(64)   NULL,
    error_message       VARCHAR(500)  NULL,
    source              VARCHAR(24)   NOT NULL DEFAULT 'AGENT', -- AGENT | CLOUD | DEMO
    measured_at         TIMESTAMP(3)  NOT NULL,
    received_at         TIMESTAMP(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    is_late_arrival     TINYINT(1)    NOT NULL DEFAULT 0,
    CONSTRAINT uk_probe_results_event_id UNIQUE (event_id),
    CONSTRAINT fk_probes_org FOREIGN KEY (organisation_id) REFERENCES organisations(id) ON DELETE CASCADE,
    CONSTRAINT fk_probes_loc FOREIGN KEY (location_id) REFERENCES locations(id) ON DELETE CASCADE,
    CONSTRAINT fk_probes_target FOREIGN KEY (target_id) REFERENCES network_targets(id) ON DELETE CASCADE,
    CONSTRAINT fk_probes_agent FOREIGN KEY (agent_id) REFERENCES monitoring_agents(id) ON DELETE SET NULL,
    INDEX idx_probes_org_measured (organisation_id, measured_at DESC),
    INDEX idx_probes_target_measured (target_id, measured_at DESC),
    INDEX idx_probes_loc_measured (location_id, measured_at DESC),
    INDEX idx_probes_org_status_measured (organisation_id, status, measured_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE incidents (
    id                      BIGINT AUTO_INCREMENT PRIMARY KEY,
    incident_code           VARCHAR(40)   NOT NULL,
    organisation_id         BIGINT        NOT NULL,
    location_id             BIGINT        NOT NULL,
    target_id               BIGINT        NULL,
    agent_id                BIGINT        NULL,
    incident_type           VARCHAR(48)   NOT NULL, -- NETWORK_OUTAGE | AGENT_OFFLINE | DEGRADED_LATENCY
    status                  VARCHAR(24)   NOT NULL DEFAULT 'OPEN', -- OPEN | ACKNOWLEDGED | RESOLVED
    severity                VARCHAR(24)   NOT NULL DEFAULT 'HIGH', -- LOW | MEDIUM | HIGH | CRITICAL
    title                   VARCHAR(220)  NOT NULL,
    classification          VARCHAR(64)   NOT NULL,
    observed_fact           TEXT          NOT NULL,
    diagnostic_interpretation TEXT        NOT NULL,
    possible_cause          TEXT          NOT NULL,
    confidence_level        VARCHAR(24)   NOT NULL DEFAULT 'MEDIUM', -- LOW | MEDIUM | HIGH
    uncertainty_note        TEXT          NULL,
    started_at              TIMESTAMP(3)  NOT NULL,
    resolved_at             TIMESTAMP(3)  NULL,
    acknowledged_at         TIMESTAMP(3)  NULL,
    acknowledged_by_user_id BIGINT        NULL,
    duration_seconds        BIGINT        NULL,
    failed_probe_count      INT           NOT NULL DEFAULT 0,
    peak_latency_ms         DECIMAL(10,2) NULL,
    avg_packet_loss_pct     DECIMAL(5,2)  NULL,
    is_demo                 TINYINT(1)    NOT NULL DEFAULT 0,
    created_at              TIMESTAMP(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at              TIMESTAMP(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT uk_incidents_code UNIQUE (incident_code),
    CONSTRAINT fk_incidents_org FOREIGN KEY (organisation_id) REFERENCES organisations(id) ON DELETE CASCADE,
    CONSTRAINT fk_incidents_loc FOREIGN KEY (location_id) REFERENCES locations(id) ON DELETE CASCADE,
    CONSTRAINT fk_incidents_target FOREIGN KEY (target_id) REFERENCES network_targets(id) ON DELETE SET NULL,
    CONSTRAINT fk_incidents_agent FOREIGN KEY (agent_id) REFERENCES monitoring_agents(id) ON DELETE SET NULL,
    CONSTRAINT fk_incidents_ack_user FOREIGN KEY (acknowledged_by_user_id) REFERENCES users(id) ON DELETE SET NULL,
    INDEX idx_incidents_org_status (organisation_id, status),
    INDEX idx_incidents_org_started (organisation_id, started_at DESC),
    INDEX idx_incidents_target_status (target_id, status),
    INDEX idx_incidents_agent_status (agent_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE incident_evidence (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    incident_id     BIGINT       NOT NULL,
    organisation_id BIGINT       NOT NULL,
    probe_result_id BIGINT       NULL,
    evidence_type   VARCHAR(48)  NOT NULL, -- PROBE_FAILURE | PROBE_RECOVERY | DIAGNOSTIC | AGENT_HEARTBEAT | ACKNOWLEDGEMENT | NOTE
    summary         VARCHAR(500) NOT NULL,
    details_json    JSON         NULL,
    observed_at     TIMESTAMP(3) NOT NULL,
    created_at      TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT fk_evidence_incident FOREIGN KEY (incident_id) REFERENCES incidents(id) ON DELETE CASCADE,
    CONSTRAINT fk_evidence_org FOREIGN KEY (organisation_id) REFERENCES organisations(id) ON DELETE CASCADE,
    CONSTRAINT fk_evidence_probe FOREIGN KEY (probe_result_id) REFERENCES probe_results(id) ON DELETE SET NULL,
    INDEX idx_evidence_incident_time (incident_id, observed_at ASC),
    INDEX idx_evidence_org (organisation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE audit_logs (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    organisation_id BIGINT       NOT NULL,
    actor_user_id   BIGINT       NULL,
    actor_type      VARCHAR(32)  NOT NULL, -- USER | AGENT | SYSTEM
    actor_label     VARCHAR(160) NOT NULL,
    action          VARCHAR(80)  NOT NULL,
    resource_type   VARCHAR(64)  NOT NULL,
    resource_id     VARCHAR(64)  NULL,
    ip_address      VARCHAR(64)  NULL,
    details_json    JSON         NULL,
    created_at      TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT fk_audit_org FOREIGN KEY (organisation_id) REFERENCES organisations(id) ON DELETE CASCADE,
    CONSTRAINT fk_audit_user FOREIGN KEY (actor_user_id) REFERENCES users(id) ON DELETE SET NULL,
    INDEX idx_audit_org_created (organisation_id, created_at DESC),
    INDEX idx_audit_action (action)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
