package com.pulsyn.repository;

import com.pulsyn.model.AuditLog;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.util.List;

@Repository
public class AuditLogRepository {

    private final JdbcTemplate jdbc;

    private static final RowMapper<AuditLog> MAPPER = (rs, i) -> new AuditLog(
            rs.getLong("id"),
            rs.getLong("organisation_id"),
            JdbcUtil.getNullableLong(rs, "actor_user_id"),
            rs.getString("actor_type"),
            rs.getString("actor_label"),
            rs.getString("action"),
            rs.getString("resource_type"),
            rs.getString("resource_id"),
            rs.getString("ip_address"),
            rs.getString("details_json"),
            JdbcUtil.toInstant(rs, "created_at")
    );

    public AuditLogRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void record(Long orgId, Long actorUserId, String actorType, String actorLabel,
                       String action, String resourceType, String resourceId, String ipAddress, String detailsJson) {
        jdbc.update("""
                INSERT INTO audit_logs (organisation_id, actor_user_id, actor_type, actor_label, action, resource_type, resource_id, ip_address, details_json)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, ps -> {
            ps.setLong(1, orgId);
            if (actorUserId == null) ps.setNull(2, Types.BIGINT); else ps.setLong(2, actorUserId);
            ps.setString(3, actorType);
            ps.setString(4, actorLabel);
            ps.setString(5, action);
            ps.setString(6, resourceType);
            ps.setString(7, resourceId);
            ps.setString(8, ipAddress);
            if (detailsJson == null) ps.setNull(9, Types.VARCHAR); else ps.setString(9, detailsJson);
        });
    }

    public List<AuditLog> findRecentByOrg(Long orgId, int limit) {
        return jdbc.query(
                "SELECT * FROM audit_logs WHERE organisation_id = ? ORDER BY created_at DESC LIMIT ?",
                MAPPER, orgId, limit
        );
    }
}
