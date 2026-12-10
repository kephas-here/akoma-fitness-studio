-- =====================================================================
-- Akoma Fitness Studio: least-privilege roles (run after schema.sql and seed.sql)
-- One role per job. Each role gets only the tables, operations and columns that
-- job needs. Staff log in as their own user, which is a member of one role:
--   CREATE ROLE esi LOGIN PASSWORD '...' IN ROLE akoma_front_desk;
-- Safe to re-run.
-- =====================================================================

DO $roles$
DECLARE
    r text;
BEGIN
    FOREACH r IN ARRAY ARRAY['akoma_owner', 'akoma_front_desk', 'akoma_trainer', 'akoma_reporting'] LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r) THEN
            EXECUTE format('CREATE ROLE %I NOLOGIN', r);
        END IF;
        -- start from nothing, so re-running never leaves an old grant behind
        EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA public FROM %I', r);
        EXECUTE format('REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM %I', r);
        EXECUTE format('GRANT USAGE ON SCHEMA public TO %I', r);
    END LOOP;
END
$roles$;

REVOKE ALL ON ALL TABLES IN SCHEMA public FROM PUBLIC;

-- ---------------------------------------------------------------------
-- Owner: runs the business. Everything, but the audit log is read-only and
-- the history triggers still refuse deleting bookings, plan or price history.
-- ---------------------------------------------------------------------
GRANT SELECT, INSERT, UPDATE, DELETE
    ON member, staff, trainer, plan, plan_price, membership, class_type, room,
       class_session, booking, member_note
    TO akoma_owner;
GRANT SELECT ON audit_log TO akoma_owner;
GRANT USAGE ON ALL SEQUENCES IN SCHEMA public TO akoma_owner;

-- ---------------------------------------------------------------------
-- Front desk: members, bookings and plan changes. Reads the schedule and prices.
-- No deletes, no price or schedule changes, no audit log, no health notes.
-- ---------------------------------------------------------------------
GRANT SELECT, INSERT, UPDATE ON member, booking, membership TO akoma_front_desk;
GRANT SELECT, INSERT ON member_note TO akoma_front_desk;
GRANT SELECT ON plan, plan_price, class_type, room, class_session, trainer TO akoma_front_desk;
GRANT SELECT (staff_id, full_name, role) ON staff TO akoma_front_desk;
GRANT USAGE ON SEQUENCE member_member_id_seq, booking_booking_id_seq,
                        membership_membership_id_seq, member_note_note_id_seq
    TO akoma_front_desk;

-- ---------------------------------------------------------------------
-- Trainer: who is booked into a class, and their notes (injuries matter).
-- Member names only, no contact details, no prices or plans.
-- Can mark attendance (status column only), but can't book or cancel.
-- ---------------------------------------------------------------------
GRANT SELECT (member_id, full_name, is_active) ON member TO akoma_trainer;
GRANT SELECT ON booking TO akoma_trainer;
GRANT UPDATE (status) ON booking TO akoma_trainer;
GRANT SELECT ON class_session, class_type, room, trainer TO akoma_trainer;
GRANT SELECT (staff_id, full_name, role) ON staff TO akoma_trainer;
GRANT SELECT, INSERT ON member_note TO akoma_trainer;
GRANT USAGE ON SEQUENCE member_note_note_id_seq TO akoma_trainer;

-- ---------------------------------------------------------------------
-- Reporting: read-only figures for the business questions about classes and
-- trainers (Q1, Q2). No contact details, no notes, no audit log, no writes.
-- ---------------------------------------------------------------------
GRANT SELECT ON class_session, class_type, room, trainer, booking, plan, plan_price, membership
    TO akoma_reporting;
GRANT SELECT (member_id, full_name, joined_on, is_active) ON member TO akoma_reporting;
GRANT SELECT (staff_id, full_name, role) ON staff TO akoma_reporting;

-- ---------------------------------------------------------------------
-- Row-level security on notes: front desk can't read HEALTH notes.
-- Trainers read all notes; the owner can do everything.
-- ---------------------------------------------------------------------
ALTER TABLE member_note ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS note_owner_all        ON member_note;
DROP POLICY IF EXISTS note_trainer_read     ON member_note;
DROP POLICY IF EXISTS note_front_desk_read  ON member_note;
DROP POLICY IF EXISTS note_staff_add        ON member_note;

CREATE POLICY note_owner_all       ON member_note FOR ALL    TO akoma_owner      USING (true) WITH CHECK (true);
CREATE POLICY note_trainer_read    ON member_note FOR SELECT TO akoma_trainer    USING (true);
CREATE POLICY note_front_desk_read ON member_note FOR SELECT TO akoma_front_desk USING (category <> 'HEALTH');
CREATE POLICY note_staff_add       ON member_note FOR INSERT TO akoma_front_desk, akoma_trainer WITH CHECK (true);
