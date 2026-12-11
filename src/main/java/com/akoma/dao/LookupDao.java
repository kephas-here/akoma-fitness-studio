package com.akoma.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Optional;

/** Finds staff and sessions by the names and times people use for them. */
public class LookupDao {

    private final Connection connection;

    public LookupDao(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "connection");
    }

    public Optional<Integer> staffIdByName(String fullName) throws SQLException {
        return firstInt("SELECT staff_id FROM staff WHERE full_name = ?", fullName);
    }

    public Optional<Integer> sessionIdAt(String className, OffsetDateTime startsAt)
            throws SQLException {
        String sql = "SELECT cs.session_id FROM class_session cs "
                + "JOIN class_type ct ON ct.class_type_id = cs.class_type_id "
                + "WHERE ct.name = ? AND cs.starts_at = ?";
        return firstInt(sql, className, startsAt);
    }

    public Optional<Integer> capacityOf(int sessionId) throws SQLException {
        return firstInt("SELECT capacity FROM class_session WHERE session_id = ?", sessionId);
    }

    private Optional<Integer> firstInt(String sql, Object... parameters) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            for (int index = 0; index < parameters.length; index++) {
                ps.setObject(index + 1, parameters[index]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getInt(1)) : Optional.empty();
            }
        }
    }
}
