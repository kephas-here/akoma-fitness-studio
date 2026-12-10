package com.akoma;

import com.akoma.dao.BookingDao;
import com.akoma.dao.BookingRefusedException;
import com.akoma.dao.MemberDao;
import com.akoma.db.Database;
import com.akoma.model.Booking;
import com.akoma.model.BookingStatus;
import com.akoma.model.Member;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** Runs in one transaction and rolls back at the end, unless started with --commit. */
public final class Demo {

    public static void main(String[] args) throws Exception {
        boolean commit = args.length > 0 && args[0].equals("--commit");

        try (Connection conn = Database.connect()) {
            conn.setAutoCommit(false);
            System.out.println("Connected to " + conn.getMetaData().getDatabaseProductName()
                    + " " + conn.getMetaData().getDatabaseProductVersion());
            Database.actAs(conn, staffId(conn, "Esi"));

            MemberDao members = new MemberDao(conn);
            BookingDao bookings = new BookingDao(conn);

            memberCrud(conn, members);
            bookingCrud(conn, members, bookings);
            capacityRule(conn, members, bookings);
            auditTrail(conn);

            if (commit) {
                conn.commit();
                System.out.println("\nCommitted.");
            } else {
                conn.rollback();
                System.out.println("\nRolled back: the data is unchanged (use --commit to keep the changes).");
            }
        }
    }

    private static void memberCrud(Connection conn, MemberDao members) throws SQLException {
        heading("1. Member: create, read, update, delete");

        Member adwoa = members.create(Member.newMember(
                "Adwoa Boakye", "adwoa.b@example.com", "0244123456", LocalDate.of(2025, 2, 28)));
        System.out.println("created      " + adwoa);
        System.out.println("read by id   " + members.findById(adwoa.id()).orElseThrow());
        System.out.println("read by email 'ADWOA.B@EXAMPLE.COM' -> "
                + members.findByEmail("ADWOA.B@EXAMPLE.COM").map(Member::fullName).orElse("not found"));
        System.out.println("all members  " + members.findAll().size());

        members.update(adwoa.withPhone("0555000111"));
        System.out.println("updated      phone is now " + members.findById(adwoa.id()).orElseThrow().phone());

        attempt(conn, "create a second member with the same email in different case", () ->
                members.create(Member.newMember("Someone Else", "Adwoa.B@Example.com", null, null)));

        System.out.println("deleted      " + members.delete(adwoa.id()) + " (no history yet, so a real delete is allowed)");

        Member kwame = members.findByEmail("kwame.o@example.com").orElseThrow();
        attempt(conn, "delete Kwame, who has bookings and plan history", () -> members.delete(kwame.id()));
        members.deactivate(kwame.id());
        System.out.println("deactivated  Kwame instead: active = " + members.findById(kwame.id()).orElseThrow().active());
    }

