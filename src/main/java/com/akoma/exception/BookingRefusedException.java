package com.akoma.exception;

import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

import java.sql.SQLException;

/** The database refused a booking: the session is full, or the member already booked it. */
public class BookingRefusedException extends Exception {

    public enum Reason { SESSION_FULL, ALREADY_BOOKED }

    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";

    private final Reason reason;

    BookingRefusedException(Reason reason, SQLException cause) {
        super(cause.getMessage(), cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    /**
     * The capacity trigger raises a check violation without naming a constraint. A check
     * violation that does name one comes from a table CHECK (for example the status list), not
     * from capacity, so it is rethrown instead of being reported as SESSION_FULL.
     */
    public static BookingRefusedException from(SQLException e) throws SQLException {
        String state = e.getSQLState() == null ? "" : e.getSQLState();
        if (state.equals(CHECK_VIOLATION) && constraintName(e) == null) {
            return new BookingRefusedException(Reason.SESSION_FULL, e);
        }
        if (state.equals(UNIQUE_VIOLATION)) {
            return new BookingRefusedException(Reason.ALREADY_BOOKED, e);
        }
        throw e;
    }

    private static String constraintName(SQLException e) {
        if (e instanceof PSQLException psql) {
            ServerErrorMessage server = psql.getServerErrorMessage();
            return server == null ? null : server.getConstraint();
        }
        return null;
    }
}
