package com.akoma.dao;

import java.sql.SQLException;

/** The database refused a booking: the session is full, or the member already booked it. */
public class BookingRefusedException extends Exception {

    public enum Reason { SESSION_FULL, ALREADY_BOOKED }

    private final Reason reason;

    BookingRefusedException(Reason reason, SQLException cause) {
        super(cause.getMessage(), cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    static BookingRefusedException from(SQLException e) throws SQLException {
        return switch (e.getSQLState() == null ? "" : e.getSQLState()) {
            case "23514" -> new BookingRefusedException(Reason.SESSION_FULL, e);
            case "23505" -> new BookingRefusedException(Reason.ALREADY_BOOKED, e);
            default -> throw e;
        };
    }
}
