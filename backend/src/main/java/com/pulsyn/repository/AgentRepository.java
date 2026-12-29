package com.pulsyn.repository;

import com.pulsyn.model.MonitoringAgent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public class AgentRepository {

    private final JdbcTemplate jdbc;

    private static final String BASE_SELECT = """
            SELECT a.*, l.name AS location_name
            FROM monitoring_agents a
            JOIN locations l ON l.id = a.location_id
            """;

    private static final RowMapper<MonitoringAgent> MAPPER = (rs, i) -> new MonitoringAgent(
            rs.getLong("id"),
            rs.getLong("organisation_id"),
            rs.getLong("location_id"),
            rs.getString("location_name"),
            rs.getString("agent_uid"),
            rs.getString("name"),
            rs.getString("api_key_hash"),
            rs.getString("api_key_prefix"),
            rs.getString("hostname"),
            rs.getString("os_info"),
            rs.getString("agent_version"),
            rs.getString("status"),
            JdbcUtil.toInstant(rs, "last_heartbeat_at"),
            rs.getString("last_ip"),
            rs.getInt("queued_events_count"),
            rs.getInt("active_threads"),
            JdbcUtil.toInstant(rs, "created_at"),
            JdbcUtil.toInstant(rs, "updated_at")
    );

    public AgentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Long create(Long orgId, Long locationId, String agentUid, String name, String apiKeyHash,
                       String apiKeyPrefix, String hostname, String osInfo, String agentVersion) {
        String sql = """
                INSERT INTO monitoring_agents (organisation_id, location_id, agent_uid, name, api_key_hash, api_key_prefix, hostname, os_info, agent_version, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING')
                """;
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, orgId);
            ps.setLong(2, locationId);
            ps.setString(3, agentUid);
            ps.setString(4, name);
            ps.setString(5, apiKeyHash);
            ps.setString(6, apiKeyPrefix);
            ps.setString(7, hostname);
            ps.setString(8, osInfo);
            ps.setString(9, agentVersion);
            return ps;
        }, kh);
        return JdbcUtil.extractId(kh);
    }

    public List<MonitoringAgent> findAllByOrg(Long orgId) {
        return jdbc.query(BASE_SELECT + " WHERE a.organisation_id = ? ORDER BY a.created_at DESC", MAPPER, orgId);
    }

    public List<MonitoringAgent> findAll() {
        return jdbc.query(BASE_SELECT + " ORDER BY a.id ASC", MAPPER);
    }

    public Optional<MonitoringAgent> findByIdAndOrg(Long id, Long orgId) {
        return jdbc.query(BASE_SELECT + " WHERE a.id = ? AND a.organisation_id = ?", MAPPER, id, orgId)
                .stream().findFirst();
    }

    public Optional<MonitoringAgent> findByKeyPrefix(String prefix) {
        return jdbc.query(BASE_SELECT + " WHERE a.api_key_prefix = ?", MAPPER, prefix)
                .stream().findFirst();
    }

    public void updateHeartbeat(Long agentId, String hostname, String osInfo, String agentVersion,
                                String lastIp, int queuedEventsCount, int activeThreads, Instant heartbeatAt) {
        jdbc.update("""
                UPDATE monitoring_agents
                SET status = 'ONLINE',
                    hostname = COALESCE(?, hostname),
                    os_info = COALESCE(?, os_info),
                    agent_version = COALESCE(?, agent_version),
                    last_ip = COALESCE(?, last_ip),
                    queued_events_count = ?,
                    active_threads = ?,
                    last_heartbeat_at = ?
                WHERE id = ?
                """, hostname, osInfo, agentVersion, lastIp, queuedEventsCount, activeThreads,
                JdbcUtil.toTimestamp(heartbeatAt), agentId);
    }

    public void updateStatus(Long agentId, String status) {
        jdbc.update("UPDATE monitoring_agents SET status = ? WHERE id = ?", status, agentId);
    }

    public int deleteByIdAndOrg(Long id, Long orgId) {
        return jdbc.update("DELETE FROM monitoring_agents WHERE id = ? AND organisation_id = ?", id, orgId);
    }
}
