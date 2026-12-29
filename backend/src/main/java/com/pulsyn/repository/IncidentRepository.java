package com.pulsyn.repository;

import com.pulsyn.model.Incident;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
public class IncidentRepository {

    private final JdbcTemplate jdbc;

    private static final String BASE_SELECT = """
            SELECT i.*,
                   l.name AS location_name,
                   t.name AS target_name,
                   t.host AS target_host,
                   t.target_type AS target_type,
                   a.name AS agent_name,
                   u.full_name AS ack_user_name
            FROM incidents i
            JOIN locations l ON l.id = i.location_id
            LEFT JOIN network_targets t ON t.id = i.target_id
            LEFT JOIN monitoring_agents a ON a.id = i.agent_id
            LEFT JOIN users u ON u.id = i.acknowledged_by_user_id
            """;

    private static final RowMapper<Incident> MAPPER = (rs, i) -> new Incident(
            rs.getLong("id"),
            rs.getString("incident_code"),
            rs.getLong("organisation_id"),
            rs.getLong("location_id"),
            rs.getString("location_name"),
            JdbcUtil.getNullableLong(rs, "target_id"),
            rs.getString("target_name"),
            rs.getString("target_host"),
            rs.getString("target_type"),
            JdbcUtil.getNullableLong(rs, "agent_id"),
            rs.getString("agent_name"),
            rs.getString("incident_type"),
            rs.getString("status"),
            rs.getString("severity"),
            rs.getString("title"),
            rs.getString("classification"),
            rs.getString("observed_fact"),
            rs.getString("diagnostic_interpretation"),
            rs.getString("possible_cause"),
            rs.getString("confidence_level"),
            rs.getString("uncertainty_note"),
            JdbcUtil.toInstant(rs, "started_at"),
            JdbcUtil.toInstant(rs, "resolved_at"),
            JdbcUtil.toInstant(rs, "acknowledged_at"),
            JdbcUtil.getNullableLong(rs, "acknowledged_by_user_id"),
            rs.getString("ack_user_name"),
            JdbcUtil.getNullableLong(rs, "duration_seconds"),
            rs.getInt("failed_probe_count"),
            JdbcUtil.getNullableDecimal(rs, "peak_latency_ms"),
            JdbcUtil.getNullableDecimal(rs, "avg_packet_loss_pct"),
            rs.getBoolean("is_demo"),
            JdbcUtil.toInstant(rs, "created_at"),
            JdbcUtil.toInstant(rs, "updated_at")
    );

