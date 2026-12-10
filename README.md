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
| Java JDBC data-access layer (member, booking) and demo | `pom.xml`, `src/main/java/com/akoma/` |
| Design rationale and improvement (least-privilege roles) | [DESIGN.md](DESIGN.md), `sql/roles.sql` |

### How to run

1. Load the database, in this order:
   ```bash
   psql -h localhost -U postgres -f sql/schema.sql
   psql -h localhost -U postgres -f sql/seed.sql    # reports bookings 94 and 95 as refused
   psql -h localhost -U postgres -f sql/roles.sql
   psql -h localhost -U postgres -f sql/queries.sql
   ```
2. Copy `.env.example` to `.env` and set `DB_URL`, `DB_USER` and `DB_PASSWORD`.
3. Run the Java demo (Java 21). It runs in one transaction and rolls back, so it can be run again:
   ```bash
   mvn compile exec:java
   ```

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
