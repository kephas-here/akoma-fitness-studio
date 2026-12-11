package com.akoma;

import com.akoma.config.Transaction;
import com.akoma.dao.AuditDao;
import com.akoma.dao.BookingDao;
import com.akoma.dao.LookupDao;
import com.akoma.dao.MemberDao;
import com.akoma.exception.BookingRefusedException;
import com.akoma.exception.SetupException;
import com.akoma.model.Booking;
import com.akoma.model.BookingStatus;
import com.akoma.model.Member;

import java.io.PrintStream;
import java.lang.System.Logger.Level;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Walks through member and booking CRUD and the capacity rule in one transaction, then rolls
 * back unless started with --commit. Demo output goes to the stream passed in; failures go to
 * the logger, and only {@link #main} turns them into an exit code.
 */
public final class Demo {

    static final int EXIT_OK = 0;
    static final int EXIT_DATABASE_ERROR = 1;
    static final int EXIT_USAGE_OR_SETUP = 2;

    private static final System.Logger LOG = System.getLogger(Demo.class.getName());
    private static final String COMMIT_FLAG = "--commit";
    /** Studio timezone; all seeded class times are local studio times. */
    private static final ZoneId STUDIO_ZONE = ZoneId.of("Africa/Accra");

    private final Transaction transaction;
    private final Connection connection;
    private final PrintStream out;
    private final MemberDao members;
    private final BookingDao bookings;
    private final LookupDao lookups;
    private final AuditDao audit;

    Demo(Transaction transaction, PrintStream out) {
        this.transaction = transaction;
        this.connection = transaction.connection();
        this.out = out;
        this.members = new MemberDao(connection);
        this.bookings = new BookingDao(connection);
        this.lookups = new LookupDao(connection);
        this.audit = new AuditDao(connection);
    }

    public static void main(String[] args) {
        int exitCode = run(args, System.out);
        if (exitCode != EXIT_OK) {
            System.exit(exitCode);
        }
    }

    static int run(String[] args, PrintStream out) {
        if (args.length > 1 || (args.length == 1 && !args[0].equals(COMMIT_FLAG))) {
            LOG.log(Level.WARNING, "Unknown arguments {0}; the only option is {1}",
                    String.join(" ", args), COMMIT_FLAG);
            return EXIT_USAGE_OR_SETUP;
        }
        boolean commit = args.length == 1;

        // Closing the transaction rolls back anything uncommitted, so a failure leaves the
        // data unchanged.
        try (Transaction transaction = Transaction.begin()) {
            new Demo(transaction, out).walkThrough();
            if (commit) {
                transaction.commit();
                out.println("\nCommitted.");
            } else {
                transaction.rollback();
                out.println("\nRolled back: the data is unchanged "
                        + "(use " + COMMIT_FLAG + " to keep the changes).");
            }
            return EXIT_OK;
        } catch (SetupException e) {
            LOG.log(Level.ERROR, "Setup problem: " + e.getMessage(), e);
            return EXIT_USAGE_OR_SETUP;
        } catch (SQLException e) {
            String state = e.getSQLState() == null
                    ? "no SQL state" : "SQL state " + e.getSQLState();
            LOG.log(Level.ERROR, "Database error (" + state + ")", e);
            return EXIT_DATABASE_ERROR;
        } catch (BookingRefusedException e) {
            LOG.log(Level.ERROR, "A booking the demo expects to succeed was refused: "
                    + e.reason(), e);
            return EXIT_DATABASE_ERROR;
        }
    }

    private void walkThrough() throws SQLException, BookingRefusedException {
        out.println("Connected to " + connection.getMetaData().getDatabaseProductName()
                + " " + connection.getMetaData().getDatabaseProductVersion());

        // The audit log records who made each change, so say who is acting.
        int esi = lookups.staffIdByName("Esi").orElseThrow(
                () -> new SetupException("No staff member called Esi: run seed.sql first"));
        transaction.actAs(esi);
        long auditBefore = audit.latestId();

        memberCrud();
        bookingCrud();
        capacityRule();
        auditTrail(auditBefore);
    }

    private void memberCrud() throws SQLException {
        out.println("\n=== 1. Member: create, read, update, delete ===");

        Member adwoa = members.create(Member.newMember(
                "Adwoa Boakye", "adwoa.b@example.com", "0244123456", LocalDate.of(2025, 2, 28)));
        out.println("created: " + adwoa);
        out.println("read:    " + members.findById(adwoa.id()).orElseThrow());

        members.update(adwoa.withPhone("0555000111"));
        out.println("updated: phone = " + members.findById(adwoa.id()).orElseThrow().phone());

        members.delete(adwoa.id());
        out.println("deleted: found again = " + members.findById(adwoa.id()).isPresent());
    }

    private void bookingCrud() throws SQLException, BookingRefusedException {
        out.println("\n=== 2. Booking: create, read, update, delete (cancel) ===");

        Member abena = findMember("abena.o@example.com");
        int pilates = findSession("Pilates", at(2025, 2, 24, 7));
        out.println("Pilates Mon 24 Feb 07:00 has " + placesTaken(pilates));

        Booking booking = bookings.book(abena.id(), pilates);
        out.println("created: " + booking);
        out.println("read:    " + bookings.findById(booking.id()).orElseThrow());

        bookings.updateStatus(booking.id(), BookingStatus.ATTENDED);
        out.println("updated: status = " + bookings.findById(booking.id()).orElseThrow().status());

        // Bookings are never deleted: cancelling is the delete, and it frees the place.
        bookings.cancel(booking.id());
        out.println("deleted: cancelled, so Pilates is back to " + placesTaken(pilates));
    }

    private void capacityRule() throws SQLException {
        out.println("\n=== 3. The rule: a class can never be booked past capacity ===");

        int strength = findSession("Strength", at(2025, 2, 7, 12));
        out.println("Strength Fri 7 Feb 12:00 has " + placesTaken(strength));

        Member esiQuaye = findMember("esi.q@example.com");
        Member kojo = findMember("kojo.a@example.com");
        Member ama = findMember("ama.d@example.com");

        tryToBook("Esi Quaye books the full class", esiQuaye, strength);

        int amasBooking = bookings.findByMember(ama.id()).stream()
                .filter(booking -> booking.sessionId() == strength)
                .findFirst()
                .orElseThrow(() -> new SetupException("Ama has no Strength booking: run seed.sql"))
                .id();
        bookings.cancel(amasBooking);
        out.println("Ama cancels her place, so the class has " + placesTaken(strength));

        tryToBook("Kojo books the free place", kojo, strength);
        tryToBook("Esi Quaye tries again, now that it is full", esiQuaye, strength);
    }

    private void auditTrail(long auditBefore) throws SQLException {
        out.println("\n=== 4. Audit log rows written during this demo ===");
        for (AuditDao.Entry entry : audit.writtenAfter(auditBefore)) {
            String status = entry.status() == null ? "" : entry.status();
            out.printf("  %-8s %-4s %-7s %-10s by %s%n", entry.tableName(), entry.rowKey(),
                    entry.action(), status, entry.changedBy());
        }
    }

    /**
     * Tries to book and says whether the database allowed it. A refused statement aborts a
     * PostgreSQL transaction, so the attempt runs inside a savepoint that is undone on refusal.
     */
    private void tryToBook(String description, Member member, int sessionId)
            throws SQLException {
        Savepoint savepoint = connection.setSavepoint();
        try {
            bookings.book(member.id(), sessionId);
            connection.releaseSavepoint(savepoint);
            out.println("ALLOWED  " + description);
        } catch (BookingRefusedException e) {
            connection.rollback(savepoint);
            out.println("REFUSED  " + description + " -> " + e.reason());
        }
    }

    /** For example "8 of 8 places taken", with the capacity read from the session. */
    private String placesTaken(int sessionId) throws SQLException {
        int capacity = lookups.capacityOf(sessionId).orElseThrow(() -> new SetupException(
                "No session with id " + sessionId + ": run seed.sql first"));
        return bookings.countActive(sessionId) + " of " + capacity + " places taken";
    }

    private Member findMember(String email) throws SQLException {
        return members.findByEmail(email).orElseThrow(() -> new SetupException(
                "No member with email " + email + ": run seed.sql first"));
    }

    private int findSession(String className, OffsetDateTime startsAt) throws SQLException {
        return lookups.sessionIdAt(className, startsAt).orElseThrow(() ->
                new SetupException("No " + className + " session at " + startsAt
                        + ": run seed.sql first"));
    }

    /** A class start time in the studio's own timezone. */
    private static OffsetDateTime at(int year, int month, int day, int hour) {
        return ZonedDateTime.of(year, month, day, hour, 0, 0, 0, STUDIO_ZONE).toOffsetDateTime();
    }
}
