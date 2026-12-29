package com.pulsyn.repository;

import org.springframework.jdbc.support.KeyHolder;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;

public final class JdbcUtil {
    private JdbcUtil() {}

    public static Long extractId(KeyHolder kh) {
        Map<String, Object> keys = kh.getKeys();
        if (keys != null && !keys.isEmpty()) {
            for (var e : keys.entrySet()) {
                if ("id".equalsIgnoreCase(e.getKey()) && e.getValue() instanceof Number n) {
                    return n.longValue();
                }
            }
            Object first = keys.values().iterator().next();
            if (first instanceof Number n) {
                return n.longValue();
            }
        }
        Number key = kh.getKey();
        if (key == null) {
            throw new IllegalStateException("No generated primary key returned by database.");
        }
        return key.longValue();
    }

    public static Timestamp toTimestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    public static Instant toInstant(ResultSet rs, String col) throws SQLException {
        Timestamp ts = rs.getTimestamp(col);
        return ts == null ? null : ts.toInstant();
    }

    public static Integer getNullableInt(ResultSet rs, String col) throws SQLException {
        int val = rs.getInt(col);
        return rs.wasNull() ? null : val;
    }

    public static Long getNullableLong(ResultSet rs, String col) throws SQLException {
        long val = rs.getLong(col);
        return rs.wasNull() ? null : val;
    }

    public static BigDecimal getNullableDecimal(ResultSet rs, String col) throws SQLException {
        return rs.getBigDecimal(col);
    }
}
