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
    public record Entry(String tableName, String rowKey, String action, String status,
                        String changedBy) {
    }

    private final Connection connection;

    public AuditDao(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "connection");
    }

    // now() is fixed for the whole transaction, so this matches only rows written by it.
    public List<Entry> writtenInThisTransaction() throws SQLException {
        String sql = "SELECT a.table_name, a.row_pk, a.action, a.new_data ->> 'status', "
                + "s.full_name FROM audit_log a "
                + "LEFT JOIN staff s ON s.staff_id = a.changed_by_staff_id "
                + "WHERE a.changed_at = now() ORDER BY a.audit_id";
        try (PreparedStatement ps = connection.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<Entry> entries = new ArrayList<>();
            while (rs.next()) {
                entries.add(new Entry(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5)));
            }
            return entries;
        }
    }
}
