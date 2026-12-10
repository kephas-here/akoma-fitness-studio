# Akoma Fitness Studio: Design Rationale

The model itself (ERDs, rules, ambiguity log) is in [MODEL.md](MODEL.md). This document explains the main
decisions behind it.

## 1. The rules live in the database, not the application

The owner's main worry is an overbooked class, and the spreadsheet already contains one: Strength on
2025-02-07 had 9 bookings for 8 places. If the application were left to check capacity, every client
(the Java app, a future website, someone using psql) would have to remember the check. They would also
all have to get the timing right.

So the database enforces it:

- **Capacity:** a `BEFORE INSERT OR UPDATE` trigger on `booking` locks the session row
  (`SELECT … FOR UPDATE`), counts the bookings that aren't cancelled, and refuses the booking if the
  session is full. It also covers re-activating a cancelled booking and moving a booking into another
  session.
- **The race for the last place:** the lock makes two people booking the last place at the same moment
  run one after the other. This was tested on the Neon database with two connections. The second
  connection waited until the first committed, then was refused with "Session 6 is full (8 of 8
  places taken)".
- **Other rules are constraints:**
  - one active booking per member per session (partial unique index)
  - one email per member, ignoring capitals (`citext UNIQUE`)
  - no overlapping plan or price periods, and no trainer or room in two sessions at once
    (`EXCLUDE USING gist`)
  - an in-person session has a room, and a virtual one has a link (`CHECK`)

The seed load proves this. The spreadsheet's 9th Strength booking (row 94) and the duplicate booking
(row 95, same person with the email in capitals) were not filtered out by hand. They were refused by
the same trigger and index that protect live bookings.

The Java layer doesn't repeat any of these checks. `BookingDao.book()` sends a parameterised insert. If
the database refuses it, the method raises a `BookingRefusedException` saying why: `SESSION_FULL` or
`ALREADY_BOOKED`.

## 2. History is part of the model

Two of the owner's questions are about the past: what plan someone was on when they booked, and what
happened in a disputed charge. The spreadsheet can't answer either, because it only shows each
member's current plan. It showed all of Kwame's bookings as MONTHLY, but his first four were made on
PAY_AS_YOU_GO.

- `membership` and `plan_price` store **periods** (`valid_from`, `valid_to`) instead of a "current"
  column. "Which plan on date X" is a range lookup (`date <@ daterange(...)`). The exclusion constraints
  guarantee that each lookup finds at most one row.
- Bookings are **cancelled**, never deleted (`status` and `cancelled_at`).
- An `audit_log` filled by triggers records the old and new row as `jsonb`, and the staff member who
  made each change. The application names that person once per transaction with
  `set_config('app.staff_id', ?, true)`.
- **None of it can be removed.** A `BEFORE DELETE` trigger refuses to delete bookings, plan periods
  and price periods ("cancel the booking instead", "close the period with valid_to instead"). The
  audit log is append-only. Every foreign key is `ON DELETE RESTRICT`, so members and staff with
  history are deactivated, not deleted. The Java demo shows this: deleting Kwame is refused, and he
  is deactivated instead.

## 3. Virtual classes need no rebuild

A virtual class is an ordinary `class_session` with `delivery_mode = 'VIRTUAL'`, a `meeting_url` and no
room. Capacity stays on the session, so:

- **Rules:** the capacity trigger, the trainer-overlap rule and the duplicate-booking rule apply
  unchanged.
- **Rooms:** the room-overlap rule ignores virtual sessions, because a missing room never conflicts.
- **Reports and plans:** all five business queries and the plan history work as they are.

Launching virtual classes is an `INSERT`, not a migration. This was tested: a virtual session with 1
place accepted one booking and refused the second.

Alternatives considered and rejected:

| Option | Why not |
|---|---|
| A separate `virtual_session` table | Duplicates the capacity rule, and every report would need a `UNION` |
| A fake "Online" room | Every virtual class would clash in the room-overlap rule |
| A subtype table for virtual-only details | Not needed yet. Worth it if virtual sessions gain several fields of their own, such as platform, passcode and recording link. |

## 4. Free-form notes belong in Postgres

The spreadsheet repeats each member's notes on every booking row, for example "Knee injury, avoid
high-impact moves", "Asthma, keep inhaler nearby" and "Pregnant, cleared by doctor". They describe the
member, not the booking, and most of them are health information.

They are stored as rows in `member_note` (member, author, category, text, time), not in a separate
document store:

- **Small and simple:** a few short notes per member, always read alongside that member. Nothing here
  needs a document database's flexible schema or scale.
- **Sensitive:** health notes need the same access control, backups, retention and audit as the
  member record. A second store would have to provide all of that again, and would be a second place
  for the data to leak from.
