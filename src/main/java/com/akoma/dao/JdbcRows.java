package com.akoma.dao;

import java.sql.ResultSet;
import java.sql.SQLException;

/** Shared row check for statements that must return exactly one row. */
final class JdbcRows {

    private JdbcRows() {
    }

    /** Moves to the first row, or fails naming the statement that returned none. */
    static void requireRow(ResultSet rs, String statement) throws SQLException {
        if (!rs.next()) {
            throw new SQLException(statement + " returned no row");
        }
    }
}
