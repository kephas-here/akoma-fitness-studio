package com.akoma.dao;

import com.akoma.db.Database;
import com.akoma.model.Booking;
import com.akoma.model.BookingStatus;
import com.akoma.model.Member;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs the DAOs against the database in .env (after sql/schema.sql and sql/seed.sql). Each test
 * builds its own two-place sessions and members in a transaction that is rolled back, so the
 * data is unchanged and no test depends on another. Skipped when no database is configured.
 */
class DaoDatabaseTest {

    private static final OffsetDateTime FAR_FUTURE =
            OffsetDateTime.of(2030, 1, 7, 7, 0, 0, 0, ZoneOffset.UTC);

    private Connection connection;
    private MemberDao members;
    private BookingDao bookings;

    @BeforeEach
    void openTransaction() throws SQLException {
        assumeTrue(Database.isConfigured(), "DB_URL, DB_USER and DB_PASSWORD are not set");
        connection = Database.connect();
        connection.setAutoCommit(false);
        members = new MemberDao(connection);
        bookings = new BookingDao(connection);
    }

    @AfterEach
    void rollBack() throws SQLException {
        if (connection != null) {
            connection.rollback();
            connection.close();
        }
    }

    @Test
    void memberRoundTripFindsByEmailIgnoringCase() throws SQLException {
        Member created = newMember("test.one@example.com");

        assertEquals(created, members.findByEmail("TEST.ONE@EXAMPLE.COM").orElseThrow());
        assertTrue(members.update(created.withPhone("0555000111")));
        assertEquals("0555000111", members.findById(created.id()).orElseThrow().phone());
        assertTrue(members.delete(created.id()));
        assertTrue(members.findById(created.id()).isEmpty());
    }

    @Test
    void updatingAnUnsavedMemberFailsWithAClearMessage() {
        Member unsaved = Member.newMember("Not Saved", "not.saved@example.com", null, null);

        var thrown = assertThrows(NullPointerException.class, () -> members.update(unsaved));

        assertEquals("member id: only a saved member can be updated", thrown.getMessage());
    }

    @Test
    void bookingPastCapacityIsRefusedAsSessionFull() throws Exception {
        int session = newSession(FAR_FUTURE);
        bookings.book(newMember("a@example.com").id(), session);
        bookings.book(newMember("b@example.com").id(), session);
        int third = newMember("c@example.com").id();
        assertEquals(2, bookings.countActive(session));

        // A refused statement aborts the transaction, so nothing is queried after it.
        var refused = assertThrows(BookingRefusedException.class,
                () -> bookings.book(third, session));

        assertEquals(BookingRefusedException.Reason.SESSION_FULL, refused.reason());
    }

    @Test
    void bookingTheSameSessionTwiceIsRefusedAsAlreadyBooked() throws Exception {
        int session = newSession(FAR_FUTURE);
        int member = newMember("a@example.com").id();
        bookings.book(member, session);

        var refused = assertThrows(BookingRefusedException.class,
                () -> bookings.book(member, session));

        assertEquals(BookingRefusedException.Reason.ALREADY_BOOKED, refused.reason());
    }

    @Test
    void cancellingFreesThePlaceAndKeepsTheRow() throws Exception {
        int session = newSession(FAR_FUTURE);
        Booking booking = bookings.book(newMember("a@example.com").id(), session);

        assertTrue(bookings.cancel(booking.id()));

        Booking cancelled = bookings.findById(booking.id()).orElseThrow();
        assertEquals(BookingStatus.CANCELLED, cancelled.status());
        assertNotNull(cancelled.cancelledAt());
        assertEquals(0, bookings.countActive(session));
        assertFalse(bookings.cancel(booking.id()), "a second cancel changes nothing");
    }

    @Test
    void movingIntoAFullSessionIsRefusedAsSessionFull() throws Exception {
        int full = newSession(FAR_FUTURE);
        int other = newSession(FAR_FUTURE.plusDays(1));
        bookings.book(newMember("a@example.com").id(), full);
        bookings.book(newMember("b@example.com").id(), full);
        Booking moving = bookings.book(newMember("c@example.com").id(), other);

        var refused = assertThrows(BookingRefusedException.class,
                () -> bookings.moveToSession(moving.id(), full));

        assertEquals(BookingRefusedException.Reason.SESSION_FULL, refused.reason());
    }

    private Member newMember(String email) throws SQLException {
        return members.create(Member.newMember("Test Member", email, null, null));
    }

    // A virtual session needs no room, so it can't clash with the seeded room timetable.
    private int newSession(OffsetDateTime startsAt) throws SQLException {
        String sql = "INSERT INTO class_session (class_type_id, trainer_id, starts_at, ends_at, "
                + "capacity, delivery_mode, meeting_url) VALUES ("
                + "(SELECT min(class_type_id) FROM class_type), "
                + "(SELECT min(trainer_id) FROM trainer), "
                + "?, ?, 2, 'VIRTUAL', 'https://meet.example/test') RETURNING session_id";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setObject(1, startsAt);
            ps.setObject(2, startsAt.plusHours(1));
            try (ResultSet rs = ps.executeQuery()) {
                JdbcRows.requireRow(rs, "INSERT INTO class_session");
                return rs.getInt(1);
            }
        }
    }
}
