package com.akoma.rules;

import com.akoma.TestDatabase;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tries what the schema must allow or refuse, against the seeded database (sql/schema.sql then
 * sql/seed.sql). Each case runs in a transaction that is rolled back. Every statement is fixed
 * SQL text from the constants below: no value is pasted into a statement at run time.
 */
@Tag("database")
class BusinessRulesTest {

    // Seeded rows the cases refer to (see sql/seed.sql). Booking 86 is one of the 8 on the
    // full Strength class; booking 6 is Kwame's Pilates booking on 4 Feb.
    private static final String STRENGTH_FEB_7 =
            "(SELECT session_id FROM class_session WHERE starts_at = '2025-02-07 12:00+00')";
    private static final String PILATES_FEB_4 =
            "(SELECT session_id FROM class_session WHERE starts_at = '2025-02-04 12:00+00')";
    private static final String AMA = "(SELECT member_id FROM member "
            + "WHERE email = 'ama.d@example.com')";
    private static final String DANIEL = "(SELECT trainer_id FROM trainer "
            + "WHERE display_name = 'Daniel K.')";
    private static final String COMFORT = "(SELECT trainer_id FROM trainer "
            + "WHERE display_name = 'Comfort A.')";

    private static final String ESI_Q_BOOKS_STRENGTH = "INSERT INTO booking (member_id, "
            + "session_id) VALUES ((SELECT member_id FROM member "
            + "WHERE email = 'esi.q@example.com'), " + STRENGTH_FEB_7 + ")";
    private static final String KWAME_BOOKS_PILATES = "INSERT INTO booking (member_id, "
            + "session_id) VALUES ((SELECT member_id FROM member "
            + "WHERE email = 'kwame.o@example.com'), " + PILATES_FEB_4 + ")";
    private static final String KWAME_IN_CAPITALS_BOOKS_PILATES = "INSERT INTO booking "
            + "(member_id, session_id) VALUES ((SELECT member_id FROM member "
            + "WHERE email = 'KWAME.O@example.com'), " + PILATES_FEB_4 + ")";
    private static final String CANCEL_BOOKING_86 =
            "UPDATE booking SET status = 'CANCELLED', cancelled_at = now() WHERE booking_id = 86";
    private static final String CANCEL_BOOKING_6 =
            "UPDATE booking SET status = 'CANCELLED', cancelled_at = now() WHERE booking_id = 6";

    private static final String VIRTUAL_SESSION_COLUMNS = "INSERT INTO class_session "
            + "(class_type_id, trainer_id, starts_at, ends_at, capacity, delivery_mode, "
            + "meeting_url) VALUES (1, ";
    private static final String VIRTUAL_ONE_PLACE = VIRTUAL_SESSION_COLUMNS + DANIEL
            + ", '2025-03-03 07:00+00', '2025-03-03 08:00+00', 1, 'VIRTUAL', "
            + "'https://meet.example/x')";
    private static final String VIRTUAL_WITH_DANIEL = VIRTUAL_SESSION_COLUMNS + DANIEL
            + ", '2025-03-03 07:00+00', '2025-03-03 08:00+00', 20, 'VIRTUAL', "
            + "'https://meet.example/a')";
    private static final String VIRTUAL_WITH_COMFORT = VIRTUAL_SESSION_COLUMNS + COMFORT
            + ", '2025-03-03 07:00+00', '2025-03-03 08:00+00', 20, 'VIRTUAL', "
            + "'https://meet.example/b')";

    private static Connection connection;

    /** One check: refusedWith is part of the expected error, or null when it must be allowed. */
    record Case(String name, String refusedWith, List<String> statements) {

