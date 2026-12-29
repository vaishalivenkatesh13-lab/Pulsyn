package com.pulsyn.repository;

import com.pulsyn.model.Organisation;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;

@Repository
public class OrganisationRepository {

    private final JdbcTemplate jdbc;

    private static final RowMapper<Organisation> MAPPER = (rs, i) -> new Organisation(
            rs.getLong("id"),
            rs.getString("name"),
            rs.getString("slug"),
            rs.getString("plan_tier"),
            rs.getString("timezone"),
            rs.getInt("incident_failure_threshold"),
            rs.getInt("incident_recovery_threshold"),
            rs.getInt("agent_offline_seconds"),
            rs.getBoolean("demo_data_enabled"),
            JdbcUtil.toInstant(rs, "created_at"),
            JdbcUtil.toInstant(rs, "updated_at")
    );

    public OrganisationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Long create(String name, String slug, String timezone) {
        String sql = "INSERT INTO organisations (name, slug, timezone) VALUES (?, ?, ?)";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, name);
            ps.setString(2, slug);
            ps.setString(3, timezone);
            return ps;
        }, kh);
        return JdbcUtil.extractId(kh);
    }

    public Optional<Organisation> findById(Long id) {
        List<Organisation> rows = jdbc.query("SELECT * FROM organisations WHERE id = ?", MAPPER, id);
        return rows.stream().findFirst();
    }

    public List<Organisation> findAll() {
        return jdbc.query("SELECT * FROM organisations ORDER BY id ASC", MAPPER);
    }

    public boolean existsBySlug(String slug) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM organisations WHERE slug = ?", Integer.class, slug);
        return count != null && count > 0;
    }

    public void updateSettings(Long id, String name, String timezone, int failureThreshold, int recoveryThreshold, int agentOfflineSeconds) {
        jdbc.update(
                "UPDATE organisations SET name = ?, timezone = ?, incident_failure_threshold = ?, incident_recovery_threshold = ?, agent_offline_seconds = ? WHERE id = ?",
                name, timezone, failureThreshold, recoveryThreshold, agentOfflineSeconds, id
        );
    }

    public void setDemoDataEnabled(Long id, boolean enabled) {
        jdbc.update("UPDATE organisations SET demo_data_enabled = ? WHERE id = ?", enabled, id);
    }
}
