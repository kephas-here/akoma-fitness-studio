-- =====================================================================
-- Akoma Fitness Studio: schema (PostgreSQL 17)
-- Implements the logical model in MODEL.md, section 4, and the rules in section 5.
-- Safe to re-run: it drops and recreates everything.
--   psql -h localhost -U postgres -f sql/schema.sql
--   psql -h localhost -U postgres -f sql/seed.sql
--   psql -h localhost -U postgres -f sql/roles.sql
-- or against a hosted database, with the connection string kept in an environment variable:
--   psql "$DATABASE_URL" -f sql/schema.sql
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS citext;      -- case-insensitive email (A4)
CREATE EXTENSION IF NOT EXISTS btree_gist;  -- "=" inside EXCLUDE constraints

-- Drop the previous version, but only in the schema being built (current_schema()).
-- A plain "DROP TABLE IF EXISTS booking" would follow the search_path and could
-- drop the same-named tables in another schema.
DO $drop$
DECLARE
    s text := current_schema();
BEGIN
    EXECUTE format('DROP TABLE IF EXISTS %1$I.audit_log, %1$I.booking, %1$I.member_note,
                    %1$I.class_session, %1$I.room, %1$I.class_type, %1$I.membership,
                    %1$I.plan_price, %1$I.plan, %1$I.trainer, %1$I.staff, %1$I.member CASCADE', s);
    EXECUTE format('DROP FUNCTION IF EXISTS %1$I.booking_enforce_capacity(), %1$I.session_check_capacity(),
                    %1$I.audit_row(), %1$I.forbid_change() CASCADE', s);
END
$drop$;

-- ---------------------------------------------------------------------
-- People
-- ---------------------------------------------------------------------
CREATE TABLE member (
    member_id   serial      PRIMARY KEY,
    full_name   text        NOT NULL CHECK (btrim(full_name) <> ''),
    email       citext      NOT NULL UNIQUE CHECK (email LIKE '%_@_%'),
    phone       text,                                   -- text keeps the leading zero (A18)
    joined_on   date        NOT NULL,
    is_active   boolean     NOT NULL DEFAULT true       -- deactivate, never delete
);

CREATE TABLE staff (
    staff_id    serial      PRIMARY KEY,
    full_name   text        NOT NULL CHECK (btrim(full_name) <> ''),
    role        text        NOT NULL CHECK (role IN ('OWNER', 'FRONT_DESK', 'TRAINER')),
    is_active   boolean     NOT NULL DEFAULT true
);

-- A trainer is a member of staff (A11): 1:1 subtype, sharing the staff key.
CREATE TABLE trainer (
    trainer_id   int        PRIMARY KEY REFERENCES staff (staff_id) ON DELETE RESTRICT,
    display_name text       NOT NULL UNIQUE
);

-- ---------------------------------------------------------------------
-- Plans, prices and plan history
-- ---------------------------------------------------------------------
CREATE TABLE plan (
    plan_id      serial     PRIMARY KEY,
    code         text       NOT NULL UNIQUE CHECK (code = upper(code)),
    billing_unit text       NOT NULL
);

-- Price history: one row per period, never two prices for a plan on the same day.
CREATE TABLE plan_price (
    plan_price_id   serial        PRIMARY KEY,
    plan_id         int           NOT NULL REFERENCES plan (plan_id) ON DELETE RESTRICT,
    price_ghs       numeric(8,2)  NOT NULL CHECK (price_ghs >= 0),
    valid_from      date          NOT NULL,
    valid_to        date,                                -- NULL = current price
    set_by_staff_id int           NOT NULL REFERENCES staff (staff_id) ON DELETE RESTRICT,
    CHECK (valid_to IS NULL OR valid_to > valid_from),
    EXCLUDE USING gist (plan_id WITH =, daterange(valid_from, valid_to) WITH &&)
);

-- Plan history: which plan a member held from valid_from up to (not including) valid_to.
CREATE TABLE membership (
    membership_id       serial    PRIMARY KEY,
    member_id           int       NOT NULL REFERENCES member (member_id) ON DELETE RESTRICT,
    plan_id             int       NOT NULL REFERENCES plan (plan_id)     ON DELETE RESTRICT,
    valid_from          date      NOT NULL,
    valid_to            date,                            -- NULL = current plan
    changed_by_staff_id int       NOT NULL REFERENCES staff (staff_id)   ON DELETE RESTRICT,
    CHECK (valid_to IS NULL OR valid_to > valid_from),
    EXCLUDE USING gist (member_id WITH =, daterange(valid_from, valid_to) WITH &&)
);

-- ---------------------------------------------------------------------
-- Scheduling
-- ---------------------------------------------------------------------
CREATE TABLE class_type (
    class_type_id    serial  PRIMARY KEY,
    name             text    NOT NULL UNIQUE,
    default_capacity int     NOT NULL CHECK (default_capacity > 0)
);

CREATE TABLE room (
    room_id      serial  PRIMARY KEY,
    name         text    NOT NULL UNIQUE,
    max_capacity int     NOT NULL CHECK (max_capacity > 0)
);

CREATE TABLE class_session (
    session_id    serial       PRIMARY KEY,
    class_type_id int          NOT NULL REFERENCES class_type (class_type_id) ON DELETE RESTRICT,
    trainer_id    int          NOT NULL REFERENCES trainer (trainer_id)       ON DELETE RESTRICT,
    room_id       int          REFERENCES room (room_id)                      ON DELETE RESTRICT,
    starts_at     timestamptz  NOT NULL,
    ends_at       timestamptz  NOT NULL,
    capacity      int          NOT NULL CHECK (capacity > 0),
    delivery_mode text         NOT NULL DEFAULT 'IN_PERSON'
                               CHECK (delivery_mode IN ('IN_PERSON', 'VIRTUAL')),
    meeting_url   text,
    CHECK (ends_at > starts_at),
    -- In person: a room and no link. Virtual: a link and no room (MODEL.md section 7).
    CHECK (   (delivery_mode = 'IN_PERSON' AND room_id IS NOT NULL AND meeting_url IS NULL)
           OR (delivery_mode = 'VIRTUAL'   AND room_id IS NULL     AND meeting_url IS NOT NULL)),
    -- A trainer can't lead, and a room can't host, two overlapping sessions.
    -- NULL room ids (virtual sessions) never conflict with each other.
    EXCLUDE USING gist (trainer_id WITH =, tstzrange(starts_at, ends_at) WITH &&),
    EXCLUDE USING gist (room_id    WITH =, tstzrange(starts_at, ends_at) WITH &&)
);
CREATE INDEX class_session_starts_at_idx ON class_session (starts_at);

-- ---------------------------------------------------------------------
-- Bookings
-- ---------------------------------------------------------------------
CREATE TABLE booking (
    booking_id   serial       PRIMARY KEY,
    member_id    int          NOT NULL REFERENCES member (member_id)         ON DELETE RESTRICT,
    session_id   int          NOT NULL REFERENCES class_session (session_id) ON DELETE RESTRICT,
    booked_at    timestamptz  NOT NULL DEFAULT now(),
    status       text         NOT NULL DEFAULT 'BOOKED'
                              CHECK (status IN ('BOOKED', 'ATTENDED', 'NO_SHOW', 'CANCELLED')),
    cancelled_at timestamptz,
    -- cancelled_at is filled exactly when the booking is cancelled
    CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL))
);
-- One active booking per member per session; rebooking after a cancel is allowed.
CREATE UNIQUE INDEX booking_one_active_per_member
    ON booking (member_id, session_id) WHERE status <> 'CANCELLED';
