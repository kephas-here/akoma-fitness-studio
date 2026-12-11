# Akoma Fitness Studio: Data and Business Questions

Starter materials for the **Database Fundamentals** applied lab. Read the lab brief
alongside these files; it explains the business and how your work is assessed.
There is no starter code: you design and build the database from the brief.

## This submission

| Deliverable | Where |
|---|---|
| Draft ERDs and ambiguity log (committed before the schema) | [MODEL.md](MODEL.md), diagrams in `docs/erd/` |
| Schema (3NF, overbooking made impossible) and seed data | `sql/schema.sql`, `sql/seed.sql` |
| Answers to the business questions, each with a one-line note | `sql/queries.sql`, output in `docs/results/query-results.txt` |
| Java JDBC data-access layer (member, booking), demo and tests | `pom.xml`, `src/main/java/com/akoma/`, `src/test/java/com/akoma/` |
| Design rationale and improvement (least-privilege roles) | [DESIGN.md](DESIGN.md), `sql/roles.sql` |

Evidence, all run against PostgreSQL 18.7 on Neon (each file starts with what was run and when):

| File | What it shows |
|---|---|
| `docs/results/query-results.txt` | Output of the five business queries |
| `docs/results/rules-check.txt` | 24 business-rule checks: overbooking, duplicates, history, virtual classes (24 passed) |
| `docs/results/race-check.txt` | Two connections racing for the last seat: the second is refused |
| `docs/results/roles-check.txt` | 33 checks of what each role may and may not do (33 passed) |

The rule, race and role result files were first captured with a throwaway Node.js script that is
not part of this repository. The same checks are now JUnit tests in `src/test/java/com/akoma/rules/`
(`BusinessRulesTest`, `RaceTest`, `RoleAccessTest`), so anyone can rerun them with `mvn test` against
their own database; the `.txt` files are the recorded output of the earlier run.

### Project structure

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

Order of work, oldest first: the model was committed before the schema.

| Commit | What |
|---|---|
| `0665c7e` | MODEL.md: ERDs and ambiguity log |
| `23212e5` | `sql/schema.sql` and `sql/seed.sql` |

### Prerequisites

PostgreSQL 17 or later, Java 21 and Maven 3.9. Tested on PostgreSQL 18.7 (Neon), JDK 21.0.13 and
Maven 3.9.16; every evidence file above comes from that PostgreSQL version.

### How to run

1. Load the database, in this order:
   ```bash
   psql -h localhost -U postgres -f sql/schema.sql
   psql -h localhost -U postgres -f sql/seed.sql    # reports bookings 94 and 95 as refused
   psql -h localhost -U postgres -f sql/roles.sql
   psql -h localhost -U postgres -f sql/queries.sql
   ```
2. Copy `.env.example` to `.env` and set `DB_URL`, `DB_USER` and `DB_PASSWORD`.
3. Run the tests, then the demo. The demo runs in one transaction and rolls back, so it can be
   run again; `mvn compile exec:java -Dexec.args=--commit` keeps its changes.
   ```bash
   mvn test
   mvn compile exec:java
   ```

### Tests

`mvn test` runs every test below.

| Test class | What it proves |
|---|---|
| `model/MemberTest` | A member needs a name, email and join date; `toString` never shows email or phone |
| `exception/BookingRefusedExceptionTest` | An unnamed check violation (the capacity trigger) maps to SESSION_FULL, 23505 to ALREADY_BOOKED, anything else is rethrown |
| `DemoTest` | Unknown arguments are a usage error (exit code 2) |
| `dao/DaoDatabaseTest` | Member CRUD, booking past capacity, double booking, cancelling, re-booking, moving into a full class |
| `rules/BusinessRulesTest` | The business-rule checks: overbooking, duplicates, history, virtual classes, audit names |
| `rules/RaceTest` | Two connections racing for the last seat: the second is refused |
| `rules/RoleAccessTest` | What each database role may and may not do |

The database tests are tagged `database`. They need `DB_URL`, `DB_USER` and `DB_PASSWORD` from `.env`
and **fail** with a clear message when those are missing, so a run without a database cannot pass
unnoticed. To leave them out on purpose, run `mvn test -DexcludedGroups=database`. Each test runs
in a transaction that is rolled back, so the data is unchanged.

### Where checks and errors are handled

- **Business rules** (capacity, one booking per member per session, no deleting history) are enforced
  by the database, so every client gets them. The DAOs turn the two booking refusals into
  `BookingRefusedException` with a reason.
- **Input checks:** `Member` refuses a blank name or email. `MemberDao.update` refuses an unsaved member.
- **Errors and logging:** the demo writes its walkthrough to standard output. Failures go to the JDK
  logger (`System.Logger`) in `Demo.run`, which returns exit code 1 for a database error and 2 for a
  usage or setup problem. Only `main` exits.

## What you are given

- `data/class_bookings.csv`, `data/plans.csv`, `data/plan_changes.csv`: today's records.
- `BUSINESS_QUESTIONS.md`: the questions your database and SQL must answer, and the
  rule it must enforce. Your schema and queries are checked against it.

The files are exports from how the business keeps its records today. They are messy
on purpose. Read them before you design anything: they show what goes wrong when the
data lives this way.

## Setting up PostgreSQL

The lab uses **PostgreSQL**. The quickest setup is Docker:

```bash
docker run --name labdb -e POSTGRES_PASSWORD=lab -p 5432:5432 -d postgres:17
```

Then connect with any client (psql, IntelliJ's database tool, DBeaver) to
`localhost:5432`, user `postgres`, password `lab`. Load the CSV files with your
client's import tool or with `\copy` in psql.

## What you hand in

See the lab brief for the full list. In short:

1. **MODEL.md**, committed before you write any schema: your draft ERD and your
   ambiguity log. Your reviewer reads it, and when it was committed, in the live review.
2. Your schema (DDL) and seed-data scripts. Your constraints must make an overbooked class impossible.
3. Your SQL answers to every question in `BUSINESS_QUESTIONS.md`, each with a one-line note.
4. A Java data-access layer over JDBC for two of your entities, with full create, read,
   update and delete and a small runnable demo. Every query must use parameters: never
   build SQL by pasting values into a string.
5. Your design rationale and one improvement beyond the brief.
