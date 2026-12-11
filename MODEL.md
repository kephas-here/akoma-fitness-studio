# Akoma Fitness Studio: Data Model

Draft model and ambiguity log for the modelling check-in. Written **before** any schema.
Target database: PostgreSQL 17 or later (the committed results were produced on Neon, PostgreSQL 18.7). "Today" is **2025-02-28**, so "last month" is February 2025.

---

## 1. What the business needs

| Need (from the brief) | What the model must do |
|---|---|
| How full each class was last month | Store each scheduled session with its own capacity, and count active bookings against it, including sessions with no bookings |
| Which trainers are most booked | Each session is led by exactly one trainer |
| Which members have quietly stopped coming | Members are stored apart from bookings, so a member with no bookings still exists |
| Reconstruct a disputed charge or booking | Bookings are never deleted. Cancelling is a status change, and every change is audited |
| Which plan a member was on at any past date | Plan membership is a dated history, not a single "current plan" column |
| A class can **never** be booked past capacity | The database itself refuses the booking. This is not left to the application |
| Who changed a price or a booking, and when | Price history plus an audit log that records the staff member and a timestamp |
| Virtual classes are coming | A session is either in-person (has a room) or virtual (has a link), so this needs no rebuild |

---

## 2. Problems found in today's data

The CSVs show what goes wrong when the data lives in spreadsheets:

1. **An overbooked class.** Strength on 2025-02-07 12:00 (Priscilla O.) has capacity 8 but **9 bookings** (ids 86–94). This is exactly the failure the owner fears.
2. **A duplicate booking.** Row 95 repeats row 6 (Kwame Owusu, Pilates 2025-02-04 12:00), but with the email written `KWAME.O@example.com`. The same person appears twice because email matching is case-sensitive.
3. **A plan shown that he wasn't on.** The export only shows the *current* plan. `plan_changes.csv` shows Kwame was on PAY_AS_YOU_GO until 2025-02-10, yet his four bookings before that (02-03, 02-04, 02-05, 02-07) all say MONTHLY. A charge dispute answered from this export would be wrong.
4. **Repeated data (1NF/2NF/3NF violations).** Member name, email, phone, plan, class name, trainer and capacity are repeated on every booking row. The details depend on the member or the session, not on the booking.
5. **Notes stored on bookings.** The member notes are repeated on every booking. They describe the member, and they contain health information (injury, asthma, pregnancy).
6. **"Who changed it" is free text.** `changed_by` holds values like "Front desk (Esi)" and "Owner", which can't be linked to a person reliably.
7. **One price per plan, with no history.** `plans.csv` keeps a single price, so a price change would erase what past charges were based on.

---

## 3. Conceptual ERD

Entities and relationships only, in crow's foot notation.

![Conceptual ERD](docs/erd/erd-conceptual.png)

How to read it:
- A **member** makes zero or more **bookings**. Each booking is for exactly one **class session**. This resolves the many-to-many between members and sessions.
- A **member** holds one or more **memberships** over time, each for exactly one **plan**. Their history is the list of memberships.
- A **class session** is one scheduled run of a **class type** (Yoga, Spin, …), led by one **trainer**, in **zero or one room**. A virtual session has no room.
- A **trainer** is a member of **staff**. Staff also record plan changes, set prices, write notes, and appear in the audit log.

---

## 4. Logical ERD

Split into three areas so each stays readable, plus one view of the whole model. `PK` = primary key,
`FK` = foreign key, `UQ` = unique; every column is `NOT NULL` unless marked `NULL`. The header colour
shows the kind of table: green people, blue scheduling & booking, yellow lookup, pink history & audit.
`member` and `staff` appear in more than one diagram where they connect.

**4a. Membership & billing:** plan and price history
![Logical ERD: membership and billing](docs/erd/erd-logical-membership.png)

**4b. Scheduling & booking:** where capacity is enforced
![Logical ERD: scheduling and booking](docs/erd/erd-logical-scheduling.png)

**4c. People, notes & audit:** who did what, and when
![Logical ERD: people, notes and audit](docs/erd/erd-logical-people-audit.png)

**4d. The whole logical model:** all 12 tables in one view
![Logical ERD: full model](docs/erd/erd-logical-full.png)

### Normalisation in one line per decision
- **1NF:** one value per column. Notes become rows in `member_note`, not a text blob repeated on bookings.
- **2NF:** booking columns depend on the whole booking. Member and session details move out to their own tables.
- **3NF:** no column depends on another non-key column. Trainer name lives on `trainer`, not on the session. Price lives on `plan_price`, not on the membership. The class name lives on `class_type`.
- `class_session.capacity` is **not** a 3NF violation. It belongs to the session (a room or a virtual class can change it). `class_type.default_capacity` is only the suggested starting value.

---