        @Override
        public String toString() {
            return name;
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
    void ruleHolds(Case check) throws SQLException {
        RolledBack.Outcome outcome = RolledBack.run(connection, check.statements());

        if (check.refusedWith() == null) {
            assertFalse(outcome.refused(), () -> "refused: " + outcome.refusal());
        } else {
            assertTrue(outcome.refused(), "was allowed");
            assertTrue(outcome.refusal().contains(check.refusedWith()), outcome.refusal());
        }
    }

    @Test
    void auditLogNamesTheStaffMemberWhoMadeTheChange() throws SQLException {
        RolledBack.Outcome outcome = RolledBack.run(connection, List.of(
                "SELECT set_config('app.staff_id', '2', true)",
                "UPDATE booking SET status = 'CANCELLED', cancelled_at = now() "
                        + "WHERE booking_id = 30",
                "SELECT a.new_data ->> 'status' || ' by ' || s.full_name FROM audit_log a "
                        + "JOIN staff s ON s.staff_id = a.changed_by_staff_id "
                        + "ORDER BY a.audit_id DESC LIMIT 1"));

        assertEquals("CANCELLED by Esi", outcome.value());
    }

    static Stream<Case> cases() {
        return Stream.of(
                refused("a 9th booking on a full 8-place session", "is full",
                        ESI_Q_BOOKS_STRENGTH),
                allowed("cancelling a place frees it for a new booking",
                        CANCEL_BOOKING_86, ESI_Q_BOOKS_STRENGTH),
                refused("re-activating a cancelled booking on a full session", "is full",
                        CANCEL_BOOKING_86, ESI_Q_BOOKS_STRENGTH,
                        "UPDATE booking SET status = 'BOOKED', cancelled_at = NULL "
                                + "WHERE booking_id = 86"),
                refused("moving a booking into a full session", "is full",
                        "UPDATE booking SET session_id = " + STRENGTH_FEB_7
                                + " WHERE booking_id = 1"),
                allowed("marking attendance on a full session",
                        "UPDATE booking SET status = 'ATTENDED' WHERE booking_id = 86"),
                refused("the same member twice in one session, any email case",
                        "booking_one_active_per_member", KWAME_IN_CAPITALS_BOOKS_PILATES),
                allowed("rebooking after cancelling", CANCEL_BOOKING_6, KWAME_BOOKS_PILATES),
                refused("CANCELLED without cancelled_at", "check constraint",
                        "UPDATE booking SET status = 'CANCELLED' WHERE booking_id = 6"),
                refused("capacity below the places already taken", "already has 8",
                        "UPDATE class_session SET capacity = 7 WHERE session_id = "
                                + STRENGTH_FEB_7),
                refused("capacity above the room's size", "exceeds the room",
                        "UPDATE class_session SET capacity = 11 WHERE session_id = "
                                + STRENGTH_FEB_7),
                refused("an email that differs only in case", "member_email_key",
                        "INSERT INTO member (full_name, email, joined_on) "
                                + "VALUES ('X', 'AMA.D@EXAMPLE.COM', '2025-02-01')"),
                refused("two plans at once for one member", "exclusion",
                        "INSERT INTO membership (member_id, plan_id, valid_from, "
                                + "changed_by_staff_id) VALUES (" + AMA
                                + ", 1, '2025-02-15', 1)"),
                allowed("closing a plan and opening the next",
                        "UPDATE membership SET valid_to = '2025-03-01' WHERE member_id = "
                                + AMA + " AND valid_to IS NULL",
                        "INSERT INTO membership (member_id, plan_id, valid_from, "
                                + "changed_by_staff_id) VALUES (" + AMA
                                + ", 1, '2025-03-01', 2)"),
                refused("two prices at once for one plan", "exclusion",
                        "INSERT INTO plan_price (plan_id, price_ghs, valid_from, set_by_staff_id) "
                                + "VALUES (1, 250, '2025-03-01', 1)"),
                refused("a trainer leading two overlapping sessions", "exclusion",
                        "INSERT INTO class_session (class_type_id, trainer_id, room_id, "
                                + "starts_at, ends_at, capacity) SELECT class_type_id, "
                                + "trainer_id, 3, starts_at + interval '30 min', "
                                + "ends_at + interval '30 min', 8 FROM class_session "
                                + "WHERE session_id = " + STRENGTH_FEB_7),
                refused("a room hosting two overlapping sessions", "exclusion",
                        "INSERT INTO class_session (class_type_id, trainer_id, room_id, "
                                + "starts_at, ends_at, capacity) SELECT class_type_id, "
                                + DANIEL + ", room_id, starts_at, ends_at, 8 "
                                + "FROM class_session WHERE session_id = " + STRENGTH_FEB_7),
                refused("a virtual session past its capacity", "is full",
                        VIRTUAL_ONE_PLACE,
                        "INSERT INTO booking (member_id, session_id) "
                                + "VALUES (1, currval('class_session_session_id_seq'))",
                        "INSERT INTO booking (member_id, session_id) "
                                + "VALUES (2, currval('class_session_session_id_seq'))"),
                allowed("two virtual sessions at the same time (no room to clash)",
                        VIRTUAL_WITH_DANIEL, VIRTUAL_WITH_COMFORT),
                refused("a virtual session with a room", "check constraint",
                        "INSERT INTO class_session (class_type_id, trainer_id, room_id, "
                                + "starts_at, ends_at, capacity, delivery_mode, meeting_url) "
                                + "VALUES (1, " + DANIEL + ", 1, '2025-03-03 07:00+00', "
                                + "'2025-03-03 08:00+00', 5, 'VIRTUAL', 'https://meet.example/x')"),
                refused("an in-person session without a room", "check constraint",
                        "INSERT INTO class_session (class_type_id, trainer_id, starts_at, "
                                + "ends_at, capacity) VALUES (1, " + DANIEL
                                + ", '2025-03-03 07:00+00', '2025-03-03 08:00+00', 5)"),
                refused("deleting a booking", "cancel the booking",
                        "DELETE FROM booking WHERE booking_id = 1"),
                refused("deleting a member with history", "foreign key",
                        "DELETE FROM member WHERE member_id = 1"),
                refused("deleting plan history", "close the period",
                        "DELETE FROM membership WHERE membership_id = 1"),
                refused("editing the audit log", "append-only",
                        "UPDATE audit_log SET action = 'DELETE' WHERE audit_id = 1"));
    }

    private static Case allowed(String name, String... statements) {
        return new Case("allowed: " + name, null, List.of(statements));
    }

    private static Case refused(String name, String refusedWith, String... statements) {
        return new Case("refused: " + name, refusedWith, List.of(statements));
    }
}
