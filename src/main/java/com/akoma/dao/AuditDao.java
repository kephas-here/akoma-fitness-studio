package com.akoma.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Reads the audit log that the database triggers write. */
public class AuditDao {

    /**
     * One audit row. {@code status} is null for tables without one; {@code changedBy} is
     * null for changes the system made (the seed load).
     */
    public record Entry(long auditId, String tableName, String rowKey, String action,
                        String status, String changedBy) {
    }

    private final Connection connection;

    public AuditDao(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "connection");
    }

    /** The newest audit id so far, or 0 when the log is empty. */
    public long latestId() throws SQLException {
        String sql = "SELECT coalesce(max(audit_id), 0) FROM audit_log";
        try (PreparedStatement ps = connection.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            JdbcRows.requireRow(rs, "latest audit id");
            return rs.getLong(1);
        }
    }

    /** Every entry written after {@code auditId}, oldest first. */
    public List<Entry> writtenAfter(long auditId) throws SQLException {
        String sql = "SELECT a.audit_id, a.table_name, a.row_pk, a.action, "
                + "a.new_data ->> 'status' AS status, s.full_name AS changed_by "
                + "FROM audit_log a "
                + "LEFT JOIN staff s ON s.staff_id = a.changed_by_staff_id "
                + "WHERE a.audit_id > ? ORDER BY a.audit_id";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, auditId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Entry> entries = new ArrayList<>();
                while (rs.next()) {
                    entries.add(new Entry(
                            rs.getLong("audit_id"),
                            rs.getString("table_name"),
                            rs.getString("row_pk"),
                            rs.getString("action"),
                            rs.getString("status"),
                            rs.getString("changed_by")));
                }
                return entries;
            }
        }
    }
}
