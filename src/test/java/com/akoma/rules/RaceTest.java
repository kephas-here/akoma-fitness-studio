package com.akoma.rules;

import com.akoma.TestDatabase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Two connections book the same session at the same moment. The capacity trigger locks the
 * session row, so the second waits for the first and then counts the places itself; it can
 * never act on a count the first is about to change. Both transactions are rolled back.
 */
@Tag("database")
class RaceTest {

    private static final String BOOK_INTO_FULL_STRENGTH_CLASS = "INSERT INTO booking "
            + "(member_id, session_id) VALUES ("
            + "(SELECT member_id FROM member WHERE email = 'kojo.a@example.com'), "
            + "(SELECT session_id FROM class_session WHERE starts_at = '2025-02-07 12:00+00'))";
    private static final String TAKE_THE_FREED_PLACE = "INSERT INTO booking "
            + "(member_id, session_id) VALUES ("
            + "(SELECT member_id FROM member WHERE email = 'esi.q@example.com'), "
            + "(SELECT session_id FROM class_session WHERE starts_at = '2025-02-07 12:00+00'))";
    private static final String FREE_ONE_PLACE =
            "UPDATE booking SET status = 'CANCELLED', cancelled_at = now() WHERE booking_id = 86";

    /** Long enough that a second connection that is not blocked would have finished. */
    private static final long BLOCKED_CHECK_SECONDS = 3;
    /** How long the second connection may take once the first has finished. */
    private static final long FINISH_SECONDS = 30;

    @Test
    void secondBookingWaitsForTheFirstAndIsRefusedWhenFull()
            throws SQLException, InterruptedException, ExecutionException, TimeoutException {
        try (Connection first = TestDatabase.connect();
             Connection second = TestDatabase.connect()) {
            first.setAutoCommit(false);
            second.setAutoCommit(false);
            try (Statement firstStatement = first.createStatement()) {
                firstStatement.execute(FREE_ONE_PLACE);
                firstStatement.execute(TAKE_THE_FREED_PLACE);
            }

            CompletableFuture<SQLException> secondBooking = CompletableFuture.supplyAsync(() -> {
                try (Statement statement = second.createStatement()) {
                    statement.execute(BOOK_INTO_FULL_STRENGTH_CLASS);
                    return null;
                } catch (SQLException e) {
                    return e;
                }
            });

            assertTrue(waitsFor(secondBooking), "the second booking should wait for the lock");
            first.rollback();
            SQLException refusal = secondBooking.get(FINISH_SECONDS, TimeUnit.SECONDS);
            second.rollback();

            assertNotNull(refusal, "the second booking was allowed into a full class");
            assertTrue(refusal.getMessage().contains("is full"), refusal.getMessage());
        }
    }

    private static boolean waitsFor(CompletableFuture<SQLException> booking)
            throws InterruptedException, ExecutionException {
        try {
            booking.get(BLOCKED_CHECK_SECONDS, TimeUnit.SECONDS);
            return false;
        } catch (TimeoutException stillWaiting) {
            return true;
        }
    }
}