## 5. Business rules and how the database will enforce them

| Rule | Enforcement (planned) |
|---|---|
| **A session can never hold more active bookings than its capacity** | A `BEFORE INSERT OR UPDATE` trigger on `booking` locks the session row (`SELECT … FOR UPDATE`) and then counts bookings whose status isn't `CANCELLED`. If the count would exceed `capacity`, it raises an exception. The lock makes two simultaneous "last seat" bookings run one after the other, so only one wins. A trigger on `class_session` also blocks lowering capacity below the current booking count. |
| A member can't hold two active bookings for the same session | A partial unique index on `booking(member_id, session_id) WHERE status <> 'CANCELLED'`. A member can rebook after cancelling. |
| One email = one member, regardless of capitalisation | `email citext UNIQUE` |
| A member is on at most one plan at any moment | `EXCLUDE USING gist (member_id WITH =, daterange(valid_from, valid_to) WITH &&)` |
| A plan has at most one price at any moment | Same `EXCLUDE` pattern on `plan_price(plan_id, period)` |
| A trainer can't lead two overlapping sessions | `EXCLUDE USING gist (trainer_id WITH =, tstzrange(starts_at, ends_at) WITH &&)` |
| A room can't host two overlapping sessions | The same `EXCLUDE` on `room_id`. `NULL` room ids (virtual sessions) never conflict. |
| An in-person session has a room and a virtual one has a link | `CHECK ((delivery_mode='IN_PERSON' AND room_id IS NOT NULL AND meeting_url IS NULL) OR (delivery_mode='VIRTUAL' AND room_id IS NULL AND meeting_url IS NOT NULL))` |
| Capacity can't exceed the room's size | Checked by trigger, since a `CHECK` can't read another table |
| History is never lost | `ON DELETE RESTRICT` on every FK into `booking`, `membership`, `plan_price` and `audit_log`. Members and staff are deactivated, never deleted. Bookings are cancelled, never deleted. |

### Referential actions

| Foreign key | ON DELETE | Business reason |
|---|---|---|
| booking → member | RESTRICT | A member's booking history must survive for disputes |
| booking → class_session | RESTRICT | A session with bookings is cancelled, not erased |
| membership → member / plan | RESTRICT | Plan history is the evidence for past charges |
| plan_price → plan | RESTRICT | Old prices explain old charges |
| class_session → trainer / class_type | RESTRICT | Past sessions must still say who led them and what they were |
| class_session → room | RESTRICT | A room can't be removed while sessions reference it |
| member_note → member | RESTRICT | Notes go when a member is deactivated, not deleted. Erasure on request (data-protection law) is a deliberate, audited admin action |
| audit_log → staff | RESTRICT (column nullable for system changes such as the seed load) | Staff are deactivated, never deleted, so the trail always says who made each change |

All `ON UPDATE` actions are left at the default (`NO ACTION`), because surrogate keys never change.

---

## 6. History and audit

- **Plan history:** `membership` has one row per period on a plan. "Which plan was Yaa on, on 2025-02-01?" is the row whose `[valid_from, valid_to)` range contains that date. A plan change closes the current row (`valid_to = change date`) and opens a new one, with the staff member who recorded it.
- **Price history:** `plan_price` works the same way. Combined with `membership`, it says what a member *should* have been charged on any date.
- **Booking history:** bookings are never deleted. Cancelling sets `status` and `cancelled_at`.
- **Who changed what:** triggers on `booking`, `plan_price`, `membership`, `class_session` and `member_note` write old and new rows as `jsonb` to `audit_log`. The application tells the database who is acting with `SET LOCAL app.staff_id = …` inside each transaction, and the trigger reads it.

---

## 7. The planned change: virtual classes

A virtual class is a `class_session` with `delivery_mode = 'VIRTUAL'`, a `meeting_url` and no `room_id`. Capacity stays on the session, so the capacity trigger, the trainer-overlap rule, bookings, plan history and all five business queries work unchanged. Launching virtual classes is an `INSERT`, not a migration.

Rejected alternatives:
- **A separate `virtual_session` table.** This would duplicate the capacity rule and force a `UNION` in every report.
- **A fake "Online" room.** This would break the room-overlap rule, because every virtual class would clash.
- **A subtype table for virtual-only details.** Worth doing later if virtual sessions gain several of their own fields (platform, passcode, recording link).

---

## 8. Ambiguity log