    public IncidentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Long create(String incidentCode, Long orgId, Long locationId, Long targetId, Long agentId,
                       String incidentType, String severity, String title, String classification,
                       String observedFact, String diagnosticInterpretation, String possibleCause,
                       String confidenceLevel, String uncertaintyNote, Instant startedAt,
                       int failedProbeCount, BigDecimal peakLatencyMs, BigDecimal avgPacketLossPct, boolean demo) {
        String sql = """
                INSERT INTO incidents (
                    incident_code, organisation_id, location_id, target_id, agent_id,
                    incident_type, status, severity, title, classification,
                    observed_fact, diagnostic_interpretation, possible_cause,
                    confidence_level, uncertainty_note, started_at, failed_probe_count,
                    peak_latency_ms, avg_packet_loss_pct, is_demo
                ) VALUES (?, ?, ?, ?, ?, ?, 'OPEN', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, incidentCode);
            ps.setLong(2, orgId);
            ps.setLong(3, locationId);
            if (targetId == null) ps.setNull(4, Types.BIGINT); else ps.setLong(4, targetId);
            if (agentId == null) ps.setNull(5, Types.BIGINT); else ps.setLong(5, agentId);
            ps.setString(6, incidentType);
            ps.setString(7, severity);
            ps.setString(8, title);
            ps.setString(9, classification);
            ps.setString(10, observedFact);
            ps.setString(11, diagnosticInterpretation);
            ps.setString(12, possibleCause);
            ps.setString(13, confidenceLevel);
            ps.setString(14, uncertaintyNote);
            ps.setTimestamp(15, JdbcUtil.toTimestamp(startedAt));
            ps.setInt(16, failedProbeCount);
            if (peakLatencyMs == null) ps.setNull(17, Types.DECIMAL); else ps.setBigDecimal(17, peakLatencyMs);
            if (avgPacketLossPct == null) ps.setNull(18, Types.DECIMAL); else ps.setBigDecimal(18, avgPacketLossPct);
            ps.setBoolean(19, demo);
            return ps;
        }, kh);
        return JdbcUtil.extractId(kh);
    }

    public Optional<Incident> findByIdAndOrg(Long id, Long orgId) {
        return jdbc.query(BASE_SELECT + " WHERE i.id = ? AND i.organisation_id = ?", MAPPER, id, orgId)
                .stream().findFirst();
    }

    public Optional<Incident> findActiveByTarget(Long orgId, Long targetId) {
        return jdbc.query(
                BASE_SELECT + " WHERE i.organisation_id = ? AND i.target_id = ? AND i.status IN ('OPEN', 'ACKNOWLEDGED') ORDER BY i.started_at DESC LIMIT 1",
                MAPPER, orgId, targetId
        ).stream().findFirst();
    }

    public Optional<Incident> findActiveByAgent(Long orgId, Long agentId) {
        return jdbc.query(
                BASE_SELECT + " WHERE i.organisation_id = ? AND i.agent_id = ? AND i.incident_type = 'AGENT_OFFLINE' AND i.status IN ('OPEN', 'ACKNOWLEDGED') ORDER BY i.started_at DESC LIMIT 1",
                MAPPER, orgId, agentId
        ).stream().findFirst();
    }

    public List<Incident> findFiltered(Long orgId, String status, String severity, String type, Long locationId, int limit, int offset) {
        StringBuilder sb = new StringBuilder(BASE_SELECT).append(" WHERE i.organisation_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(orgId);
        appendFilters(sb, params, status, severity, type, locationId);
        sb.append(" ORDER BY i.started_at DESC LIMIT ? OFFSET ?");
        params.add(limit);
        params.add(offset);
        return jdbc.query(sb.toString(), MAPPER, params.toArray());
    }

    public long countFiltered(Long orgId, String status, String severity, String type, Long locationId) {
        StringBuilder sb = new StringBuilder("SELECT COUNT(*) FROM incidents i WHERE i.organisation_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(orgId);
        appendFilters(sb, params, status, severity, type, locationId);
        Long count = jdbc.queryForObject(sb.toString(), Long.class, params.toArray());
        return count == null ? 0L : count;
    }

    public List<Incident> findAllByOrgSince(Long orgId, Instant since) {
        return jdbc.query(BASE_SELECT + " WHERE i.organisation_id = ? AND i.started_at >= ? ORDER BY i.started_at DESC",
                MAPPER, orgId, JdbcUtil.toTimestamp(since));
    }

    public void updateOnFailure(Long incidentId, int failedProbeCount, BigDecimal peakLatencyMs,
                                String classification, String observedFact, String interpretation,
                                String possibleCause, String confidenceLevel, String uncertaintyNote) {
        jdbc.update("""
                UPDATE incidents
                SET failed_probe_count = ?,
                    peak_latency_ms = CASE
                        WHEN ? IS NULL THEN peak_latency_ms
                        WHEN peak_latency_ms IS NULL OR ? > peak_latency_ms THEN ?
                        ELSE peak_latency_ms
                    END,
                    classification = ?,
                    observed_fact = ?,
                    diagnostic_interpretation = ?,
                    possible_cause = ?,
                    confidence_level = ?,
                    uncertainty_note = ?
                WHERE id = ?
                """, failedProbeCount, peakLatencyMs, peakLatencyMs, peakLatencyMs,
                classification, observedFact, interpretation, possibleCause, confidenceLevel, uncertaintyNote, incidentId);
    }

    public void resolve(Long incidentId, Instant resolvedAt, long durationSeconds) {
        jdbc.update("""
                UPDATE incidents
                SET status = 'RESOLVED',
                    resolved_at = ?,
                    duration_seconds = ?
                WHERE id = ? AND status IN ('OPEN', 'ACKNOWLEDGED')
                """, JdbcUtil.toTimestamp(resolvedAt), Math.max(0L, durationSeconds), incidentId);
    }

    public int acknowledge(Long incidentId, Long orgId, Long userId, Instant at) {
        return jdbc.update("""
                UPDATE incidents
                SET status = 'ACKNOWLEDGED',
                    acknowledged_at = ?,
                    acknowledged_by_user_id = ?
                WHERE id = ? AND organisation_id = ? AND status = 'OPEN'
                """, JdbcUtil.toTimestamp(at), userId, incidentId, orgId);
    }

    private void appendFilters(StringBuilder sb, List<Object> params, String status, String severity, String type, Long locationId) {
        if (status != null && !status.isBlank()) { sb.append(" AND i.status = ?"); params.add(status); }
        if (severity != null && !severity.isBlank()) { sb.append(" AND i.severity = ?"); params.add(severity); }
        if (type != null && !type.isBlank()) { sb.append(" AND i.incident_type = ?"); params.add(type); }
        if (locationId != null) { sb.append(" AND i.location_id = ?"); params.add(locationId); }
    }
}
