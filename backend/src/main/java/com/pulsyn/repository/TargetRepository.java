package com.pulsyn.repository;

import com.pulsyn.model.NetworkTarget;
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
import java.util.List;
import java.util.Optional;

@Repository
public class TargetRepository {

    private final JdbcTemplate jdbc;

    private static final String BASE_SELECT = """
            SELECT t.*, l.name AS location_name
            FROM network_targets t
            JOIN locations l ON l.id = t.location_id
            """;

    private static final RowMapper<NetworkTarget> MAPPER = (rs, i) -> new NetworkTarget(
            rs.getLong("id"),
            rs.getLong("organisation_id"),
            rs.getLong("location_id"),
            rs.getString("location_name"),
            rs.getString("name"),
            rs.getString("target_type"),
            rs.getString("host"),
            JdbcUtil.getNullableInt(rs, "port"),
            rs.getString("url_path"),
            JdbcUtil.getNullableInt(rs, "expected_status_code"),
            rs.getInt("interval_seconds"),
            rs.getInt("timeout_ms"),
            rs.getInt("latency_threshold_ms"),
            rs.getInt("failure_threshold"),
            rs.getInt("recovery_threshold"),
            rs.getString("execution_mode"),
            rs.getBoolean("enabled"),
            rs.getBoolean("is_critical"),
            rs.getInt("consecutive_failures"),
            rs.getInt("consecutive_successes"),
            rs.getString("last_status"),
            JdbcUtil.getNullableDecimal(rs, "last_latency_ms"),
            JdbcUtil.toInstant(rs, "last_checked_at"),
            rs.getString("last_error"),
            JdbcUtil.toInstant(rs, "created_at"),
            JdbcUtil.toInstant(rs, "updated_at")
    );

    public TargetRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Long create(Long orgId, Long locationId, String name, String targetType, String host,
                       Integer port, String urlPath, Integer expectedStatusCode, int intervalSeconds,
                       int timeoutMs, int latencyThresholdMs, int failureThreshold, int recoveryThreshold,
                       String executionMode, boolean enabled, boolean critical) {
        String sql = """
                INSERT INTO network_targets (
                    organisation_id, location_id, name, target_type, host, port, url_path,
                    expected_status_code, interval_seconds, timeout_ms, latency_threshold_ms,
                    failure_threshold, recovery_threshold, execution_mode, enabled, is_critical
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, orgId);
            ps.setLong(2, locationId);
            ps.setString(3, name);
            ps.setString(4, targetType);
            ps.setString(5, host);
            if (port == null) ps.setNull(6, Types.INTEGER); else ps.setInt(6, port);
            ps.setString(7, urlPath);
            if (expectedStatusCode == null) ps.setNull(8, Types.INTEGER); else ps.setInt(8, expectedStatusCode);
            ps.setInt(9, intervalSeconds);
            ps.setInt(10, timeoutMs);
            ps.setInt(11, latencyThresholdMs);
            ps.setInt(12, failureThreshold);
            ps.setInt(13, recoveryThreshold);
            ps.setString(14, executionMode);
            ps.setBoolean(15, enabled);
            ps.setBoolean(16, critical);
            return ps;
        }, kh);
        return JdbcUtil.extractId(kh);
    }

    public void update(Long id, Long orgId, Long locationId, String name, String targetType, String host,
                       Integer port, String urlPath, Integer expectedStatusCode, int intervalSeconds,
                       int timeoutMs, int latencyThresholdMs, int failureThreshold, int recoveryThreshold,
                       String executionMode, boolean enabled, boolean critical) {
        jdbc.update("""
                UPDATE network_targets
                SET location_id = ?, name = ?, target_type = ?, host = ?, port = ?, url_path = ?,
                    expected_status_code = ?, interval_seconds = ?, timeout_ms = ?, latency_threshold_ms = ?,
                    failure_threshold = ?, recovery_threshold = ?, execution_mode = ?, enabled = ?, is_critical = ?
                WHERE id = ? AND organisation_id = ?
                """, locationId, name, targetType, host, port, urlPath, expectedStatusCode, intervalSeconds,
                timeoutMs, latencyThresholdMs, failureThreshold, recoveryThreshold, executionMode, enabled, critical, id, orgId);
    }

    public List<NetworkTarget> findAllByOrg(Long orgId) {
        return jdbc.query(BASE_SELECT + " WHERE t.organisation_id = ? ORDER BY t.is_critical DESC, t.name ASC", MAPPER, orgId);
    }

    public List<NetworkTarget> findEnabledByOrgAndLocation(Long orgId, Long locationId) {
        return jdbc.query(BASE_SELECT + " WHERE t.organisation_id = ? AND t.location_id = ? AND t.enabled = 1 ORDER BY t.id ASC", MAPPER, orgId, locationId);
    }

    public List<NetworkTarget> findEnabledCloudTargets() {
        return jdbc.query(BASE_SELECT + " WHERE t.execution_mode = 'CLOUD' AND t.enabled = 1 ORDER BY t.id ASC", MAPPER);
    }

    public Optional<NetworkTarget> findByIdAndOrg(Long id, Long orgId) {
        return jdbc.query(BASE_SELECT + " WHERE t.id = ? AND t.organisation_id = ?", MAPPER, id, orgId)
                .stream().findFirst();
    }

    public Optional<NetworkTarget> findByIdAndOrgForUpdate(Long id, Long orgId) {
        return jdbc.query(BASE_SELECT + " WHERE t.id = ? AND t.organisation_id = ? FOR UPDATE", MAPPER, id, orgId)
                .stream().findFirst();
    }

    public void updateState(Long id, int consecutiveFailures, int consecutiveSuccesses,
                            String lastStatus, BigDecimal lastLatencyMs, Instant lastCheckedAt, String lastError) {
        jdbc.update("""
                UPDATE network_targets
                SET consecutive_failures = ?,
                    consecutive_successes = ?,
                    last_status = ?,
                    last_latency_ms = ?,
                    last_checked_at = ?,
                    last_error = ?
                WHERE id = ?
                """, consecutiveFailures, consecutiveSuccesses, lastStatus, lastLatencyMs,
                JdbcUtil.toTimestamp(lastCheckedAt), truncate(lastError, 500), id);
    }

    public int deleteByIdAndOrg(Long id, Long orgId) {
        return jdbc.update("DELETE FROM network_targets WHERE id = ? AND organisation_id = ?", id, orgId);
    }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
