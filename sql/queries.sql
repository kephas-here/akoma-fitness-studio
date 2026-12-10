-- =====================================================================
-- Akoma Fitness Studio: answers to BUSINESS_QUESTIONS.md
-- Run after schema.sql and seed.sql. Output: docs/results/query-results.txt
-- "Today" is 2025-02-28 and "last month"
-- is February 2025, in studio time (Africa/Accra, UTC+0, A15).
-- A booking "counts" unless it is CANCELLED (A2): BOOKED, ATTENDED and NO_SHOW
-- all held a place.
-- Values that would be parameters in the application (dates, member names)
-- sit in a "params" CTE at the top of each query, so they are easy to change.
-- =====================================================================


-- ---------------------------------------------------------------------
-- Q1. How full was each class last month?
-- Note: LEFT JOIN with the status filter inside ON, so a session nobody booked
--       still appears with 0 booked and 0%, instead of disappearing.
-- ---------------------------------------------------------------------
WITH params AS (
    SELECT TIMESTAMPTZ '2025-02-01 00:00 Africa/Accra' AS month_start,
           TIMESTAMPTZ '2025-03-01 00:00 Africa/Accra' AS month_end
)
SELECT cs.session_id,
       ct.name                                                    AS class,
       to_char(cs.starts_at AT TIME ZONE 'Africa/Accra', 'Dy DD Mon HH24:MI') AS starts,
       t.display_name                                             AS trainer,
       count(b.booking_id)                                        AS booked,
       cs.capacity,
       round(100.0 * count(b.booking_id) / cs.capacity, 1)        AS pct_full
FROM params p
JOIN class_session cs ON cs.starts_at >= p.month_start AND cs.starts_at < p.month_end
JOIN class_type ct    ON ct.class_type_id = cs.class_type_id
JOIN trainer t        ON t.trainer_id = cs.trainer_id
LEFT JOIN booking b   ON b.session_id = cs.session_id
                     AND b.status <> 'CANCELLED'
GROUP BY cs.session_id, ct.name, cs.starts_at, t.display_name, cs.capacity
ORDER BY cs.starts_at;


-- ---------------------------------------------------------------------
-- Q2. Which trainers are the most booked?
-- Note: starts from trainer and LEFT JOINs February sessions and their bookings,
--       so a trainer with no February bookings still appears (with 0);
--       RANK() gives tied trainers the same position.
-- ---------------------------------------------------------------------
WITH params AS (
    SELECT TIMESTAMPTZ '2025-02-01 00:00 Africa/Accra' AS month_start,
           TIMESTAMPTZ '2025-03-01 00:00 Africa/Accra' AS month_end
)
SELECT RANK() OVER (ORDER BY count(b.booking_id) DESC) AS rank,
       t.display_name                                  AS trainer,
       count(DISTINCT cs.session_id)                   AS sessions_led,
       count(b.booking_id)                             AS bookings,
       round(count(b.booking_id)::numeric
             / NULLIF(count(DISTINCT cs.session_id), 0), 1) AS avg_per_session
FROM params p
CROSS JOIN trainer t
LEFT JOIN class_session cs ON cs.trainer_id = t.trainer_id
                          AND cs.starts_at >= p.month_start
                          AND cs.starts_at <  p.month_end
LEFT JOIN booking b        ON b.session_id = cs.session_id
                          AND b.status <> 'CANCELLED'
GROUP BY t.trainer_id, t.display_name
ORDER BY rank, trainer;


-- ---------------------------------------------------------------------
-- Q3. Which members have quietly stopped coming?
-- Note: NOT EXISTS finds active members with no non-cancelled booking for a class
--       in the last 30 days (2025-01-29 up to the end of 2025-02-28, A14);
--       members who never booked have no bookings at all, so they are included too.
-- ---------------------------------------------------------------------
WITH params AS (
    SELECT DATE '2025-02-28' AS today
),
win AS (
    SELECT ((today - 30)::timestamp AT TIME ZONE 'Africa/Accra') AS from_ts,
           ((today + 1)::timestamp  AT TIME ZONE 'Africa/Accra') AS to_ts
    FROM params
)
SELECT m.member_id,
       m.full_name,
       m.email,
       m.phone,
       (SELECT max(cs.starts_at AT TIME ZONE 'Africa/Accra')::date
        FROM booking b JOIN class_session cs ON cs.session_id = b.session_id
        WHERE b.member_id = m.member_id AND b.status <> 'CANCELLED') AS last_class_on   -- NULL = never booked
