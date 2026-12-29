package com.pulsyn.repository;

import com.pulsyn.model.Location;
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
public class LocationRepository {

    private final JdbcTemplate jdbc;

    private static final RowMapper<Location> MAPPER = (rs, i) -> new Location(
            rs.getLong("id"),
            rs.getLong("organisation_id"),
            rs.getString("name"),
            rs.getString("code"),
            rs.getString("city"),
            rs.getString("country"),
            rs.getString("address"),
            rs.getString("isp_name"),
            rs.getString("gateway_ip"),
            JdbcUtil.getNullableInt(rs, "expected_bandwidth_mbps"),
            rs.getString("status"),
            JdbcUtil.toInstant(rs, "created_at"),
            JdbcUtil.toInstant(rs, "updated_at")
    );

    public LocationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Long create(Long orgId, String name, String code, String city, String country,
                       String address, String ispName, String gatewayIp, Integer expectedBandwidthMbps) {
        String sql = """
                INSERT INTO locations (organisation_id, name, code, city, country, address, isp_name, gateway_ip, expected_bandwidth_mbps)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, orgId);
            ps.setString(2, name);
            ps.setString(3, code);
            ps.setString(4, city);
            ps.setString(5, country);
            ps.setString(6, address);
            ps.setString(7, ispName);
            ps.setString(8, gatewayIp);
            if (expectedBandwidthMbps == null) ps.setNull(9, java.sql.Types.INTEGER);
            else ps.setInt(9, expectedBandwidthMbps);
            return ps;
        }, kh);
        return JdbcUtil.extractId(kh);
    }

    public List<Location> findAllByOrg(Long orgId) {
        return jdbc.query("SELECT * FROM locations WHERE organisation_id = ? ORDER BY name ASC", MAPPER, orgId);
    }

    public Optional<Location> findByIdAndOrg(Long id, Long orgId) {
        List<Location> rows = jdbc.query("SELECT * FROM locations WHERE id = ? AND organisation_id = ?", MAPPER, id, orgId);
        return rows.stream().findFirst();
    }

    public int deleteByIdAndOrg(Long id, Long orgId) {
        return jdbc.update("DELETE FROM locations WHERE id = ? AND organisation_id = ?", id, orgId);
    }
}
