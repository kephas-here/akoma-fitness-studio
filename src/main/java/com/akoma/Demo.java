package com.akoma;

import com.akoma.dao.AuditDao;
import com.akoma.dao.BookingDao;
import com.akoma.dao.LookupDao;
import com.akoma.dao.MemberDao;
import com.akoma.config.Transaction;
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
import java.util.Objects;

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
    /** Width of the ALLOWED / REFUSED / created column, so detail lines sit under the text. */
    private static final int LABEL_WIDTH = 13;
    private static final String DETAIL_PREFIX = " ".repeat(LABEL_WIDTH) + "-> ";

    private final Transaction transaction;
    private final Connection conn;
    private final PrintStream out;
    private final MemberDao members;
    private final BookingDao bookings;
    private final LookupDao lookups;
    private final AuditDao audit;

    Demo(Transaction transaction, PrintStream out) {
        this.transaction = Objects.requireNonNull(transaction, "transaction");
        this.conn = transaction.connection();
        this.out = Objects.requireNonNull(out, "out");
        this.members = new MemberDao(conn);
        this.bookings = new BookingDao(conn);
        this.lookups = new LookupDao(conn);
        this.audit = new AuditDao(conn);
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
            LOG.log(Level.ERROR, "Database error [" + e.getSQLState() + "]", e);
            return EXIT_DATABASE_ERROR;
        } catch (BookingRefusedException e) {
            LOG.log(Level.ERROR, "A booking the demo expects to succeed was refused: "
                    + e.reason(), e);
            return EXIT_DATABASE_ERROR;
        }
    }

    private void walkThrough() throws SQLException, BookingRefusedException {
        out.println("Connected to " + conn.getMetaData().getDatabaseProductName()
                + " " + conn.getMetaData().getDatabaseProductVersion());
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
        heading("1. Member: create, read, update, delete");

        Member adwoa = members.create(Member.newMember(
                "Adwoa Boakye", "adwoa.b@example.com", "0244123456", LocalDate.of(2025, 2, 28)));
        out.println(label("created") + adwoa);
        out.println(label("read by id") + members.findById(adwoa.id()).orElseThrow());
        String foundName = members.findByEmail("ADWOA.B@EXAMPLE.COM")
                .map(Member::fullName).orElse("not found");
        out.println("read by email 'ADWOA.B@EXAMPLE.COM' -> " + foundName);
        out.println(label("all members") + members.findAll().size());

        members.update(adwoa.withPhone("0555000111"));
        boolean phoneChanged = "0555000111".equals(
                members.findById(adwoa.id()).orElseThrow().phone());
        out.println(label("updated") + "phone changed = " + phoneChanged);

        Member sameEmail = Member.newMember(
                "Someone Else", "Adwoa.B@Example.com", null, LocalDate.of(2025, 2, 28));
        attempt("create a second member with the same email in different case",
                () -> members.create(sameEmail));

        out.println(label("deleted") + members.delete(adwoa.id())
                + " (no history yet, so a real delete is allowed)");

        Member kwame = member("kwame.o@example.com");
        attempt("delete Kwame, who has bookings and plan history",
                () -> members.delete(kwame.id()));
        members.deactivate(kwame.id());
        out.println(label("deactivated") + "Kwame instead: active = "
                + members.findById(kwame.id()).orElseThrow().active());
    }

    private void bookingCrud() throws SQLException, BookingRefusedException {
        heading("2. Booking: create, read, update, delete (cancel)");

        Member abena = member("abena.o@example.com");
        int pilates = session("Pilates", at(2025, 2, 24, 7));
        out.println("Pilates Mon 24 Feb 07:00 has " + bookings.countActive(pilates)
                + " of 8 places taken");

        Booking booking = bookings.book(abena.id(), pilates);
        out.println(label("created") + booking);
        out.println(label("read") + bookings.findById(booking.id()).orElseThrow());
        out.println("Abena now has " + bookings.findByMember(abena.id()).size() + " bookings");

        bookings.updateStatus(booking.id(), BookingStatus.ATTENDED);
        out.println(label("updated") + "status = "
                + bookings.findById(booking.id()).orElseThrow().status());

        bookings.cancel(booking.id());
        Booking cancelled = bookings.findById(booking.id()).orElseThrow();
        out.println(label("cancelled") + "status = " + cancelled.status()
                + ", cancelled_at set = " + (cancelled.cancelledAt() != null));
        out.println("Pilates is back to " + bookings.countActive(pilates) + " of 8");
        out.println(label("deleted") + "by cancelling: booking history is never removed, and the"
                + " database refuses DELETE on booking");
    }

    private void capacityRule() throws SQLException {
        heading("3. The rule: a class can never be booked past capacity");

        int strength = session("Strength", at(2025, 2, 7, 12));
        out.println("Strength Fri 7 Feb 12:00 (overbooked in the spreadsheet): "
                + bookings.countActive(strength) + " of 8 places taken");

        Member esiQuaye = member("esi.q@example.com");
        Member kojo = member("kojo.a@example.com");
        Member ama = member("ama.d@example.com");
        Member kwame = member("kwame.o@example.com");

        refusable("book Esi Quaye (the 9th booking from the spreadsheet)",
                () -> bookings.book(esiQuaye.id(), strength));

        int amasBooking = bookingOf(ama.id(), strength);
        bookings.cancel(amasBooking);
        out.println("Ama cancels her place -> " + bookings.countActive(strength) + " of 8");

        refusable("book Kojo, now that a place is free",
                () -> bookings.book(kojo.id(), strength));
        refusable("book Esi Quaye again, now that it's full",
                () -> bookings.book(esiQuaye.id(), strength));
        refusable("Ama takes her cancelled place back",
                () -> bookings.updateStatus(amasBooking, BookingStatus.BOOKED));

        int pilatesFeb4 = session("Pilates", at(2025, 2, 4, 12));
        int kwamesPilates = bookingOf(kwame.id(), pilatesFeb4);
        refusable("move Kwame's Pilates 4 Feb booking into the full Strength class",
                () -> bookings.moveToSession(kwamesPilates, strength));
        refusable("book Kwame into Pilates 4 Feb, which he already booked (row 95)",
                () -> bookings.book(kwame.id(), pilatesFeb4));
    }

    private void auditTrail(long auditBefore) throws SQLException {
        heading("4. Audit log rows written during this demo");
        for (AuditDao.Entry entry : audit.writtenAfter(auditBefore)) {
            String status = entry.status() == null ? "" : entry.status();
            out.printf("  %-8s %-4s %-7s %-10s by %s%n", entry.tableName(), entry.rowKey(),
                    entry.action(), status, entry.changedBy());
        }
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }

    @FunctionalInterface
    private interface BookingAction {
        Object run() throws SQLException, BookingRefusedException;
    }

    // A failed statement aborts a PostgreSQL transaction, so expected refusals run in a savepoint.
    private void attempt(String what, SqlAction action) throws SQLException {
        Savepoint savepoint = conn.setSavepoint();
        try {
            action.run();
            conn.releaseSavepoint(savepoint);
            out.println(label("ALLOWED") + what);
        } catch (SQLException e) {
            conn.rollback(savepoint);
            out.println(label("REFUSED") + what + "\n" + DETAIL_PREFIX
                    + "[" + e.getSQLState() + "] " + firstLine(e.getMessage()));
        }
    }

    private void refusable(String what, BookingAction action) throws SQLException {
        Savepoint savepoint = conn.setSavepoint();
        try {
            Object result = action.run();
            conn.releaseSavepoint(savepoint);
            out.println(label("ALLOWED") + what + "\n" + DETAIL_PREFIX + result);
        } catch (BookingRefusedException e) {
            conn.rollback(savepoint);
            out.println(label("REFUSED") + what + "\n" + DETAIL_PREFIX
                    + e.reason() + ": " + firstLine(e.getMessage()));
        }
    }

    private Member member(String email) throws SQLException {
        return members.findByEmail(email).orElseThrow(() -> new SetupException(
                "No member with email " + email + ": run seed.sql first"));
    }

    private int session(String className, OffsetDateTime startsAt) throws SQLException {
        return lookups.sessionIdAt(className, startsAt).orElseThrow(() ->
                new SetupException("No " + className + " session at " + startsAt
                        + ": run seed.sql first"));
    }

    private int bookingOf(int memberId, int sessionId) throws SQLException {
        return bookings.findByMember(memberId).stream()
                .filter(booking -> booking.sessionId() == sessionId)
                .findFirst()
                .orElseThrow(() -> new SetupException(
                        "Member " + memberId + " has no booking in session " + sessionId))
                .id();
    }

    /** A class start time in the studio's own timezone. */
    private static OffsetDateTime at(int year, int month, int day, int hour) {
        return ZonedDateTime.of(year, month, day, hour, 0, 0, 0, STUDIO_ZONE).toOffsetDateTime();
    }

    private static String label(String word) {
        return String.format("%-" + LABEL_WIDTH + "s", word);
    }

    private static String firstLine(String message) {
        String text = message == null ? "" : message;
        int newline = text.indexOf('\n');
        return (newline < 0 ? text : text.substring(0, newline)).replaceFirst("^ERROR: ", "");
    }

    private void heading(String title) {
        out.println("\n=== " + title + " " + "=".repeat(Math.max(3, 70 - title.length())));
    }
}
