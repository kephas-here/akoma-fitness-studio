package com.akoma.db;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Properties;

/** Connects using the DATABASE_URL environment variable (JDBC or postgresql:// form). */
public final class Database {

    private Database() {
    }

    public static Connection connect() throws SQLException {
        String raw = System.getenv("DATABASE_URL");
        if (raw == null || raw.isBlank()) {
            throw new IllegalStateException("Set the DATABASE_URL environment variable.");
        }
        if (raw.startsWith("jdbc:")) {
            return DriverManager.getConnection(raw);
        }

        URI uri = URI.create(raw);
        Properties props = new Properties();
        if (uri.getRawUserInfo() != null) {
            String[] user = uri.getRawUserInfo().split(":", 2);
            props.setProperty("user", decode(user[0]));
            if (user.length == 2) {
                props.setProperty("password", decode(user[1]));
            }
        }
        if (uri.getRawQuery() != null) {
            for (String pair : uri.getRawQuery().split("&")) {
                String[] kv = pair.split("=", 2);
                if (kv.length == 2 && kv[0].equals("sslmode")) {
                    props.setProperty("sslmode", decode(kv[1]));
                } else if (kv.length == 2 && kv[0].equals("channel_binding")) {
                    props.setProperty("channelBinding", decode(kv[1]));
                }
            }
        }
        String port = uri.getPort() == -1 ? "" : ":" + uri.getPort();
        return DriverManager.getConnection("jdbc:postgresql://" + uri.getHost() + port + uri.getRawPath(), props);
    }

    /** Names the staff member for the audit log, for the current transaction only. */
    public static void actAs(Connection connection, int staffId) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT set_config('app.staff_id', ?, true)")) {
            ps.setString(1, Integer.toString(staffId));
            ps.execute();
        }
    }

    private static String decode(String s) {
        return URLDecoder.decode(s, StandardCharsets.UTF_8);
    }
}
