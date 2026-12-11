package com.akoma.dao;

import com.akoma.exception.BookingRefusedException;
import com.akoma.model.Booking;
import com.akoma.model.BookingStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Capacity is enforced by the database, not here. Bookings are never deleted:
 * cancel() is the delete operation.
 */
public class BookingDao {

    private static final String COLUMNS =
            "booking_id, member_id, session_id, booked_at, status, cancelled_at";

    private final Connection connection;

    public BookingDao(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "connection");
    }

    public Booking book(int memberId, int sessionId)
            throws SQLException, BookingRefusedException {
        String sql = "INSERT INTO booking (member_id, session_id) VALUES (?, ?) RETURNING "
                + COLUMNS;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, memberId);
            ps.setInt(2, sessionId);
            try (ResultSet rs = ps.executeQuery()) {
                JdbcRows.requireRow(rs, "INSERT INTO booking");
                return map(rs);
            }
        } catch (SQLException e) {
            throw BookingRefusedException.from(e);
        }
    }

    public Optional<Booking> findById(int bookingId) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM booking WHERE booking_id = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, bookingId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public List<Booking> findByMember(int memberId) throws SQLException {
        String sql = "SELECT b.booking_id, b.member_id, b.session_id, b.booked_at, b.status, "
                + "b.cancelled_at FROM booking b "
                + "JOIN class_session cs ON cs.session_id = b.session_id "
                + "WHERE b.member_id = ? ORDER BY cs.starts_at, b.booking_id";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Booking> bookings = new ArrayList<>();
                while (rs.next()) {
                    bookings.add(map(rs));
                }
                return bookings;
            }
        }
    }

    public int countActive(int sessionId) throws SQLException {
        String sql = "SELECT count(*) FROM booking WHERE session_id = ? AND status <> ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, sessionId);
            ps.setString(2, BookingStatus.CANCELLED.name());
            try (ResultSet rs = ps.executeQuery()) {
                JdbcRows.requireRow(rs, "count of active bookings");
                return rs.getInt(1);
            }
        }
    }

    /**
     * Sets a status other than CANCELLED (use {@link #cancel} for that). The schema only allows
     * cancelled_at on a CANCELLED booking, so it is cleared only when a booking leaves CANCELLED;
     * that move needs a free place again and can be refused.
     */
    public boolean updateStatus(int bookingId, BookingStatus status)
            throws SQLException, BookingRefusedException {
        if (status == BookingStatus.CANCELLED) {
            return cancel(bookingId);
        }
        String sql = "UPDATE booking SET status = ?, "
                + "cancelled_at = CASE WHEN status = ? THEN NULL ELSE cancelled_at END "
                + "WHERE booking_id = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setString(2, BookingStatus.CANCELLED.name());
            ps.setInt(3, bookingId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw BookingRefusedException.from(e);
        }
    }

    // Moving into a full session is refused like a new booking would be.
    public boolean moveToSession(int bookingId, int newSessionId)
            throws SQLException, BookingRefusedException {
        String sql = "UPDATE booking SET session_id = ? WHERE booking_id = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, newSessionId);
            ps.setInt(2, bookingId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw BookingRefusedException.from(e);
        }
    }

    public boolean cancel(int bookingId) throws SQLException {
        String sql = "UPDATE booking SET status = ?, cancelled_at = now() "
                + "WHERE booking_id = ? AND status <> ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, BookingStatus.CANCELLED.name());
            ps.setInt(2, bookingId);
            ps.setString(3, BookingStatus.CANCELLED.name());
            return ps.executeUpdate() == 1;
        }
    }

    private static Booking map(ResultSet rs) throws SQLException {
        return new Booking(
                rs.getInt("booking_id"),
                rs.getInt("member_id"),
                rs.getInt("session_id"),
                rs.getObject("booked_at", OffsetDateTime.class),
                BookingStatus.valueOf(rs.getString("status")),
                rs.getObject("cancelled_at", OffsetDateTime.class));
    }
}
