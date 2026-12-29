package com.pulsyn.repository;

import com.pulsyn.model.UserAccount;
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
public class UserRepository {

    private final JdbcTemplate jdbc;

    private static final RowMapper<UserAccount> MAPPER = (rs, i) -> new UserAccount(
            rs.getLong("id"),
            rs.getLong("organisation_id"),
            rs.getString("email"),
            rs.getString("full_name"),
            rs.getString("password_hash"),
            rs.getString("role"),
            rs.getBoolean("active"),
            JdbcUtil.toInstant(rs, "last_login_at"),
            JdbcUtil.toInstant(rs, "created_at"),
            JdbcUtil.toInstant(rs, "updated_at")
    );

    public UserRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Long create(Long orgId, String email, String fullName, String passwordHash, String role) {
        String sql = "INSERT INTO users (organisation_id, email, full_name, password_hash, role) VALUES (?, ?, ?, ?, ?)";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, orgId);
            ps.setString(2, email);
            ps.setString(3, fullName);
            ps.setString(4, passwordHash);
            ps.setString(5, role);
            return ps;
        }, kh);
        return JdbcUtil.extractId(kh);
    }

    public Optional<UserAccount> findByEmail(String email) {
        List<UserAccount> rows = jdbc.query("SELECT * FROM users WHERE LOWER(email) = LOWER(?)", MAPPER, email);
        return rows.stream().findFirst();
    }

    public Optional<UserAccount> findByIdAndOrg(Long id, Long orgId) {
        List<UserAccount> rows = jdbc.query("SELECT * FROM users WHERE id = ? AND organisation_id = ?", MAPPER, id, orgId);
        return rows.stream().findFirst();
    }

    public List<UserAccount> findAllByOrg(Long orgId) {
        return jdbc.query("SELECT * FROM users WHERE organisation_id = ? ORDER BY created_at ASC", MAPPER, orgId);
    }

    public boolean existsByEmail(String email) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE LOWER(email) = LOWER(?)", Integer.class, email);
        return count != null && count > 0;
    }

    public void updateLastLogin(Long userId, Instant at) {
        jdbc.update("UPDATE users SET last_login_at = ? WHERE id = ?", JdbcUtil.toTimestamp(at), userId);
    }
}
