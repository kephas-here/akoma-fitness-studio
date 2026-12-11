package com.akoma.rules;

import com.akoma.TestDatabase;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks the least-privilege roles in sql/roles.sql: each case runs as one role, in a
 * transaction that is rolled back. Needs sql/schema.sql, sql/seed.sql and sql/roles.sql loaded,
 * and a login that may grant the roles (the database owner). The SQL is fixed text built only
 * from the constants below; no outside input reaches it.
 */
@Tag("database")
class RoleAccessTest {

    private static final String OWNER = "akoma_owner";
    private static final String FRONT_DESK = "akoma_front_desk";
    private static final String TRAINER = "akoma_trainer";
    private static final String REPORTING = "akoma_reporting";

    private static final String DENIED = "permission denied";
    /**
     * Maven sets akoma.sql.dir to the project's sql folder (pom.xml, surefire), so the file is
     * found whatever the working directory. The fallback serves an IDE run from the project root.
     */
    private static final Path QUERIES =
            Path.of(System.getProperty("akoma.sql.dir", "sql"), "queries.sql");
    private static final String STRENGTH_FEB_7 =
            "(SELECT session_id FROM class_session WHERE starts_at = '2025-02-07 12:00+00')";
    private static final String PILATES_FEB_24 =
            "(SELECT session_id FROM class_session WHERE starts_at = '2025-02-24 07:00+00')";
    private static final String COUNT_HEALTH_NOTES =
            "SELECT count(*) FROM member_note WHERE category = 'HEALTH'";
    private static final String CANCEL_BOOKING_86 =
            "UPDATE booking SET status = 'CANCELLED', cancelled_at = now() WHERE booking_id = 86";

    private static Connection connection;

    /**
     * One check. Allowed when refusedWith is null, and then the last value read must equal
     * expectedValue when that is set; otherwise refused with an error containing refusedWith.
     */
    record Case(String role, String name, String refusedWith, String expectedValue,
                List<String> statements) {

        @Override
        public String toString() {
            return role.replace("akoma_", "") + ": " + name;
        }
    }

    @BeforeAll
    static void connect() throws SQLException {
        connection = TestDatabase.connect();
    }