    private static void bookingCrud(Connection conn, MemberDao members, BookingDao bookings) throws Exception {
        heading("2. Booking: create, read, update, delete (cancel)");

        Member abena = members.findByEmail("abena.o@example.com").orElseThrow();
        int pilates = sessionId(conn, "Pilates", at(2025, 2, 24, 7));
        System.out.println("Pilates Mon 24 Feb 07:00 has " + bookings.countActive(pilates) + " of 8 places taken");

        Booking b = bookings.book(abena.id(), pilates);
        System.out.println("created      " + b);
        System.out.println("read         " + bookings.findById(b.id()).orElseThrow());
        System.out.println("Abena now has " + bookings.findByMember(abena.id()).size() + " bookings");

        bookings.updateStatus(b.id(), BookingStatus.ATTENDED);
        System.out.println("updated      status = " + bookings.findById(b.id()).orElseThrow().status());

        bookings.cancel(b.id());
        Booking cancelled = bookings.findById(b.id()).orElseThrow();
        System.out.println("cancelled    status = " + cancelled.status() + ", cancelled_at set = " + (cancelled.cancelledAt() != null));
        System.out.println("Pilates is back to " + bookings.countActive(pilates) + " of 8");

        attempt(conn, "hard-delete a booking", () -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM booking WHERE booking_id = ?")) {
                ps.setInt(1, b.id());
                ps.executeUpdate();
            }
        });
    }

    private static void capacityRule(Connection conn, MemberDao members, BookingDao bookings) throws Exception {
        heading("3. The rule: a class can never be booked past capacity");

        int strength = sessionId(conn, "Strength", at(2025, 2, 7, 12));
        System.out.println("Strength Fri 7 Feb 12:00 (overbooked in the spreadsheet): "
                + bookings.countActive(strength) + " of 8 places taken");

        Member esiQuaye = members.findByEmail("esi.q@example.com").orElseThrow();
        Member kojo = members.findByEmail("kojo.a@example.com").orElseThrow();
        Member ama = members.findByEmail("ama.d@example.com").orElseThrow();

        tryBook(conn, bookings, "Esi Quaye (the 9th booking from the spreadsheet)", esiQuaye.id(), strength);

        int amasBooking = bookings.findByMember(ama.id()).stream()
                .filter(x -> x.sessionId() == strength).findFirst().orElseThrow().id();
        bookings.cancel(amasBooking);
        System.out.println("Ama cancels her place -> " + bookings.countActive(strength) + " of 8");

        tryBook(conn, bookings, "Kojo, now that a place is free", kojo.id(), strength);
        tryBook(conn, bookings, "Esi Quaye again, now that it's full", esiQuaye.id(), strength);

        attempt(conn, "Ama takes her cancelled place back", () -> {
            try {
                bookings.updateStatus(amasBooking, BookingStatus.BOOKED);
            } catch (BookingRefusedException e) {
                throw (SQLException) e.getCause();
            }
        });

        Member kwame = members.findByEmail("kwame.o@example.com").orElseThrow();
        tryBook(conn, bookings, "Kwame into Pilates 4 Feb, which he already booked (duplicate row 95)",
                kwame.id(), sessionId(conn, "Pilates", at(2025, 2, 4, 12)));
    }

    private static void auditTrail(Connection conn) throws SQLException {
        heading("4. Audit log rows written during this demo");
        String sql = "SELECT a.table_name, a.row_pk, a.action, a.new_data ->> 'status', s.full_name "
                + "FROM audit_log a LEFT JOIN staff s ON s.staff_id = a.changed_by_staff_id "
                + "WHERE a.changed_at = now() ORDER BY a.audit_id";
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                System.out.printf("  %-8s %-4s %-7s %-10s by %s%n", rs.getString(1), rs.getString(2),
                        rs.getString(3), rs.getString(4) == null ? "" : rs.getString(4), rs.getString(5));
            }
        }
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }

    // A failed statement aborts a PostgreSQL transaction, so expected refusals run inside a savepoint.
    private static void attempt(Connection conn, String what, SqlAction action) throws SQLException {
        Savepoint sp = conn.setSavepoint();
        try {
            action.run();
            conn.releaseSavepoint(sp);
            System.out.println("ALLOWED      " + what);
        } catch (SQLException e) {
            conn.rollback(sp);
            System.out.println("REFUSED      " + what + "\n             -> [" + e.getSQLState() + "] " + firstLine(e));
        }
    }

    private static void tryBook(Connection conn, BookingDao bookings, String who, int memberId, int sessionId)
            throws SQLException {
        Savepoint sp = conn.setSavepoint();
        try {
            Booking b = bookings.book(memberId, sessionId);
            conn.releaseSavepoint(sp);
            System.out.println("BOOKED       " + who + " -> booking " + b.id() + " (" + bookings.countActive(sessionId) + " of 8)");
        } catch (BookingRefusedException e) {
            conn.rollback(sp);
            System.out.println("REFUSED      " + who + "\n             -> " + e.reason() + ": " + firstLine((SQLException) e.getCause()));
        }
    }

    private static int staffId(Connection conn, String name) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT staff_id FROM staff WHERE full_name = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalStateException("No staff member called " + name + ": run seed.sql first");
                }
                return rs.getInt(1);
            }
        }
    }

    private static int sessionId(Connection conn, String className, OffsetDateTime startsAt) throws SQLException {
        String sql = "SELECT cs.session_id FROM class_session cs "
                + "JOIN class_type ct ON ct.class_type_id = cs.class_type_id WHERE ct.name = ? AND cs.starts_at = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, className);
            ps.setObject(2, startsAt);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalStateException("No " + className + " session at " + startsAt);
                }
                return rs.getInt(1);
            }
        }
    }

    // Africa/Accra is UTC+0 all year.
    private static OffsetDateTime at(int y, int m, int d, int hour) {
        return OffsetDateTime.of(y, m, d, hour, 0, 0, 0, ZoneOffset.UTC);
    }

    private static String firstLine(SQLException e) {
        String msg = e.getMessage() == null ? "" : e.getMessage();
        int nl = msg.indexOf('\n');
        return (nl < 0 ? msg : msg.substring(0, nl)).replaceFirst("^ERROR: ", "");
    }

    private static void heading(String title) {
        System.out.println("\n=== " + title + " " + "=".repeat(Math.max(3, 70 - title.length())));
    }

    private Demo() {
    }
}
