package com.pulsyn.repository;

import com.pulsyn.model.IncidentEvidence;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.Instant;
import java.util.List;

@Repository
public class IncidentEvidenceRepository {

    private final JdbcTemplate jdbc;

    private static final RowMapper<IncidentEvidence> MAPPER = (rs, i) -> new IncidentEvidence(
            rs.getLong("id"),
            rs.getLong("incident_id"),
            rs.getLong("organisation_id"),
            JdbcUtil.getNullableLong(rs, "probe_result_id"),
            rs.getString("evidence_type"),
            rs.getString("summary"),
            rs.getString("details_json"),
            JdbcUtil.toInstant(rs, "observed_at"),
            JdbcUtil.toInstant(rs, "created_at")
    );

    public IncidentEvidenceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void add(Long incidentId, Long orgId, Long probeResultId, String evidenceType,
                    String summary, String detailsJson, Instant observedAt) {
        jdbc.update(
                """
                INSERT INTO incident_evidence (incident_id, organisation_id, probe_result_id, evidence_type, summary, details_json, observed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                ps -> {
                    ps.setLong(1, incidentId);
                    ps.setLong(2, orgId);
                    if (probeResultId == null) ps.setNull(3, Types.BIGINT); else ps.setLong(3, probeResultId);
                    ps.setString(4, evidenceType);
                    ps.setString(5, summary.length() > 500 ? summary.substring(0, 500) : summary);
                    if (detailsJson == null) ps.setNull(6, Types.VARCHAR); else ps.setString(6, detailsJson);
                    ps.setTimestamp(7, JdbcUtil.toTimestamp(observedAt));
                }
        );
    }

    public List<IncidentEvidence> findByIncidentAndOrg(Long incidentId, Long orgId) {
        return jdbc.query(
                "SELECT * FROM incident_evidence WHERE incident_id = ? AND organisation_id = ? ORDER BY observed_at ASC, id ASC",
                MAPPER, incidentId, orgId
        );
    }
}
