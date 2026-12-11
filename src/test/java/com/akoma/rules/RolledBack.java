package com.akoma.rules;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/** Runs fixed SQL in a transaction that is always rolled back, so a check never changes data. */
final class RolledBack {

    /** Lets the admin login switch into the studio roles; undone by the rollback. */
    private static final String GRANT_ROLES_FOR_THIS_TRANSACTION =
            "GRANT akoma_owner, akoma_front_desk, akoma_trainer, akoma_reporting "
                    + "TO CURRENT_USER WITH SET TRUE, INHERIT FALSE";

    /**
     * What the database did. {@code refusal} is its error message, or null when every statement
     * ran; {@code value} is the first column of the last row a statement returned.
     */
    record Outcome(String refusal, String value) {

        boolean refused() {
            return refusal != null;
        }
    }

    private RolledBack() {
    }

    static Outcome run(Connection connection, List<String> statements) throws SQLException {
        return run(connection, null, statements);
    }

    /** Runs the statements as {@code role}, or as the login when {@code role} is null. */
    static Outcome run(Connection connection, String role, List<String> statements)
            throws SQLException {
        connection.setAutoCommit(false);
        try {
            if (role != null) {
                actAsRole(connection, role);
            }
            return execute(connection, statements);
        } finally {
            connection.rollback();
        }
    }

    private static void actAsRole(Connection connection, String role) throws SQLException {
        try (Statement grant = connection.createStatement();
             PreparedStatement setRole =
                     connection.prepareStatement("SELECT set_config('role', ?, true)")) {
            grant.execute(GRANT_ROLES_FOR_THIS_TRANSACTION);
            setRole.setString(1, role);
            setRole.execute();
        }
    }

    // Only statement failures count as refusals; setting up the role above must succeed.
    private static Outcome execute(Connection connection, List<String> statements) {
        String value = null;
        try (Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                if (statement.execute(sql)) {
                    try (ResultSet rs = statement.getResultSet()) {
                        value = rs.next() ? rs.getString(1) : null;
                    }
                }
            }
            return new Outcome(null, value);
        } catch (SQLException e) {
            return new Outcome(e.getMessage(), null);
        }
    }
}
