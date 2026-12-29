package com.pulsyn.repository;

import com.pulsyn.model.ProbeResult;
import org.springframework.dao.DuplicateKeyException;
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
public class ProbeResultRepository {

    private final JdbcTemplate jdbc;

    private static final String BASE_SELECT = """
            SELECT p.*, l.name AS location_name, t.name AS target_name, t.host AS target_host
            FROM probe_results p
            JOIN locations l ON l.id = p.location_id
            JOIN network_targets t ON t.id = p.target_id
            """;

    private static final RowMapper<ProbeResult> MAPPER = (rs, i) -> new ProbeResult(
            rs.getLong("id"),
            rs.getString("event_id"),
            rs.getLong("organisation_id"),
            rs.getLong("location_id"),
            rs.getString("location_name"),
            rs.getLong("target_id"),
            rs.getString("target_name"),
            rs.getString("target_host"),
            JdbcUtil.getNullableLong(rs, "agent_id"),
            rs.getString("probe_type"),
            rs.getString("status"),
            rs.getBoolean("success"),
            JdbcUtil.getNullableDecimal(rs, "latency_ms"),
            JdbcUtil.getNullableDecimal(rs, "dns_latency_ms"),
            JdbcUtil.getNullableDecimal(rs, "tcp_latency_ms"),
            JdbcUtil.getNullableInt(rs, "http_status_code"),
            JdbcUtil.getNullableDecimal(rs, "packet_loss_pct"),
            rs.getString("resolved_ip"),
            rs.getString("error_type"),
            rs.getString("error_message"),
            rs.getString("source"),
            JdbcUtil.toInstant(rs, "measured_at"),
            JdbcUtil.toInstant(rs, "received_at"),
            rs.getBoolean("is_late_arrival")
    );

