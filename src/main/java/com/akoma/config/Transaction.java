package com.akoma.config;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Objects;

/**
 * One database connection with a transaction open. Use it in try-with-resources: closing it
 * rolls back anything not committed, then closes the connection.
 */
public final class Transaction implements AutoCloseable {

    private final Connection connection;

    private Transaction(Connection connection) {
        this.connection = connection;
    }

    /** Opens a transaction using the settings in .env. */
    public static Transaction begin() throws SQLException {
        return begin(DatabaseConfig.load());
    }

    public static Transaction begin(DatabaseConfig config) throws SQLException {
        Connection connection = Objects.requireNonNull(config, "config").connect();
        try {
            connection.setAutoCommit(false);
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return new Transaction(connection);
    }

    public Connection connection() {
        return connection;
    }

    public void commit() throws SQLException {
        connection.commit();
    }

    public void rollback() throws SQLException {
        connection.rollback();
    }

    /** Names the staff member for the audit log, for this transaction only. */
    public void actAs(int staffId) throws SQLException {
        String sql = "SELECT set_config('app.staff_id', ?, true)";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, Integer.toString(staffId));
            ps.execute();
        }
    }

    @Override
    public void close() throws SQLException {
        try {
            if (!connection.isClosed()) {
                connection.rollback();
            }
        } finally {
            connection.close();
        }
    }
}
