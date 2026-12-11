package com.akoma.db;

import com.akoma.exception.SetupException;
import io.github.cdimascio.dotenv.Dotenv;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/** Reads DB_URL, DB_USER and DB_PASSWORD from .env (or from real environment variables). */
public final class Database {

    private static final Dotenv ENV = Dotenv.configure().ignoreIfMissing().load();

    private Database() {
    }

    /** True when all three settings are present, so tests can skip without a database. */
    public static boolean isConfigured() {
        return isSet("DB_URL") && isSet("DB_USER") && isSet("DB_PASSWORD");
    }

    public static Connection connect() throws SQLException {
        return DriverManager.getConnection(
                require("DB_URL"), require("DB_USER"), require("DB_PASSWORD"));
    }

    /** Names the staff member for the audit log, for the current transaction only. */
    public static void actAs(Connection connection, int staffId) throws SQLException {
        String sql = "SELECT set_config('app.staff_id', ?, true)";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, Integer.toString(staffId));
            ps.execute();
        }
    }

    private static boolean isSet(String key) {
        String value = ENV.get(key);
        return value != null && !value.isBlank();
    }

    private static String require(String key) {
        if (!isSet(key)) {
            throw new SetupException(
                    key + " is not set: copy .env.example to .env and fill it in.");
        }
        return ENV.get(key);
    }
}