-- Serves the capacity count and the "how full" report.
CREATE INDEX booking_active_by_session
    ON booking (session_id) WHERE status <> 'CANCELLED';

-- ---------------------------------------------------------------------
-- Notes and audit
-- ---------------------------------------------------------------------
-- Free-form notes about a member (A16). Health notes are sensitive: same backups,
-- access control and audit as the rest of the member's record.
CREATE TABLE member_note (
    note_id         serial       PRIMARY KEY,
    member_id       int          NOT NULL REFERENCES member (member_id) ON DELETE RESTRICT,
    author_staff_id int          NOT NULL REFERENCES staff (staff_id)   ON DELETE RESTRICT,
    category        text         NOT NULL CHECK (category IN ('HEALTH', 'GOAL', 'PREFERENCE', 'OTHER')),
    body            text         NOT NULL CHECK (btrim(body) <> ''),
    created_at      timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX member_note_member_idx ON member_note (member_id);

CREATE TABLE audit_log (
    audit_id            bigserial    PRIMARY KEY,
    table_name          text         NOT NULL,
    row_pk              text         NOT NULL,
    action              text         NOT NULL CHECK (action IN ('INSERT', 'UPDATE', 'DELETE')),
    old_data            jsonb,
    new_data            jsonb,
    changed_by_staff_id int          REFERENCES staff (staff_id) ON DELETE RESTRICT,  -- NULL = system (seed load)
    changed_at          timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX audit_log_row_idx ON audit_log (table_name, row_pk);

-- =====================================================================
-- Rule: a session can never hold more active bookings than its capacity.
-- The session row is locked first, so two transactions racing for the last
-- seat run one after the other and the second one sees the first one's booking.
-- =====================================================================
-- SECURITY DEFINER: the lock needs UPDATE rights on class_session, which staff roles
-- don't have (sql/roles.sql). The function runs with its owner's rights instead.
CREATE FUNCTION booking_enforce_capacity() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path FROM CURRENT AS $$
DECLARE
    v_capacity int;
    v_taken    int;
BEGIN
    -- A cancelled booking holds no seat.
    IF NEW.status = 'CANCELLED' THEN
        RETURN NEW;
    END IF;
    -- Already holding a seat in this session (e.g. BOOKED -> ATTENDED): nothing new to check.
    IF TG_OP = 'UPDATE' AND OLD.status <> 'CANCELLED' AND OLD.session_id = NEW.session_id THEN
        RETURN NEW;
    END IF;

    SELECT capacity INTO v_capacity
    FROM class_session
    WHERE session_id = NEW.session_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RETURN NEW;  -- the foreign key reports the missing session
    END IF;

    SELECT count(*) INTO v_taken
    FROM booking
    WHERE session_id = NEW.session_id
      AND status <> 'CANCELLED'
      AND booking_id IS DISTINCT FROM NEW.booking_id;

    IF v_taken >= v_capacity THEN
        RAISE EXCEPTION 'Session % is full (% of % places taken)', NEW.session_id, v_taken, v_capacity
            USING ERRCODE = 'check_violation',
                  HINT = 'Choose another session or cancel an existing booking first.';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER booking_capacity
    BEFORE INSERT OR UPDATE OF status, session_id ON booking
    FOR EACH ROW EXECUTE FUNCTION booking_enforce_capacity();

-- Capacity can't drop below the seats already taken, and can't exceed the room's size.
CREATE FUNCTION session_check_capacity() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path FROM CURRENT AS $$
DECLARE
    v_room_max int;
    v_taken    int;
BEGIN
    IF NEW.room_id IS NOT NULL THEN
        SELECT max_capacity INTO v_room_max FROM room WHERE room_id = NEW.room_id;
        IF NEW.capacity > v_room_max THEN
            RAISE EXCEPTION 'Capacity % exceeds the room''s maximum of %', NEW.capacity, v_room_max
                USING ERRCODE = 'check_violation';
        END IF;
    END IF;

    IF TG_OP = 'UPDATE' AND NEW.capacity < OLD.capacity THEN
        SELECT count(*) INTO v_taken
        FROM booking
        WHERE session_id = NEW.session_id AND status <> 'CANCELLED';
        IF NEW.capacity < v_taken THEN
            RAISE EXCEPTION 'Session % already has % active bookings; capacity can''t be %',
                            NEW.session_id, v_taken, NEW.capacity
                USING ERRCODE = 'check_violation';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER session_capacity
    BEFORE INSERT OR UPDATE OF capacity, room_id ON class_session
    FOR EACH ROW EXECUTE FUNCTION session_check_capacity();

-- =====================================================================
-- Audit: who changed what, and when.
-- The application names the acting staff member once per transaction:
--   BEGIN; SET LOCAL app.staff_id = '2'; UPDATE booking ...; COMMIT;
-- TG_ARGV[0] is the primary-key column of the audited table.
-- =====================================================================
-- SECURITY DEFINER: no staff role can write to audit_log directly, so entries can't be forged.
CREATE FUNCTION audit_row() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path FROM CURRENT AS $$
DECLARE
    v_staff int := NULLIF(current_setting('app.staff_id', true), '')::int;
    v_row   jsonb;
BEGIN
    IF TG_OP = 'DELETE' THEN
        v_row := to_jsonb(OLD);
    ELSE
        v_row := to_jsonb(NEW);
    END IF;

    INSERT INTO audit_log (table_name, row_pk, action, old_data, new_data, changed_by_staff_id)
    VALUES (TG_TABLE_NAME,
            v_row ->> TG_ARGV[0],
            TG_OP,
            CASE WHEN TG_OP <> 'INSERT' THEN to_jsonb(OLD) END,
            CASE WHEN TG_OP <> 'DELETE' THEN to_jsonb(NEW) END,
            v_staff);
    RETURN NULL;  -- AFTER trigger: return value is ignored
END;
$$;

CREATE TRIGGER audit_booking       AFTER INSERT OR UPDATE OR DELETE ON booking
    FOR EACH ROW EXECUTE FUNCTION audit_row('booking_id');
CREATE TRIGGER audit_membership    AFTER INSERT OR UPDATE OR DELETE ON membership
    FOR EACH ROW EXECUTE FUNCTION audit_row('membership_id');
CREATE TRIGGER audit_plan_price    AFTER INSERT OR UPDATE OR DELETE ON plan_price
    FOR EACH ROW EXECUTE FUNCTION audit_row('plan_price_id');
CREATE TRIGGER audit_class_session AFTER INSERT OR UPDATE OR DELETE ON class_session
    FOR EACH ROW EXECUTE FUNCTION audit_row('session_id');
CREATE TRIGGER audit_member_note   AFTER INSERT OR UPDATE OR DELETE ON member_note
    FOR EACH ROW EXECUTE FUNCTION audit_row('note_id');

-- =====================================================================
-- History is never lost: bookings and plan/price history can't be deleted
-- (cancel or close the period instead), and the audit log is append-only.
-- =====================================================================
CREATE FUNCTION forbid_change() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% on % is not allowed: %', TG_OP, TG_TABLE_NAME, TG_ARGV[0]
        USING ERRCODE = 'restrict_violation';
END;
$$;

CREATE TRIGGER booking_no_delete    BEFORE DELETE ON booking
    FOR EACH ROW EXECUTE FUNCTION forbid_change('cancel the booking instead');
CREATE TRIGGER membership_no_delete BEFORE DELETE ON membership
    FOR EACH ROW EXECUTE FUNCTION forbid_change('close the period with valid_to instead');
CREATE TRIGGER plan_price_no_delete BEFORE DELETE ON plan_price
    FOR EACH ROW EXECUTE FUNCTION forbid_change('close the period with valid_to instead');
CREATE TRIGGER audit_log_append_only BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION forbid_change('the audit log is append-only');
