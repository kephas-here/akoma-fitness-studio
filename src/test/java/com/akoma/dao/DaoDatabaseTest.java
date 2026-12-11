package com.akoma.dao;

import com.akoma.TestDatabase;
import com.akoma.exception.BookingRefusedException;
import com.akoma.exception.UnsavedMemberException;
import com.akoma.model.Booking;
import com.akoma.model.BookingStatus;
import com.akoma.model.Member;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the DAOs against the database in .env (after sql/schema.sql and sql/seed.sql). Each test
 * builds its own sessions and members in a transaction that is rolled back, so the data is
 * unchanged and no test depends on another. Without a database these tests fail; leave them out
 * on purpose with {@code mvn test -DexcludedGroups=database}.
 */
@Tag("database")
class DaoDatabaseTest {

    /** Small enough that a test fills a session with two bookings. */
    private static final int SESSION_CAPACITY = 2;
    /** Virtual sessions need no room, so test sessions never clash with the seeded rooms. */
    private static final String VIRTUAL_DELIVERY = "VIRTUAL";
    /** Any link will do: a virtual session needs one. */
    private static final String TEST_MEETING_URL = "https://meet.example/test";
    /** Well after the seeded timetable, so test sessions never clash with it. */
    private static final OffsetDateTime FAR_FUTURE =
            OffsetDateTime.of(2030, 1, 7, 7, 0, 0, 0, ZoneOffset.UTC);
    private static final LocalDate JOINED_ON = LocalDate.of(2025, 2, 28);

    private Connection connection;
    private MemberDao members;
    private BookingDao bookings;

    @BeforeEach
    void openTransaction() throws SQLException {
        connection = TestDatabase.connect();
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
    void updatingAnUnsavedMemberIsRefusedWithADomainException() {
        Member unsaved = Member.newMember("Not Saved", "not.saved@example.com", null, JOINED_ON);

        var thrown = assertThrows(UnsavedMemberException.class, () -> members.update(unsaved));

        assertEquals("Only a saved member can be updated; Not Saved has no id yet",
                thrown.getMessage());
    }

    @Test
    void bookingPastCapacityIsRefusedAsSessionFull() throws Exception {
        int session = newSession(FAR_FUTURE);
        bookings.book(newMember("a@example.com").id(), session);
        bookings.book(newMember("b@example.com").id(), session);
        int third = newMember("c@example.com").id();
        assertEquals(SESSION_CAPACITY, bookings.countActive(session));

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
    void rebookingACancelledBookingClearsItsCancellationTime() throws Exception {
        int session = newSession(FAR_FUTURE);
        Booking booking = bookings.book(newMember("a@example.com").id(), session);
        bookings.cancel(booking.id());

        assertTrue(bookings.updateStatus(booking.id(), BookingStatus.BOOKED));

        Booking rebooked = bookings.findById(booking.id()).orElseThrow();
        assertEquals(BookingStatus.BOOKED, rebooked.status());
        assertNull(rebooked.cancelledAt());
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

    @Test
    void theDatabaseRefusesToDeleteABooking() throws Exception {
        int session = newSession(FAR_FUTURE);
        Booking booking = bookings.book(newMember("a@example.com").id(), session);

        // BookingDao has no delete on purpose; this checks the database enforces that too.
        try (PreparedStatement ps =
                     connection.prepareStatement("DELETE FROM booking WHERE booking_id = ?")) {
            ps.setInt(1, booking.id());
            var thrown = assertThrows(SQLException.class, ps::executeUpdate);
            assertTrue(thrown.getMessage().contains("DELETE on booking is not allowed"));
        }
    }

    private Member newMember(String email) throws SQLException {
        return members.create(Member.newMember("Test Member", email, null, JOINED_ON));
    }

    private int newSession(OffsetDateTime startsAt) throws SQLException {
        String sql = "INSERT INTO class_session (class_type_id, trainer_id, starts_at, ends_at, "
                + "capacity, delivery_mode, meeting_url) VALUES ("
                + "(SELECT min(class_type_id) FROM class_type), "
                + "(SELECT min(trainer_id) FROM trainer), "
                + "?, ?, ?, ?, ?) RETURNING session_id";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setObject(1, startsAt);
            ps.setObject(2, startsAt.plusHours(1));
            ps.setInt(3, SESSION_CAPACITY);
            ps.setString(4, VIRTUAL_DELIVERY);
            ps.setString(5, TEST_MEETING_URL);
            try (ResultSet rs = ps.executeQuery()) {
                JdbcRows.requireRow(rs, "INSERT INTO class_session");
                return rs.getInt(1);
            }
        }
    }
}
