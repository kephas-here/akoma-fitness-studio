package com.akoma.exception;

import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BookingRefusedExceptionTest {

    @Test
    void checkViolationFromTheCapacityTriggerMeansSessionFull() throws SQLException {
        SQLException cause = new SQLException("Session 6 is full", "23514");

        BookingRefusedException refused = BookingRefusedException.from(cause);

        assertEquals(BookingRefusedException.Reason.SESSION_FULL, refused.reason());
        assertSame(cause, refused.getCause());
    }

    @Test
    void checkViolationNamingATableConstraintIsRethrownNotReportedAsFull() {
        // Server error fields as PostgreSQL sends them: S severity, C SQL state,
        // M message, n constraint name, each ending in a NUL.
        PSQLException cause = new PSQLException(new ServerErrorMessage(
                "SERROR\0C23514\0Mnew row violates check constraint\0nbooking_check\0"));

        SQLException thrown = assertThrows(SQLException.class,
                () -> BookingRefusedException.from(cause));

        assertSame(cause, thrown);
    }

    @Test
    void uniqueViolationMeansAlreadyBooked() throws SQLException {
        SQLException cause = new SQLException("duplicate key", "23505");

        BookingRefusedException refused = BookingRefusedException.from(cause);

        assertEquals(BookingRefusedException.Reason.ALREADY_BOOKED, refused.reason());
    }

    @Test
    void anyOtherSqlStateIsRethrownUnchanged() {
        SQLException cause = new SQLException("connection lost", "08006");

        SQLException thrown = assertThrows(SQLException.class,
                () -> BookingRefusedException.from(cause));

        assertSame(cause, thrown);
    }

    @Test
    void missingSqlStateIsRethrownUnchanged() {
        SQLException cause = new SQLException("no state");

        SQLException thrown = assertThrows(SQLException.class,
                () -> BookingRefusedException.from(cause));

        assertSame(cause, thrown);
    }
}
