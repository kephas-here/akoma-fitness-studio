package com.akoma;

import com.akoma.config.DatabaseConfig;

import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.fail;

/** Connects tests tagged "database" to the database in .env, or fails saying how to skip them. */
public final class TestDatabase {

    private TestDatabase() {
    }

    public static Connection connect() throws SQLException {
        if (!DatabaseConfig.isConfigured()) {
            fail("DB_URL, DB_USER and DB_PASSWORD are not set: create .env, "
                    + "or run mvn test -DexcludedGroups=database to leave these tests out");
        }
        return DatabaseConfig.load().connect();
    }
}