    @AfterAll
    static void close() throws SQLException {
        if (connection != null) {
            connection.close();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void roleGetsOnlyWhatItNeeds(Case check) throws SQLException {
        RolledBack.Outcome outcome = RolledBack.run(connection, check.role(), check.statements());

        if (check.refusedWith() == null) {
            assertFalse(outcome.refused(), () -> "refused: " + outcome.refusal());
            if (check.expectedValue() != null) {
                assertEquals(check.expectedValue(), outcome.value());
            }
        } else {
            assertTrue(outcome.refused(), "was allowed");
            assertTrue(outcome.refusal().contains(check.refusedWith()), outcome.refusal());
        }
    }

    @Test
    void frontDeskChangesAreStillAuditedWithTheirName() throws SQLException {
        RolledBack.Outcome outcome = RolledBack.run(connection, FRONT_DESK, List.of(
                "SELECT set_config('app.staff_id', '2', true)",
                "UPDATE booking SET status = 'CANCELLED', cancelled_at = now() "
                        + "WHERE booking_id = 30",
                "RESET ROLE",
                "SELECT a.new_data ->> 'status' || ' by ' || s.full_name FROM audit_log a "
                        + "JOIN staff s ON s.staff_id = a.changed_by_staff_id "
                        + "ORDER BY a.audit_id DESC LIMIT 1"));

        assertEquals("CANCELLED by Esi", outcome.value());
    }

    static Stream<Case> cases() throws IOException {
        String queries = Files.readString(QUERIES);
        String question1 = between(queries, "-- Q1.", "-- Q2.");
        String question2 = between(queries, "-- Q2.", "-- Q3.");
        String questions3To5 = between(queries, "-- Q3.", null);
        return Stream.of(
                allowed(FRONT_DESK, "book a member (the capacity rule still runs)",
                        "INSERT INTO booking (member_id, session_id) VALUES (1, "
                                + PILATES_FEB_24 + ")"),
                refused(FRONT_DESK, "overbook a full class", "is full",
                        "INSERT INTO booking (member_id, session_id) VALUES (7, "
                                + STRENGTH_FEB_7 + ")"),
                allowed(FRONT_DESK, "cancel a booking", CANCEL_BOOKING_86),
                allowed(FRONT_DESK, "read member contact details",
                        "SELECT email, phone FROM member WHERE member_id = 1"),
                allowed(FRONT_DESK, "record a plan change",
                        "UPDATE membership SET valid_to = '2025-03-01' "
                                + "WHERE member_id = 1 AND valid_to IS NULL",
                        "INSERT INTO membership (member_id, plan_id, valid_from, "
                                + "changed_by_staff_id) VALUES (1, 2, '2025-03-01', 2)"),
                reads(FRONT_DESK, "sees none of the 3 health notes", "0", COUNT_HEALTH_NOTES),
                reads(FRONT_DESK, "sees the 3 other notes", "3",
                        "SELECT count(*) FROM member_note WHERE category <> 'HEALTH'"),
                refused(FRONT_DESK, "delete a booking", DENIED,
                        "DELETE FROM booking WHERE booking_id = 1"),
                refused(FRONT_DESK, "delete a member", DENIED,
                        "DELETE FROM member WHERE member_id = 1"),
                refused(FRONT_DESK, "change a price", DENIED,
                        "UPDATE plan_price SET price_ghs = 1 WHERE plan_id = 1"),
                refused(FRONT_DESK, "change a session's capacity", DENIED,
                        "UPDATE class_session SET capacity = 20 WHERE session_id = 1"),
                refused(FRONT_DESK, "read the audit log", DENIED,
                        "SELECT * FROM audit_log LIMIT 1"),
                refused(FRONT_DESK, "forge an audit entry", DENIED,
                        "INSERT INTO audit_log (table_name, row_pk, action) "
                                + "VALUES ('booking', '1', 'DELETE')"),
                allowed(FRONT_DESK, "answer Q3 to Q5", questions3To5),

                allowed(TRAINER, "see who is booked, by name",
                        "SELECT m.full_name FROM booking b JOIN member m USING (member_id) "
                                + "WHERE b.session_id = " + STRENGTH_FEB_7),
                allowed(TRAINER, "mark attendance",
                        "UPDATE booking SET status = 'ATTENDED' WHERE booking_id = 86"),
                reads(TRAINER, "sees the 3 health notes", "3", COUNT_HEALTH_NOTES),
                refused(TRAINER, "read member emails", DENIED, "SELECT email FROM member"),
                refused(TRAINER, "book a member", DENIED,
                        "INSERT INTO booking (member_id, session_id) VALUES (1, "
                                + PILATES_FEB_24 + ")"),
                refused(TRAINER, "cancel a booking", DENIED, CANCEL_BOOKING_86),
                refused(TRAINER, "read prices", DENIED, "SELECT * FROM plan_price"),
                refused(TRAINER, "read plan history", DENIED, "SELECT * FROM membership"),

                allowed(REPORTING, "answer Q1 (how full each class was)", question1),
                allowed(REPORTING, "answer Q2 (most-booked trainers)", question2),
                refused(REPORTING, "change any data", DENIED,
                        "UPDATE booking SET status = 'ATTENDED' WHERE booking_id = 1"),
                refused(REPORTING, "read contact details", DENIED, "SELECT phone FROM member"),
                refused(REPORTING, "read notes", DENIED, "SELECT * FROM member_note"),

                allowed(OWNER, "change a price (close the old period, open a new one)",
                        "UPDATE plan_price SET valid_to = '2025-03-01' "
                                + "WHERE plan_id = 1 AND valid_to IS NULL",
                        "INSERT INTO plan_price (plan_id, price_ghs, valid_from, "
                                + "set_by_staff_id) VALUES (1, 220, '2025-03-01', 1)"),
                allowed(OWNER, "read the audit log", "SELECT count(*) FROM audit_log"),
                reads(OWNER, "sees the 3 health notes", "3", COUNT_HEALTH_NOTES),
                refused(OWNER, "edit the audit log", DENIED,
                        "UPDATE audit_log SET action = 'DELETE' WHERE audit_id = 1"),
                refused(OWNER, "delete a booking", "cancel the booking",
                        "DELETE FROM booking WHERE booking_id = 1"));
    }

    private static Case allowed(String role, String name, String... statements) {
        return new Case(role, "may " + name, null, null, List.of(statements));
    }

    private static Case reads(String role, String name, String expected, String query) {
        return new Case(role, name, null, expected, List.of(query));
    }

    private static Case refused(String role, String name, String refusedWith,
                                String... statements) {
        return new Case(role, "may not " + name, refusedWith, null, List.of(statements));
    }

    /** The text of sql/queries.sql from one question's heading up to the next one asked for. */
    private static String between(String text, String fromHeading, String toHeading) {
        int start = text.indexOf(fromHeading);
        int end = toHeading == null ? text.length() : text.indexOf(toHeading);
        if (start < 0 || end < start) {
            throw new IllegalStateException(QUERIES + " no longer has the heading " + fromHeading);
        }
        return text.substring(start, end);
    }
}