    public ProbeResultRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Inserts a probe result idempotently. Returns empty if eventId already exists.
     */
    public Optional<Long> insertIfAbsent(String eventId, Long orgId, Long locationId, Long targetId, Long agentId,
                                         String probeType, String status, boolean success, BigDecimal latencyMs,
                                         BigDecimal dnsLatencyMs, BigDecimal tcpLatencyMs, Integer httpStatusCode,
                                         BigDecimal packetLossPct, String resolvedIp, String errorType,
                                         String errorMessage, String source, Instant measuredAt, boolean lateArrival) {
        String sql = """
                INSERT INTO probe_results (
                    event_id, organisation_id, location_id, target_id, agent_id, probe_type, status, success,
                    latency_ms, dns_latency_ms, tcp_latency_ms, http_status_code, packet_loss_pct,
                    resolved_ip, error_type, error_message, source, measured_at, is_late_arrival
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        KeyHolder kh = new GeneratedKeyHolder();
        try {
            jdbc.update(con -> {
                PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
                ps.setString(1, eventId);
                ps.setLong(2, orgId);
                ps.setLong(3, locationId);
                ps.setLong(4, targetId);
                if (agentId == null) ps.setNull(5, Types.BIGINT); else ps.setLong(5, agentId);
                ps.setString(6, probeType);
                ps.setString(7, status);
                ps.setBoolean(8, success);
                if (latencyMs == null) ps.setNull(9, Types.DECIMAL); else ps.setBigDecimal(9, latencyMs);
                if (dnsLatencyMs == null) ps.setNull(10, Types.DECIMAL); else ps.setBigDecimal(10, dnsLatencyMs);
                if (tcpLatencyMs == null) ps.setNull(11, Types.DECIMAL); else ps.setBigDecimal(11, tcpLatencyMs);
                if (httpStatusCode == null) ps.setNull(12, Types.INTEGER); else ps.setInt(12, httpStatusCode);
                if (packetLossPct == null) ps.setNull(13, Types.DECIMAL); else ps.setBigDecimal(13, packetLossPct);
                ps.setString(14, resolvedIp);
                ps.setString(15, errorType);
                ps.setString(16, truncate(errorMessage, 500));
                ps.setString(17, source);
                ps.setTimestamp(18, JdbcUtil.toTimestamp(measuredAt));
                ps.setBoolean(19, lateArrival);
                return ps;
            }, kh);
            return Optional.of(JdbcUtil.extractId(kh));
        } catch (DuplicateKeyException dup) {
            return Optional.empty();
        }
    }

    public List<ProbeResult> findFiltered(Long orgId, Long targetId, Long locationId, String probeType,
                                          String status, Instant since, int limit, int offset) {
        StringBuilder sb = new StringBuilder(BASE_SELECT).append(" WHERE p.organisation_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(orgId);
        appendFilters(sb, params, targetId, locationId, probeType, status, since);
        sb.append(" ORDER BY p.measured_at DESC LIMIT ? OFFSET ?");
        params.add(limit);
        params.add(offset);
        return jdbc.query(sb.toString(), MAPPER, params.toArray());
    }

    public long countFiltered(Long orgId, Long targetId, Long locationId, String probeType,
                              String status, Instant since) {
        StringBuilder sb = new StringBuilder("SELECT COUNT(*) FROM probe_results p WHERE p.organisation_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(orgId);
        appendFilters(sb, params, targetId, locationId, probeType, status, since);
        Long count = jdbc.queryForObject(sb.toString(), Long.class, params.toArray());
        return count == null ? 0L : count;
    }

    public List<ProbeResult> findRecentByLocation(Long orgId, Long locationId, Instant since, int limit) {
        return jdbc.query(
                BASE_SELECT + " WHERE p.organisation_id = ? AND p.location_id = ? AND p.measured_at >= ? ORDER BY p.measured_at DESC LIMIT ?",
                MAPPER, orgId, locationId, JdbcUtil.toTimestamp(since), limit
        );
    }

    public List<ProbeResult> findByTargetWindow(Long orgId, Long targetId, Instant from, Instant to, int limit) {
        return jdbc.query(
                BASE_SELECT + " WHERE p.organisation_id = ? AND p.target_id = ? AND p.measured_at >= ? AND p.measured_at <= ? ORDER BY p.measured_at DESC LIMIT ?",
                MAPPER, orgId, targetId, JdbcUtil.toTimestamp(from), JdbcUtil.toTimestamp(to), limit
        );
    }

    public List<ProbeResult> findRecentByOrgSince(Long orgId, Instant since, int limit) {
        return jdbc.query(
                BASE_SELECT + " WHERE p.organisation_id = ? AND p.measured_at >= ? ORDER BY p.measured_at ASC LIMIT ?",
                MAPPER, orgId, JdbcUtil.toTimestamp(since), limit
        );
    }

    public Optional<Instant> findLatestMeasuredAtForTarget(Long orgId, Long targetId) {
        List<Instant> res = jdbc.query(
                "SELECT MAX(measured_at) AS latest FROM probe_results WHERE organisation_id = ? AND target_id = ?",
                (rs, i) -> JdbcUtil.toInstant(rs, "latest"),
                orgId, targetId
        );
        return res.isEmpty() ? Optional.empty() : Optional.ofNullable(res.get(0));
    }

    private void appendFilters(StringBuilder sb, List<Object> params, Long targetId, Long locationId,
                               String probeType, String status, Instant since) {
        if (targetId != null) { sb.append(" AND p.target_id = ?"); params.add(targetId); }
        if (locationId != null) { sb.append(" AND p.location_id = ?"); params.add(locationId); }
        if (probeType != null && !probeType.isBlank()) { sb.append(" AND p.probe_type = ?"); params.add(probeType); }
        if (status != null && !status.isBlank()) { sb.append(" AND p.status = ?"); params.add(status); }
        if (since != null) { sb.append(" AND p.measured_at >= ?"); params.add(JdbcUtil.toTimestamp(since)); }
    }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