FROM member m, win w
WHERE m.is_active
  AND NOT EXISTS (
        SELECT 1
        FROM booking b
        JOIN class_session cs ON cs.session_id = b.session_id
        WHERE b.member_id = m.member_id
          AND b.status <> 'CANCELLED'
          AND cs.starts_at >= w.from_ts
          AND cs.starts_at <  w.to_ts)
ORDER BY last_class_on NULLS FIRST, m.full_name;


-- ---------------------------------------------------------------------
-- Q4. A member's booking history, for a disputed charge (Kwame Owusu).
-- Note: each booking is matched to the membership row whose [valid_from, valid_to)
--       range contains the booking date, and to the plan price in force that day,
--       so it shows the plan he was really on, not his current plan.
--       Cancelled bookings are listed too: they are part of the history.
-- ---------------------------------------------------------------------
WITH params AS (
    SELECT 'kwame.o@example.com'::citext AS member_email
)
SELECT b.booking_id,
       ct.name                                                        AS class,
       to_char(cs.starts_at AT TIME ZONE 'Africa/Accra', 'Dy DD Mon YYYY HH24:MI') AS class_time,
       t.display_name                                                 AS trainer,
       b.status,
       (b.booked_at AT TIME ZONE 'Africa/Accra')::date                AS booked_on,
       p.code                                                         AS plan_at_booking,
       pp.price_ghs                                                   AS plan_price_ghs,
       p.billing_unit
FROM params x
JOIN member m          ON m.email = x.member_email
JOIN booking b         ON b.member_id = m.member_id
JOIN class_session cs  ON cs.session_id = b.session_id
JOIN class_type ct     ON ct.class_type_id = cs.class_type_id
JOIN trainer t         ON t.trainer_id = cs.trainer_id
LEFT JOIN membership ms ON ms.member_id = m.member_id
                       AND (b.booked_at AT TIME ZONE 'Africa/Accra')::date
                           <@ daterange(ms.valid_from, ms.valid_to)
LEFT JOIN plan p        ON p.plan_id = ms.plan_id
LEFT JOIN plan_price pp ON pp.plan_id = ms.plan_id
                       AND (b.booked_at AT TIME ZONE 'Africa/Accra')::date
                           <@ daterange(pp.valid_from, pp.valid_to)
ORDER BY cs.starts_at, b.booking_id;


-- ---------------------------------------------------------------------
-- Q5. Which plan was a member on, on a given date? (Yaa Boateng on 2025-02-01)
-- Note: finds the membership row whose [valid_from, valid_to) range contains the date;
--       the exclusion constraint guarantees there is at most one, and a LEFT JOIN
--       still returns the member (with no plan) if they had none that day.
-- ---------------------------------------------------------------------
WITH params AS (
    SELECT 'yaa.b@example.com'::citext AS member_email,
           DATE '2025-02-01'           AS on_date
)
SELECT m.full_name,
       x.on_date,
       p.code         AS plan,
       ms.valid_from  AS plan_since,
       ms.valid_to    AS plan_until,      -- NULL = still on it
       pp.price_ghs   AS price_that_day,
       p.billing_unit
FROM params x
JOIN member m           ON m.email = x.member_email
LEFT JOIN membership ms ON ms.member_id = m.member_id
                       AND x.on_date <@ daterange(ms.valid_from, ms.valid_to)
LEFT JOIN plan p        ON p.plan_id = ms.plan_id
LEFT JOIN plan_price pp ON pp.plan_id = ms.plan_id
                       AND x.on_date <@ daterange(pp.valid_from, pp.valid_to);
