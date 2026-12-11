package com.akoma.config;

import com.akoma.exception.SetupException;
import io.github.cdimascio.dotenv.Dotenv;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/** Connection settings from .env (or from real environment variables). */
public record DatabaseConfig(String url, String user, String password) {

    private static final String URL_KEY = "DB_URL";
    private static final String USER_KEY = "DB_USER";
    private static final String PASSWORD_KEY = "DB_PASSWORD";
    private static final Dotenv ENV = Dotenv.configure().ignoreIfMissing().load();

    /** True when all three settings are present, so tests can fail with a clear message. */
    public static boolean isConfigured() {
        return isSet(URL_KEY) && isSet(USER_KEY) && isSet(PASSWORD_KEY);
    }

    /** Reads the settings, or throws {@link SetupException} naming the first missing one. */
    public static DatabaseConfig load() {
        return new DatabaseConfig(require(URL_KEY), require(USER_KEY), require(PASSWORD_KEY));
    }

    public Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    /** Leaves the password out so it never reaches logs. */
    @Override
    public String toString() {
        return "DatabaseConfig[url=" + url + ", user=" + user + "]";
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