- **Structured enough:** a `category` (`HEALTH`, `GOAL`, `PREFERENCE`, `OTHER`) lets trainers see what
  matters before a class, and lets health notes be restricted separately from goals and preferences.
  The text itself stays free-form.
- **Kept with the member:** `ON DELETE RESTRICT` means notes can't be lost by accident. Erasing them on
  a member's request is a deliberate admin action that the audit log records.

## 5. Improvement beyond the brief: least-privilege roles

The brief says what the data must look like and which rules must hold. It doesn't say **who** may read
or change what. At a studio, different people need very different access. The front desk books
classes, trainers run them, the owner sets prices, and someone may only need the figures. Yet the data
mixes harmless facts with health notes, contact details, prices and the audit trail. So each job gets a
database role with only the access that job needs ([sql/roles.sql](sql/roles.sql)).

### Who can do what

| Role | Can | Can't |
|---|---|---|
| `akoma_owner` | Read and write everything, set prices, read the audit log | Edit the audit log, or delete booking, plan or price history. The triggers stop the owner too. |
| `akoma_front_desk` | Add and edit members, book and cancel, record plan changes, read the schedule and prices, add notes | Delete anything, change prices or sessions, read or write the audit log, **read health notes** |
| `akoma_trainer` | See who is booked by **name**, mark attendance, read all notes (an injury matters in class), add notes | See emails or phones, see prices or plans, book or cancel |
| `akoma_reporting` | Read sessions, bookings, plans and prices to answer Q1 and Q2 | Change anything, see contact details or notes |

Each member of staff logs in as their own user, which belongs to one role:
`CREATE ROLE esi LOGIN PASSWORD '…' IN ROLE akoma_front_desk`.

### How it works

- **Table privileges:** `GRANT SELECT, INSERT, UPDATE ON booking TO akoma_front_desk`. No staff role is
  granted `DELETE` on bookings, and only the owner gets `DELETE` at all.
- **Column privileges:** a trainer has `SELECT (member_id, full_name, is_active) ON member`, so selecting
  `email` or `phone` is refused. For bookings they have `UPDATE (status)` only. They can mark
  attendance, but not cancel, because cancelling also sets `cancelled_at`.
- **Row-level security** on `member_note`: the front desk's policy is `USING (category <> 'HEALTH')`.
  Health notes are filtered out of every query they run, while trainers and the owner still see them.
- **The rules still apply to everyone.** The capacity and audit triggers run as `SECURITY DEFINER`, with
  their owner's rights. A front-desk booking still takes the session lock and still writes to the
  audit log, even though the front desk has no right to edit sessions or touch `audit_log` directly.
  So nobody can fake or delete an audit entry.

### How it was tested

On the Neon database, 33 checks ran as each role (`SET ROLE`), each inside a transaction that was rolled
back. Examples:

- **Front desk:** books a class, but overbooking is still refused ("Session 6 is full"). Sees 3 notes and
  0 of the 3 health notes. Gets "permission denied" when trying to delete a booking, change a price or
  insert into `audit_log`.
- **Trainer:** marks attendance and reads the injury notes. Gets "permission denied" when selecting
  `email`.
- **Reporting:** answers Q1 and Q2, and can't update anything.
- **Audit:** a cancellation by the front desk still appears in the audit log as made by Esi.

### How it benefits the business

- **Protects members' health information.** Injury, asthma and pregnancy notes are seen only by the
  trainers who need them for safety, and by the owner. Ghana's Data Protection Act expects personal and
  health data to be limited to the people who need it.
- **Protects revenue.** Only the owner can change prices, so a price can't be lowered by mistake or as a
  favour at the front desk.
- **Keeps the audit trail trustworthy.** Nobody can write to or edit `audit_log` directly, so when the
  owner settles a disputed charge, the record of who did what can be believed.
- **Limits the damage of mistakes and stolen passwords.** A trainer's leaked login exposes names and
  class lists, not phone numbers, prices or the audit log. A reporting login can't change anything.
- **Lets the studio grow safely.** New staff are given a role instead of full access. Adding a
  bookkeeper or a second front-desk person is one `CREATE ROLE … IN ROLE …` line.

## 6. Limits and next steps

- **Staff identity:** the audit log takes "who did it" from `app.staff_id`, which the application sets.
  A logged-in user could set it to someone else. The next step is to link each login to its `staff`
  row and have the trigger read `session_user`. Trainers could then also be limited by row-level
  security to updating bookings in their own sessions.

- **Booking times:** the export has no booking time, so historical `booked_at` values use the class
  start time (A5).
- **Charges:** not modelled (A12). The plan and price history show what a member *should* have paid on
  any date. A `charge` table linked to bookings is the natural next step.
- **Class-pack credits:** not counted (A13). They can be derived later from bookings made during a
  CLASS_PACK period.
- **Overlapping classes:** a member booking two classes at the same time isn't blocked yet (A17). It's
  one more trigger if the owner wants it.