| # | Ambiguity | Decision | Why |
|---|---|---|---|
| A1 | Is capacity set per class type or per session? | Per **session**, with a default on the class type | Rooms and virtual classes can differ. The rule must check the session that is actually booked. |
| A2 | Do cancelled bookings count toward capacity? | **No.** Only `BOOKED`, `ATTENDED` and `NO_SHOW` count. | A cancelled spot is free again. No-shows held the spot, so they count. |
| A3 | The overbooked Strength session on 2025-02-07 has 9 bookings for 8 places. Which one goes? | Load the first 8 by booking id. Booking **94 (Esi Quaye)** is the 9th and is rejected by the trigger. It's documented as a data-cleaning finding. | First come, first served. Loading it proves the rule works. |
| A4 | Row 95 duplicates row 6, with a capitalised email | Same person and same session, so the row is **dropped as a duplicate** | Emails are treated as case-insensitive (`citext`) |
| A5 | The export has no booking timestamp, only the class time | For historical rows, `booked_at` = the session's start time. New bookings record the real time. | Plan-at-booking (Q4) needs a date. The class date is the best evidence available. Noted as a limitation. |
| A6 | When does a plan change take effect? | From the **start of `changed_on`**. The new plan applies to bookings that day. | It's the simplest rule the front desk can apply consistently. Kwame's 2025-02-10 booking is therefore MONTHLY. |
| A7 | What plan was a member on before their first logged change, and since when? | The `old_plan` from the log applies from the member's join date | The log only records changes. Kwame was on PAY_AS_YOU_GO and Yaa was on MONTHLY before their changes. |
| A8 | Join dates aren't in the data | Seed `joined_on = 2025-01-01` for existing members | Needed to start plan history. Marked as an assumption to confirm with the owner. |
| A9 | Session length isn't in the data | **60 minutes** | Needed for the trainer and room overlap rules |
| A10 | Rooms aren't in the data | Model `room` anyway and seed assumed rooms (Studio A, Studio B, Spin Room) | The double-booking rule needs it, and virtual classes are defined by having no room |
| A11 | Is a trainer a member of staff? | **Yes.** `trainer` is a 1:1 subtype of `staff`. | Trainers may also change bookings or write notes, so they need to appear in the audit trail |
| A12 | Charges and payments aren't in the data | **Not modelled in v1.** The plan and price history let you reconstruct what *should* have been charged. A `charge` table is the natural next step. | Stays within the brief's questions. Noted as an extension. |
| A13 | How do class-pack credits (10 classes) work? | **Out of scope.** The plan is recorded, but credits aren't counted. | The brief asks no question about credits. Can be derived later from bookings during a CLASS_PACK period. |
| A14 | What counts as "quietly stopped coming"? | No non-cancelled booking for a session starting in the last 30 days (**2025-01-29 to 2025-02-28**), including members who never booked | Taken from the business questions. Uses bookings because attendance isn't recorded in the data. |
| A15 | Which timezone? | `timestamptz`, with the studio in **Africa/Accra (UTC+0)** | Keeps virtual classes with remote members unambiguous |
| A16 | Do free-form notes belong in this database? | **Yes, as `member_note` rows in Postgres** | They're small, always read alongside the member, and are sensitive health data that needs the same access control, backups and audit. A separate document store adds cost and risk for no gain. The full reasoning goes in the design rationale. |
| A17 | Can a member book two overlapping sessions? | **Not blocked in v1** | The brief doesn't name it. It's easy to add later with a trigger. |
| A18 | Member phone numbers | Stored as `text` | Keeps the leading zero. Phone numbers aren't used in arithmetic. |
| A19 | Who are "Owner" and "Front desk (Esi)"? | Two `staff` rows, named `Owner` and `Esi` (roles `OWNER`, `FRONT_DESK`). Front-desk Esi is **not** assumed to be the member Esi Quaye. | The owner's name isn't in the data. Linking staff to a member record would be a guess. |
| A20 | Opening plan periods, today's prices and the imported notes have no recorded author | Attributed to the **Owner** account during the seed load | The author columns are `NOT NULL`. The owner is the account of record for data that predates the system. |
| A21 | Note categories | `HEALTH`, `GOAL`, `PREFERENCE`, `OTHER`, assigned from the note text when loading | Lets health notes be found and protected separately from goals and preferences |

---

## 9. Mapping to the business questions

| Question | Tables used | Notes |
|---|---|---|
| Q1 How full was each class in February? | class_session ⟕ booking, class_type | `LEFT JOIN`, with the status filter in `ON`, so empty sessions show 0% |
| Q2 Most-booked trainers | trainer ⟕ class_session ⟕ booking | Ranked with `RANK()`. Trainers with zero bookings still appear. |
| Q3 Members who stopped coming | member ⟕ booking ⟕ class_session | `LEFT JOIN` / `NOT EXISTS` on the last 30 days. Includes members who never booked. |
| Q4 Kwame's booking history with plan at the time | booking, class_session, class_type, membership, plan | Join on `booked_at::date <@ daterange(valid_from, valid_to)` |
| Q5 Yaa's plan on 2025-02-01 | membership, plan | The same range-containment lookup |
