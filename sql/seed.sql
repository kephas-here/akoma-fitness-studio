-- =====================================================================
-- Akoma Fitness Studio: seed data (run after schema.sql)
-- Loads the three CSV exports into temporary staging tables exactly as they are,
-- then cleans them into the normalised tables. Every assumption is tagged with
-- its entry in the MODEL.md ambiguity log (A1-A18).
-- =====================================================================

-- Run once on a fresh schema. To reload, run schema.sql again first: bookings and
-- history can't be deleted, and the audit log is append-only.

-- ---------------------------------------------------------------------
-- 1. Raw exports, copied verbatim from data/*.csv
-- ---------------------------------------------------------------------
CREATE TEMP TABLE stg_booking (
    booking_id int, member_name text, member_email text, member_phone text,
    current_plan text, class_name text, trainer text, class_capacity int,
    class_datetime timestamp, member_notes text
);

INSERT INTO stg_booking VALUES
    (1, 'Ama Darko', 'ama.d@example.com', '0244332211', 'MONTHLY', 'HIIT', 'Daniel K.', 10, '2025-02-03 07:00', NULL),
    (2, 'Kwame Owusu', 'kwame.o@example.com', '0201234567', 'MONTHLY', 'HIIT', 'Daniel K.', 10, '2025-02-03 07:00', NULL),
    (3, 'Akosua Mensah', 'akosua.m@example.com', '0244000111', 'MONTHLY', 'HIIT', 'Daniel K.', 10, '2025-02-03 07:00', 'Knee injury, avoid high-impact moves'),
    (4, 'Esi Quaye', 'esi.q@example.com', '0244880007', 'CLASS_PACK', 'HIIT', 'Daniel K.', 10, '2025-02-03 07:00', 'Asthma, keep inhaler nearby'),
    (5, 'Yaw Antwi', 'yaw.a@example.com', '0208765432', 'CLASS_PACK', 'HIIT', 'Daniel K.', 10, '2025-02-03 07:00', 'Wants to lose 5 kg'),
    (6, 'Kwame Owusu', 'kwame.o@example.com', '0201234567', 'MONTHLY', 'Pilates', 'Comfort A.', 8, '2025-02-04 12:00', NULL),
    (7, 'Ama Darko', 'ama.d@example.com', '0244332211', 'MONTHLY', 'Pilates', 'Comfort A.', 8, '2025-02-04 12:00', NULL),
    (8, 'Akosua Mensah', 'akosua.m@example.com', '0244000111', 'MONTHLY', 'Pilates', 'Comfort A.', 8, '2025-02-04 12:00', 'Knee injury, avoid high-impact moves'),
    (9, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Pilates', 'Comfort A.', 8, '2025-02-04 12:00', NULL),
    (10, 'Yaw Antwi', 'yaw.a@example.com', '0208765432', 'CLASS_PACK', 'Pilates', 'Comfort A.', 8, '2025-02-04 12:00', 'Wants to lose 5 kg'),
    (11, 'Esi Quaye', 'esi.q@example.com', '0244880007', 'CLASS_PACK', 'Yoga', 'Comfort A.', 12, '2025-02-05 18:00', 'Asthma, keep inhaler nearby'),
    (12, 'Kwame Owusu', 'kwame.o@example.com', '0201234567', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-02-05 18:00', NULL),
    (13, 'Ama Darko', 'ama.d@example.com', '0244332211', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-02-05 18:00', NULL),
    (14, 'Yaw Antwi', 'yaw.a@example.com', '0208765432', 'CLASS_PACK', 'Yoga', 'Comfort A.', 12, '2025-02-05 18:00', 'Wants to lose 5 kg'),
    (15, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'Yoga', 'Comfort A.', 12, '2025-02-05 18:00', 'Pregnant, cleared by doctor for gentle classes'),
    (16, 'Akosua Mensah', 'akosua.m@example.com', '0244000111', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-02-05 18:00', 'Knee injury, avoid high-impact moves'),
    (17, 'Yaa Boateng', 'yaa.b@example.com', '0209988776', 'CLASS_PACK', 'Yoga', 'Comfort A.', 12, '2025-02-05 18:00', 'Training for a 10k in April'),
    (18, 'Kofi Adjei', 'kofi.a@example.com', '0559911223', 'CLASS_PACK', 'Yoga', 'Comfort A.', 12, '2025-02-05 18:00', 'Prefers morning classes'),
    (19, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-02-05 18:00', NULL),
    (20, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'Spin', 'Daniel K.', 10, '2025-02-06 07:00', 'Pregnant, cleared by doctor for gentle classes'),
    (21, 'Akosua Mensah', 'akosua.m@example.com', '0244000111', 'MONTHLY', 'Spin', 'Daniel K.', 10, '2025-02-06 07:00', 'Knee injury, avoid high-impact moves'),
    (22, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Spin', 'Daniel K.', 10, '2025-02-06 07:00', NULL),
    (23, 'Yaw Antwi', 'yaw.a@example.com', '0208765432', 'CLASS_PACK', 'Spin', 'Daniel K.', 10, '2025-02-06 07:00', 'Wants to lose 5 kg'),
    (24, 'Ama Darko', 'ama.d@example.com', '0244332211', 'MONTHLY', 'Spin', 'Daniel K.', 10, '2025-02-06 07:00', NULL),
    (25, 'Kofi Adjei', 'kofi.a@example.com', '0559911223', 'CLASS_PACK', 'Yoga', 'Comfort A.', 12, '2025-02-10 12:00', 'Prefers morning classes'),
    (26, 'Kwame Owusu', 'kwame.o@example.com', '0201234567', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-02-10 12:00', NULL),
    (27, 'Yaw Antwi', 'yaw.a@example.com', '0208765432', 'CLASS_PACK', 'Yoga', 'Comfort A.', 12, '2025-02-10 12:00', 'Wants to lose 5 kg'),
    (28, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-02-10 12:00', NULL),
    (29, 'Akosua Mensah', 'akosua.m@example.com', '0244000111', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-02-10 12:00', 'Knee injury, avoid high-impact moves'),
    (30, 'Yaa Boateng', 'yaa.b@example.com', '0209988776', 'CLASS_PACK', 'Spin', 'Daniel K.', 10, '2025-02-11 18:00', 'Training for a 10k in April'),
    (31, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'Spin', 'Daniel K.', 10, '2025-02-11 18:00', 'Pregnant, cleared by doctor for gentle classes'),
    (32, 'Yaw Antwi', 'yaw.a@example.com', '0208765432', 'CLASS_PACK', 'Strength', 'Priscilla O.', 8, '2025-02-12 07:00', 'Wants to lose 5 kg'),
    (33, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Strength', 'Priscilla O.', 8, '2025-02-12 07:00', NULL),
    (34, 'Yaa Boateng', 'yaa.b@example.com', '0209988776', 'CLASS_PACK', 'HIIT', 'Daniel K.', 10, '2025-02-13 12:00', 'Training for a 10k in April'),
    (35, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'HIIT', 'Daniel K.', 10, '2025-02-13 12:00', 'Pregnant, cleared by doctor for gentle classes'),
    (36, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'HIIT', 'Daniel K.', 10, '2025-02-13 12:00', NULL),
    (37, 'Kofi Adjei', 'kofi.a@example.com', '0559911223', 'CLASS_PACK', 'HIIT', 'Daniel K.', 10, '2025-02-13 12:00', 'Prefers morning classes'),
    (38, 'Ama Darko', 'ama.d@example.com', '0244332211', 'MONTHLY', 'HIIT', 'Daniel K.', 10, '2025-02-13 12:00', NULL),
    (39, 'Ama Darko', 'ama.d@example.com', '0244332211', 'MONTHLY', 'Pilates', 'Comfort A.', 8, '2025-02-14 18:00', NULL),
    (40, 'Kwame Owusu', 'kwame.o@example.com', '0201234567', 'MONTHLY', 'Pilates', 'Comfort A.', 8, '2025-02-14 18:00', NULL),
    (41, 'Esi Quaye', 'esi.q@example.com', '0244880007', 'CLASS_PACK', 'Pilates', 'Comfort A.', 8, '2025-02-14 18:00', 'Asthma, keep inhaler nearby'),
    (42, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'Pilates', 'Comfort A.', 8, '2025-02-14 18:00', 'Pregnant, cleared by doctor for gentle classes'),
    (43, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Pilates', 'Comfort A.', 8, '2025-02-14 18:00', NULL),
    (44, 'Akosua Mensah', 'akosua.m@example.com', '0244000111', 'MONTHLY', 'Strength', 'Priscilla O.', 8, '2025-02-17 18:00', 'Knee injury, avoid high-impact moves'),
    (45, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'Strength', 'Priscilla O.', 8, '2025-02-17 18:00', 'Pregnant, cleared by doctor for gentle classes'),
    (46, 'Ama Darko', 'ama.d@example.com', '0244332211', 'MONTHLY', 'Strength', 'Priscilla O.', 8, '2025-02-17 18:00', NULL),
    (47, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Strength', 'Priscilla O.', 8, '2025-02-17 18:00', NULL),
    (48, 'Kwame Owusu', 'kwame.o@example.com', '0201234567', 'MONTHLY', 'Strength', 'Priscilla O.', 8, '2025-02-17 18:00', NULL),
    (49, 'Kofi Adjei', 'kofi.a@example.com', '0559911223', 'CLASS_PACK', 'HIIT', 'Daniel K.', 10, '2025-02-18 07:00', 'Prefers morning classes'),
    (50, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'HIIT', 'Daniel K.', 10, '2025-02-18 07:00', NULL),
    (51, 'Kwame Owusu', 'kwame.o@example.com', '0201234567', 'MONTHLY', 'HIIT', 'Daniel K.', 10, '2025-02-18 07:00', NULL),
    (52, 'Yaa Boateng', 'yaa.b@example.com', '0209988776', 'CLASS_PACK', 'HIIT', 'Daniel K.', 10, '2025-02-18 07:00', 'Training for a 10k in April'),
    (53, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Pilates', 'Comfort A.', 8, '2025-02-19 12:00', NULL),
    (54, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'Pilates', 'Comfort A.', 8, '2025-02-19 12:00', 'Pregnant, cleared by doctor for gentle classes'),
    (55, 'Akosua Mensah', 'akosua.m@example.com', '0244000111', 'MONTHLY', 'Pilates', 'Comfort A.', 8, '2025-02-19 12:00', 'Knee injury, avoid high-impact moves'),
    (56, 'Esi Quaye', 'esi.q@example.com', '0244880007', 'CLASS_PACK', 'Pilates', 'Comfort A.', 8, '2025-02-19 12:00', 'Asthma, keep inhaler nearby'),
    (57, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-02-20 18:00', NULL),
    (58, 'Esi Quaye', 'esi.q@example.com', '0244880007', 'CLASS_PACK', 'Yoga', 'Comfort A.', 12, '2025-02-20 18:00', 'Asthma, keep inhaler nearby'),
    (59, 'Yaw Antwi', 'yaw.a@example.com', '0208765432', 'CLASS_PACK', 'Yoga', 'Comfort A.', 12, '2025-02-20 18:00', 'Wants to lose 5 kg'),
    (60, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'Yoga', 'Comfort A.', 12, '2025-02-20 18:00', 'Pregnant, cleared by doctor for gentle classes'),
    (61, 'Akosua Mensah', 'akosua.m@example.com', '0244000111', 'MONTHLY', 'Spin', 'Daniel K.', 10, '2025-02-21 07:00', 'Knee injury, avoid high-impact moves'),
    (62, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'Spin', 'Daniel K.', 10, '2025-02-21 07:00', 'Pregnant, cleared by doctor for gentle classes'),
    (63, 'Yaw Antwi', 'yaw.a@example.com', '0208765432', 'CLASS_PACK', 'Spin', 'Daniel K.', 10, '2025-02-21 07:00', 'Wants to lose 5 kg'),
    (64, 'Esi Quaye', 'esi.q@example.com', '0244880007', 'CLASS_PACK', 'Pilates', 'Comfort A.', 8, '2025-02-24 07:00', 'Asthma, keep inhaler nearby'),
    (65, 'Yaa Boateng', 'yaa.b@example.com', '0209988776', 'CLASS_PACK', 'Pilates', 'Comfort A.', 8, '2025-02-24 07:00', 'Training for a 10k in April'),
    (66, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Pilates', 'Comfort A.', 8, '2025-02-24 07:00', NULL),
    (67, 'Kofi Adjei', 'kofi.a@example.com', '0559911223', 'CLASS_PACK', 'Pilates', 'Comfort A.', 8, '2025-02-24 07:00', 'Prefers morning classes'),
    (68, 'Yaw Antwi', 'yaw.a@example.com', '0208765432', 'CLASS_PACK', 'Pilates', 'Comfort A.', 8, '2025-02-24 07:00', 'Wants to lose 5 kg'),
    (69, 'Kwame Owusu', 'kwame.o@example.com', '0201234567', 'MONTHLY', 'Pilates', 'Comfort A.', 8, '2025-02-24 07:00', NULL),
    (70, 'Akosua Mensah', 'akosua.m@example.com', '0244000111', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-02-25 12:00', 'Knee injury, avoid high-impact moves'),
    (71, 'Ama Darko', 'ama.d@example.com', '0244332211', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-02-25 12:00', NULL),
    (72, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'Yoga', 'Comfort A.', 12, '2025-02-25 12:00', 'Pregnant, cleared by doctor for gentle classes'),
    (73, 'Esi Quaye', 'esi.q@example.com', '0244880007', 'CLASS_PACK', 'Yoga', 'Comfort A.', 12, '2025-02-25 12:00', 'Asthma, keep inhaler nearby'),
    (74, 'Kwame Owusu', 'kwame.o@example.com', '0201234567', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-02-25 12:00', NULL),
    (75, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-02-25 12:00', NULL),
    (76, 'Kofi Adjei', 'kofi.a@example.com', '0559911223', 'CLASS_PACK', 'Spin', 'Daniel K.', 10, '2025-02-26 18:00', 'Prefers morning classes'),
    (77, 'Yaa Boateng', 'yaa.b@example.com', '0209988776', 'CLASS_PACK', 'Spin', 'Daniel K.', 10, '2025-02-26 18:00', 'Training for a 10k in April'),
    (78, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'Spin', 'Daniel K.', 10, '2025-02-26 18:00', 'Pregnant, cleared by doctor for gentle classes'),
    (79, 'Yaa Boateng', 'yaa.b@example.com', '0209988776', 'CLASS_PACK', 'Strength', 'Priscilla O.', 8, '2025-02-27 07:00', 'Training for a 10k in April'),
    (80, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Strength', 'Priscilla O.', 8, '2025-02-27 07:00', NULL),
    (81, 'Yaw Antwi', 'yaw.a@example.com', '0208765432', 'CLASS_PACK', 'Strength', 'Priscilla O.', 8, '2025-02-27 07:00', 'Wants to lose 5 kg'),
    (82, 'Akosua Mensah', 'akosua.m@example.com', '0244000111', 'MONTHLY', 'Strength', 'Priscilla O.', 8, '2025-02-27 07:00', 'Knee injury, avoid high-impact moves'),
    (83, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'Strength', 'Priscilla O.', 8, '2025-02-27 07:00', 'Pregnant, cleared by doctor for gentle classes'),
    (84, 'Kojo Anane', 'kojo.a@example.com', '0201110002', 'PAY_AS_YOU_GO', 'Yoga', 'Comfort A.', 12, '2025-01-20 07:00', NULL),
    (85, 'Abena Osei', 'abena.o@example.com', '0209990003', 'MONTHLY', 'Yoga', 'Comfort A.', 12, '2025-01-20 07:00', NULL),
    (86, 'Akosua Mensah', 'akosua.m@example.com', '0244000111', 'MONTHLY', 'Strength', 'Priscilla O.', 8, '2025-02-07 12:00', 'Knee injury, avoid high-impact moves'),
    (87, 'Kwame Owusu', 'kwame.o@example.com', '0201234567', 'MONTHLY', 'Strength', 'Priscilla O.', 8, '2025-02-07 12:00', NULL),
    (88, 'Yaa Boateng', 'yaa.b@example.com', '0209988776', 'CLASS_PACK', 'Strength', 'Priscilla O.', 8, '2025-02-07 12:00', 'Training for a 10k in April'),
    (89, 'Kofi Adjei', 'kofi.a@example.com', '0559911223', 'CLASS_PACK', 'Strength', 'Priscilla O.', 8, '2025-02-07 12:00', 'Prefers morning classes'),
    (90, 'Efua Sarpong', 'efua.s@example.com', '0246677889', 'MONTHLY', 'Strength', 'Priscilla O.', 8, '2025-02-07 12:00', NULL),
    (91, 'Nana Asante', 'nana.a@example.com', '0277001122', 'PAY_AS_YOU_GO', 'Strength', 'Priscilla O.', 8, '2025-02-07 12:00', 'Pregnant, cleared by doctor for gentle classes'),
    (92, 'Ama Darko', 'ama.d@example.com', '0244332211', 'MONTHLY', 'Strength', 'Priscilla O.', 8, '2025-02-07 12:00', NULL),
    (93, 'Yaw Antwi', 'yaw.a@example.com', '0208765432', 'CLASS_PACK', 'Strength', 'Priscilla O.', 8, '2025-02-07 12:00', 'Wants to lose 5 kg'),
    (94, 'Esi Quaye', 'esi.q@example.com', '0244880007', 'CLASS_PACK', 'Strength', 'Priscilla O.', 8, '2025-02-07 12:00', 'Asthma, keep inhaler nearby'),
    (95, 'Kwame Owusu', 'KWAME.O@example.com', '0201234567', 'MONTHLY', 'Pilates', 'Comfort A.', 8, '2025-02-04 12:00', NULL);

CREATE TEMP TABLE stg_plan (plan text, price_ghs numeric, billing text);
INSERT INTO stg_plan VALUES
    ('MONTHLY', 200, 'per month'),
    ('CLASS_PACK', 180, 'per 10 classes'),
    ('PAY_AS_YOU_GO', 25, 'per class');

CREATE TEMP TABLE stg_plan_change (member_email text, old_plan text, new_plan text,
                                   changed_on date, changed_by text);
INSERT INTO stg_plan_change VALUES
    ('kwame.o@example.com', 'PAY_AS_YOU_GO', 'MONTHLY', '2025-02-10', 'Front desk (Esi)'),
    ('yaa.b@example.com', 'MONTHLY', 'CLASS_PACK', '2025-02-14', 'Owner'),
    ('akosua.m@example.com', 'CLASS_PACK', 'MONTHLY', '2025-01-25', 'Front desk (Esi)');

-- ---------------------------------------------------------------------
-- 2. Staff. "changed_by" was free text; it becomes real staff rows.
--    The owner's name isn't in the data, so the row is called 'Owner'.
--    "Front desk (Esi)" is a staff member, not assumed to be the member Esi Quaye.
-- ---------------------------------------------------------------------
INSERT INTO staff (full_name, role) VALUES
    ('Owner', 'OWNER'),
    ('Esi',   'FRONT_DESK');

INSERT INTO staff (full_name, role)
SELECT DISTINCT trainer, 'TRAINER' FROM stg_booking ORDER BY trainer;

INSERT INTO trainer (trainer_id, display_name)
SELECT staff_id, full_name FROM staff WHERE role = 'TRAINER';

-- Maps the free-text changed_by values to staff rows.
CREATE TEMP TABLE stg_staff_alias (alias text PRIMARY KEY, staff_id int NOT NULL);
INSERT INTO stg_staff_alias
SELECT 'Owner', staff_id FROM staff WHERE role = 'OWNER'
UNION ALL
SELECT 'Front desk (Esi)', staff_id FROM staff WHERE full_name = 'Esi' AND role = 'FRONT_DESK';

-- ---------------------------------------------------------------------
-- 3. Plans and their price history. Today's prices are recorded as valid from
--    2025-01-01 (A8), set by the owner.
-- ---------------------------------------------------------------------
INSERT INTO plan (code, billing_unit)
SELECT plan, billing FROM stg_plan ORDER BY plan;

INSERT INTO plan_price (plan_id, price_ghs, valid_from, set_by_staff_id)
SELECT p.plan_id, s.price_ghs, DATE '2025-01-01',
       (SELECT staff_id FROM staff WHERE role = 'OWNER')
FROM stg_plan s JOIN plan p ON p.code = s.plan;

-- ---------------------------------------------------------------------
-- 4. Members: one row per email, ignoring capitalisation (A4).
--    Join dates aren't in the data, so 2025-01-01 is assumed (A8).
-- ---------------------------------------------------------------------
INSERT INTO member (full_name, email, phone, joined_on)
SELECT DISTINCT ON (lower(member_email))
       member_name, lower(member_email), member_phone, DATE '2025-01-01'
FROM stg_booking
ORDER BY lower(member_email), booking_id;

-- ---------------------------------------------------------------------
-- 5. Plan history (A6, A7).
--    Members with a logged change: old plan from joining until the change date,
--    new plan from the change date on. Everyone else: their current plan since joining.
--    Opening rows have no recorded author, so they are attributed to the owner.
-- ---------------------------------------------------------------------
INSERT INTO membership (member_id, plan_id, valid_from, valid_to, changed_by_staff_id)
SELECT m.member_id, p.plan_id, m.joined_on, c.changed_on,
       (SELECT staff_id FROM staff WHERE role = 'OWNER')
FROM stg_plan_change c
JOIN member m ON m.email = c.member_email
JOIN plan   p ON p.code  = c.old_plan;

INSERT INTO membership (member_id, plan_id, valid_from, valid_to, changed_by_staff_id)
SELECT m.member_id, p.plan_id, c.changed_on, NULL, a.staff_id
FROM stg_plan_change c
JOIN member m          ON m.email = c.member_email
JOIN plan   p          ON p.code  = c.new_plan
JOIN stg_staff_alias a ON a.alias = c.changed_by;

INSERT INTO membership (member_id, plan_id, valid_from, valid_to, changed_by_staff_id)
SELECT m.member_id, p.plan_id, m.joined_on, NULL,
       (SELECT staff_id FROM staff WHERE role = 'OWNER')
FROM member m
JOIN LATERAL (SELECT current_plan FROM stg_booking s
              WHERE lower(s.member_email) = m.email
              ORDER BY s.booking_id DESC LIMIT 1) cur ON true
JOIN plan p ON p.code = cur.current_plan
WHERE NOT EXISTS (SELECT 1 FROM stg_plan_change c WHERE c.member_email = m.email);

-- ---------------------------------------------------------------------
-- 6. Class types, rooms and sessions.
--    Rooms aren't in the data; these three are assumed (A10).
--    Sessions last 60 minutes (A9), in Africa/Accra time (A15).
-- ---------------------------------------------------------------------
INSERT INTO class_type (name, default_capacity)
SELECT class_name, max(class_capacity) FROM stg_booking GROUP BY class_name ORDER BY class_name;

INSERT INTO room (name, max_capacity) VALUES
    ('Studio A',  12),   -- Yoga, Pilates
    ('Studio B',  10),   -- HIIT, Strength
    ('Spin Room', 10);   -- Spin

INSERT INTO class_session (class_type_id, trainer_id, room_id, starts_at, ends_at, capacity, delivery_mode)
SELECT ct.class_type_id,
       t.trainer_id,
       r.room_id,
       s.class_datetime AT TIME ZONE 'Africa/Accra',
       (s.class_datetime + interval '60 minutes') AT TIME ZONE 'Africa/Accra',
       s.class_capacity,
       'IN_PERSON'
FROM (SELECT DISTINCT class_datetime, class_name, trainer, class_capacity FROM stg_booking) s
JOIN class_type ct ON ct.name = s.class_name
JOIN trainer t     ON t.display_name = s.trainer
JOIN room r        ON r.name = CASE s.class_name
                                   WHEN 'Spin'     THEN 'Spin Room'
                                   WHEN 'HIIT'     THEN 'Studio B'
                                   WHEN 'Strength' THEN 'Studio B'
                                   ELSE 'Studio A'
                               END
ORDER BY s.class_datetime;

-- ---------------------------------------------------------------------
-- 7. Member notes: taken off the bookings, one row per distinct note (A16).
-- ---------------------------------------------------------------------
INSERT INTO member_note (member_id, author_staff_id, category, body, created_at)
SELECT m.member_id,
       (SELECT staff_id FROM staff WHERE role = 'OWNER'),
       CASE
           WHEN n.body ~* 'injur|asthma|pregnan|doctor' THEN 'HEALTH'
           WHEN n.body ~* 'lose|training for|goal'      THEN 'GOAL'
           WHEN n.body ~* 'prefer'                      THEN 'PREFERENCE'
           ELSE 'OTHER'
       END,
       n.body,
       m.joined_on::timestamp AT TIME ZONE 'Africa/Accra'
FROM (SELECT DISTINCT lower(member_email) AS email, member_notes AS body
      FROM stg_booking WHERE member_notes IS NOT NULL) n
JOIN member m ON m.email = n.email
ORDER BY m.member_id;

-- ---------------------------------------------------------------------
-- 8. Bookings, one at a time in booking-id order (first come, first served).
--    Each row goes through the real constraints, so the database itself
--    rejects the bad rows in the export:
--      * booking 94: 9th booking for an 8-place session  -> capacity trigger (A3)
--      * booking 95: repeat of booking 6, email in capitals -> one-active-booking index (A4)
--    booked_at is the session start, since the export has no booking time (A5).
--    The original booking ids are kept so they can be traced back to the CSV.
-- ---------------------------------------------------------------------
CREATE TEMP TABLE stg_rejected (booking_id int, reason text);

DO $load$
DECLARE
    r record;
BEGIN
    FOR r IN
        SELECT s.booking_id, m.member_id, cs.session_id, cs.starts_at
        FROM stg_booking s
        JOIN member m         ON m.email = lower(s.member_email)
        JOIN class_type ct    ON ct.name = s.class_name
        JOIN class_session cs ON cs.class_type_id = ct.class_type_id
                             AND cs.starts_at = s.class_datetime AT TIME ZONE 'Africa/Accra'
        ORDER BY s.booking_id
    LOOP
        BEGIN
            INSERT INTO booking (booking_id, member_id, session_id, booked_at, status)
            VALUES (r.booking_id, r.member_id, r.session_id, r.starts_at, 'BOOKED');
        EXCEPTION
            WHEN check_violation OR unique_violation THEN
                INSERT INTO stg_rejected VALUES (r.booking_id, SQLERRM);
                RAISE NOTICE 'Booking % rejected: %', r.booking_id, SQLERRM;
        END;
    END LOOP;
END
$load$;

-- New bookings start after the last CSV id, so rejected ids 94 and 95 are never reused.
SELECT setval(pg_get_serial_sequence('booking', 'booking_id'), (SELECT max(booking_id) FROM stg_booking));

-- ---------------------------------------------------------------------
-- 9. Load report
-- ---------------------------------------------------------------------
SELECT 'staged bookings' AS item, count(*) AS n FROM stg_booking
UNION ALL SELECT 'loaded bookings',  count(*) FROM booking
UNION ALL SELECT 'rejected bookings', count(*) FROM stg_rejected
UNION ALL SELECT 'members',          count(*) FROM member
UNION ALL SELECT 'sessions',         count(*) FROM class_session
UNION ALL SELECT 'memberships',      count(*) FROM membership
UNION ALL SELECT 'member notes',     count(*) FROM member_note;

SELECT booking_id, reason FROM stg_rejected ORDER BY booking_id;
