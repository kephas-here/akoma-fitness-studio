# Akoma Fitness Studio: Data and Business Questions

A PostgreSQL database for Akoma Fitness Studio, built from the lab brief and the spreadsheet
exports in `data/`. It keeps every member's plan history and booking history, refuses any booking
that would overfill a class, records who changed a booking or a price and when, and answers the
owner's questions in [BUSINESS_QUESTIONS.md](BUSINESS_QUESTIONS.md). A Java JDBC layer gives full
create, read, update and delete for members and bookings.

## Deliverables

| Deliverable (brief) | Where |
|---|---|
| Conceptual and logical ERD, with the ambiguity log (committed before the schema) | [MODEL.md](MODEL.md), diagrams in `docs/erd/` |
| Physical schema in 3NF with keys, referential actions and constraints, and seed data | [sql/schema.sql](sql/schema.sql), [sql/seed.sql](sql/seed.sql) |
| SQL answers to the business questions, each with a one-line note | [sql/queries.sql](sql/queries.sql), output in [docs/results/query-results.txt](docs/results/query-results.txt) |
| Java data-access layer over JDBC for two entities (member, booking), with a runnable demo | `src/main/java/com/akoma/`, tests in `src/test/java/com/akoma/`, build in [pom.xml](pom.xml) |
| Written design rationale | [DESIGN.md](DESIGN.md) |
| One improvement beyond the brief | [Least-privilege database roles](#one-improvement-beyond-the-brief-least-privilege-roles), [sql/roles.sql](sql/roles.sql) |

## One improvement beyond the brief: least-privilege roles

The brief says which rules the data must obey, but not who may read or change it. The studio's data
mixes class times with health notes, phone numbers, prices and the audit trail. `sql/roles.sql` gives
each job a database role with only what that job needs:

- the front desk books and cancels, but can't see health notes, change prices or touch the audit log;
- trainers see who is booked by name and can mark attendance, but can't see emails or phones;
- a reporting role reads only what Q1 and Q2 need, and can't change anything;
- only the owner sets prices, and no one, the owner included, can edit the audit log.

This protects members' health information, keeps prices and the audit trail trustworthy, and limits
what a leaked login can expose. The reasoning and the full table are in
[DESIGN.md, section 5](DESIGN.md#5-improvement-beyond-the-brief-least-privilege-roles).
`RoleAccessTest` checks every row of that table.

## Evidence

Each file starts with what was run and against which database: PostgreSQL 18.7 on Neon for all four.

| File | What it shows |
|---|---|
| `docs/results/query-results.txt` | Output of the five business queries |
| `docs/results/rules-check.txt` | 24 business-rule checks (overbooking, duplicates, history, virtual classes), all passed, plus the audit-name check |
| `docs/results/race-check.txt` | Two connections racing for the last seat: the second waits, then is refused |
| `docs/results/roles-check.txt` | 33 checks of what each role may and may not do, all passed |

These files were captured with a throwaway Node.js script that isn't in this repository. The same
checks are JUnit tests, so they can be rerun with `mvn test`: `BusinessRulesTest` has the 24 rule
checks plus the audit-name check (25 tests), `RoleAccessTest` has the 33 role checks, and `RaceTest`
repeats the race.

## Project structure

```text
.
├── README.md                  This file: deliverables, how to run, tests
├── MODEL.md                   ERDs and ambiguity log (committed before the schema)
├── DESIGN.md                  Design rationale and the improvement beyond the brief
├── BUSINESS_QUESTIONS.md      The questions the database must answer (given)
├── pom.xml                    Maven build: Java 21, PostgreSQL driver, JUnit
├── .env.example               Template for DB_URL, DB_USER, DB_PASSWORD
├── data/                      The given CSV exports (class_bookings, plans, plan_changes)
├── docs/
│   ├── erd/                   Conceptual and logical ERD images
│   └── results/               Recorded output: queries, rules, race, roles
├── sql/
│   ├── schema.sql             Tables, constraints, triggers, audit
│   ├── seed.sql               Sample data
│   ├── queries.sql            Answers to the business questions
│   └── roles.sql              Least-privilege database roles
└── src/
    ├── main/java/com/akoma/
    │   ├── Demo.java          Runnable demo (member and booking CRUD, capacity rule)
    │   ├── config/            DatabaseConfig (.env settings), Transaction (open, commit, close)
    │   ├── dao/               MemberDao, BookingDao, AuditDao, LookupDao, JdbcRows
    │   ├── exception/         BookingRefusedException, UnsavedMemberException, SetupException
    │   └── model/             Member, Booking, BookingStatus
    └── test/java/com/akoma/
        ├── DemoTest.java, TestDatabase.java
        ├── dao/               DaoDatabaseTest
        ├── exception/         BookingRefusedExceptionTest
        ├── model/             MemberTest
        └── rules/             BusinessRulesTest, RaceTest, RoleAccessTest, RolledBack
```

## Order of work

Oldest first: the model was committed before the schema.

| Commit | What |
|---|---|
| `0665c7e` | MODEL.md: ERDs and ambiguity log |
| `23212e5` | `sql/schema.sql` and `sql/seed.sql` |

## Prerequisites

- PostgreSQL 17 or later (`sql/schema.sql` targets 17). Everything here was tested on PostgreSQL
  18.7 (Neon), and every evidence file comes from that version.
- Java 21 and Maven 3.9. Tested with JDK 21.0.13 and Maven 3.9.16.

## How to run

1. Start PostgreSQL. Either use a hosted database such as Neon, or run it locally with Docker
   (version 18, the version tested):
   ```bash
   docker run --name labdb -e POSTGRES_PASSWORD=lab -p 5432:5432 -d postgres:18
   ```
2. Load the database, in this order:
   ```bash
   psql -h localhost -U postgres -f sql/schema.sql
   psql -h localhost -U postgres -f sql/seed.sql    # reports bookings 94 and 95 as refused
   psql -h localhost -U postgres -f sql/roles.sql
   psql -h localhost -U postgres -f sql/queries.sql
   ```
3. Copy `.env.example` to `.env` and set `DB_URL`, `DB_USER` and `DB_PASSWORD`.
4. Run the tests, then the demo. The demo runs in one transaction and rolls back, so it can be
   run again; `mvn compile exec:java -Dexec.args=--commit` keeps its changes.
   ```bash
   mvn test
   mvn compile exec:java
   ```

## Tests

`mvn test` against the Neon database on 2026-12-11 (schema, seed and roles loaded) ended with:

```text
Tests run: 81, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

| Test class | Tests | What it proves |
|---|---|---|
| `model/MemberTest` | 7 | A missing or blank name or email, or a missing join date, is refused with a domain message; `toString` never shows email or phone |
| `exception/BookingRefusedExceptionTest` | 5 | An unnamed check violation (the capacity trigger) maps to SESSION_FULL and 23505 to ALREADY_BOOKED; a check violation naming a table constraint, or any other error, is rethrown |
| `DemoTest` | 2 | Unknown arguments are a usage error (exit code 2) |
| `dao/DaoDatabaseTest` | 8 | Member CRUD, booking past capacity, double booking, cancelling, re-booking, moving into a full class |
| `rules/BusinessRulesTest` | 25 | The 24 business-rule checks (overbooking, duplicates, history, virtual classes) and the audit-name check |
| `rules/RaceTest` | 1 | Two connections racing for the last seat: the second waits, then is refused |
| `rules/RoleAccessTest` | 33 | What each database role may and may not do |

The database tests are tagged `database`. They need `DB_URL`, `DB_USER` and `DB_PASSWORD` from `.env`
and **fail** with a clear message when those are missing, so a run without a database cannot pass
unnoticed. To leave them out on purpose, run `mvn test -DexcludedGroups=database`. Each test runs
in a transaction that is rolled back, so the data is unchanged.

## Where checks and errors are handled

- **Business rules** (capacity, one booking per member per session, no deleting history) are enforced
  by the database, so every client gets them. The DAOs turn the two booking refusals into
  `BookingRefusedException` with a reason.
- **Input checks:** `Member` refuses a missing or blank name or email and a missing join date.
  `MemberDao.update` refuses an unsaved member. The database checks the rest (email shape,
  capacity, overlaps), so a client that skips the Java layer is still held to the rules.
- **Errors and logging:** the demo writes its walkthrough to standard output. Failures go to the JDK
  logger (`System.Logger`) in `Demo.run`, which returns exit code 1 for a database error and 2 for a
  usage or setup problem. Only `main` exits.
- **Parameters only:** every DAO statement is a `PreparedStatement` with `?` placeholders. The
  database tests run fixed SQL: constants in the test classes, and the queries in
  `sql/queries.sql`. No value is pasted into a statement at run time.
