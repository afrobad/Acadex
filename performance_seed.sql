-- =====================================================================
-- Acadex - Performance Analysis seed data (MySQL 8)
-- Run AFTER starting the Spring Boot app once (so Hibernate has created the new
-- tables course_assignments, course_performance, student_messages and the
-- students.email column). Safe to re-run: existing students count toward the 50-student section target and inserts are idempotent.
-- Term used: Fall 2026.
-- =====================================================================

-- 1. Student contact emails (REPLACE with real addresses before sending real mail).
UPDATE students
SET email = CONCAT(student_id, '@students.acadex.test')
WHERE email IS NULL OR email = '';

-- 2. Existing students are enrolled in every active Fall 2026 course offered to their batch,
--    placed in section A/B/C (theory) and the matching A1/B1/C1 lab section.
INSERT INTO student_courses
  (student_id, course_id, status, academic_year, semester, attempt_number, section, lab_section, enrolled_at, created_at)
SELECT s.id, co.course_id, 'ENROLLED', '2026', 'Fall',
       (SELECT COALESCE(MAX(x.attempt_number), 0) + 1 FROM student_courses x
         WHERE x.student_id = s.id AND x.course_id = co.course_id),
       CONCAT(s.batch, '_', ELT(MOD(CRC32(s.student_id),3)+1,'A','B','C')),
       CONCAT(ELT(MOD(CRC32(s.student_id),3)+1,'A','B','C'), '1'),
       NOW(), NOW()
FROM students s
JOIN course_offerings co
  ON co.batch = s.batch AND co.academic_year = '2026' AND co.semester = 'Fall' AND co.active = 1
WHERE NOT EXISTS (SELECT 1 FROM student_courses e
                   WHERE e.student_id = s.id AND e.course_id = co.course_id
                     AND e.status = 'ENROLLED' AND e.academic_year = '2026' AND e.semester = 'Fall')
  AND NOT EXISTS (SELECT 1 FROM student_courses d
                   WHERE d.student_id = s.id AND d.course_id = co.course_id AND d.status = 'COMPLETED');

-- 3. Build a 50-student cohort for every batch + theory section (A/B/C).
--    Existing enrolled students count toward the 50; only the missing demo students are added.
CREATE TEMPORARY TABLE IF NOT EXISTS pa_seed_numbers (n INT PRIMARY KEY);
DELETE FROM pa_seed_numbers;
INSERT INTO pa_seed_numbers (n) VALUES
(1),
(2),
(3),
(4),
(5),
(6),
(7),
(8),
(9),
(10),
(11),
(12),
(13),
(14),
(15),
(16),
(17),
(18),
(19),
(20),
(21),
(22),
(23),
(24),
(25),
(26),
(27),
(28),
(29),
(30),
(31),
(32),
(33),
(34),
(35),
(36),
(37),
(38),
(39),
(40),
(41),
(42),
(43),
(44),
(45),
(46),
(47),
(48),
(49),
(50);

CREATE TEMPORARY TABLE IF NOT EXISTS pa_demo_cohort (
    student_id VARCHAR(30) PRIMARY KEY,
    batch VARCHAR(30) NOT NULL,
    section_code VARCHAR(5) NOT NULL,
    seq_no INT NOT NULL
);
DELETE FROM pa_demo_cohort;

INSERT INTO pa_demo_cohort (student_id, batch, section_code, seq_no)
SELECT CONCAT('DEMO_', REPLACE(REPLACE(b.batch, '-', ''), ' ', ''), '_', sec.section_code, '_', LPAD(n.n, 2, '0')),
       b.batch, sec.section_code, n.n
FROM (SELECT DISTINCT batch FROM course_offerings
      WHERE academic_year = '2026' AND semester = 'Fall' AND active = 1) b
CROSS JOIN (SELECT 'A' AS section_code UNION ALL SELECT 'B' UNION ALL SELECT 'C') sec
CROSS JOIN pa_seed_numbers n
LEFT JOIN (
    SELECT s.batch, SUBSTRING_INDEX(sc.section, '_', -1) AS section_code,
           COUNT(DISTINCT s.id) AS enrolled_count
    FROM student_courses sc
    JOIN students s ON s.id = sc.student_id
    WHERE sc.status = 'ENROLLED' AND sc.academic_year = '2026' AND sc.semester = 'Fall'
      AND sc.section IS NOT NULL
    GROUP BY s.batch, SUBSTRING_INDEX(sc.section, '_', -1)
) existing ON existing.batch = b.batch AND existing.section_code = sec.section_code
WHERE n.n > COALESCE(existing.enrolled_count, 0);

INSERT INTO students
    (student_id, full_name, department, batch, current_semester, program_name, email, created_at)
SELECT d.student_id,
       CONCAT('Demo Student ', d.batch, ' ', d.section_code, '-', LPAD(d.seq_no, 2, '0')),
       'Software Engineering', d.batch, 7, 'B.Sc. in Software Engineering',
       CONCAT(LOWER(d.student_id), '@students.acadex.test'), NOW()
FROM pa_demo_cohort d
WHERE NOT EXISTS (SELECT 1 FROM students s WHERE s.student_id = d.student_id);

-- Enroll every demo student in every active course offered to their batch.
-- Theory section is A/B/C; lab section is the matching A1/B1/C1, keeping 50 students in each cohort.
INSERT INTO student_courses
  (student_id, course_id, status, academic_year, semester, attempt_number, section, lab_section, enrolled_at, created_at)
SELECT s.id, co.course_id, 'ENROLLED', '2026', 'Fall',
       (SELECT COALESCE(MAX(x.attempt_number), 0) + 1 FROM student_courses x
         WHERE x.student_id = s.id AND x.course_id = co.course_id),
       CONCAT(d.batch, '_', d.section_code),
       CONCAT(d.section_code, '1'),
       NOW(), NOW()
FROM pa_demo_cohort d
JOIN students s ON s.student_id = d.student_id
JOIN course_offerings co
  ON co.batch = d.batch AND co.academic_year = '2026' AND co.semester = 'Fall' AND co.active = 1
WHERE NOT EXISTS (SELECT 1 FROM student_courses e
                   WHERE e.student_id = s.id AND e.course_id = co.course_id
                     AND e.status = 'ENROLLED' AND e.academic_year = '2026' AND e.semester = 'Fall');

-- 4. Enrollments without a section / lab section get one.
UPDATE student_courses sc
JOIN students s ON s.id = sc.student_id
SET sc.section = COALESCE(sc.section, CONCAT(s.batch, '_', ELT(MOD(CRC32(s.student_id),3)+1,'A','B','C'))),
    sc.lab_section = CONCAT(SUBSTRING_INDEX(COALESCE(sc.section,
        CONCAT(s.batch, '_', ELT(MOD(CRC32(s.student_id),3)+1,'A','B','C'))), '_', -1), '1')
WHERE sc.status = 'ENROLLED' AND sc.academic_year = '2026' AND sc.semester = 'Fall';

-- 5. Teaching assignments are intentionally NOT auto-created for every faculty member.
--    course_assignments is the source of truth for faculty visibility. Add the real allocation
--    rows from your department's teaching plan. Example for a faculty teaching SE333 in
--    sections B and C of batch B-42 (replace the employee ID with the real one):
--
-- INSERT INTO course_assignments (faculty_id, course_id, batch, section, academic_year, semester)
-- SELECT f.id, c.id, 'B-42', section_code, '2026', 'Fall'
-- FROM faculties f
-- JOIN courses c ON c.course_code = 'SE333'
-- CROSS JOIN (SELECT 'B' AS section_code UNION ALL SELECT 'C') sections
-- WHERE f.employee_id = 'FACULTY_EMPLOYEE_ID';
--
-- If you previously ran an older version of this seed script, it may have inserted broad
-- all-faculty demo assignments. Review those rows and remove only the demo rows before
-- adding your real faculty allocations; do not delete genuine teaching assignments.

-- 6. Assessment results. About 12% of students are weak in every course (urgent),
--    23% borderline (monitor), the rest on track - stable per student, varied per course.
-- 6a. Theory courses
INSERT INTO course_performance
  (student_course_id, quiz1, quiz2, quiz3, midterm, presentation, assignment, attendance, missing_assessments)
SELECT sc.id,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 22+MOD(CRC32(CONCAT(s.student_id,c.course_code,'quiz1')),23) WHEN MOD(CRC32(s.student_id),100)<35 THEN 50+MOD(CRC32(CONCAT(s.student_id,c.course_code,'quiz1')),30) ELSE 68+MOD(CRC32(CONCAT(s.student_id,c.course_code,'quiz1')),31) END,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 22+MOD(CRC32(CONCAT(s.student_id,c.course_code,'quiz2')),23) WHEN MOD(CRC32(s.student_id),100)<35 THEN 50+MOD(CRC32(CONCAT(s.student_id,c.course_code,'quiz2')),30) ELSE 68+MOD(CRC32(CONCAT(s.student_id,c.course_code,'quiz2')),31) END,
       CASE WHEN MOD(CRC32(s.student_id),100)>=12 AND MOD(CRC32(CONCAT(s.student_id,c.course_code,'quiz3n')),9)=0 THEN NULL ELSE CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 22+MOD(CRC32(CONCAT(s.student_id,c.course_code,'quiz3')),23) WHEN MOD(CRC32(s.student_id),100)<35 THEN 50+MOD(CRC32(CONCAT(s.student_id,c.course_code,'quiz3')),30) ELSE 68+MOD(CRC32(CONCAT(s.student_id,c.course_code,'quiz3')),31) END END,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 22+MOD(CRC32(CONCAT(s.student_id,c.course_code,'midterm')),23) WHEN MOD(CRC32(s.student_id),100)<35 THEN 50+MOD(CRC32(CONCAT(s.student_id,c.course_code,'midterm')),30) ELSE 68+MOD(CRC32(CONCAT(s.student_id,c.course_code,'midterm')),31) END,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 22+MOD(CRC32(CONCAT(s.student_id,c.course_code,'presentation')),23) WHEN MOD(CRC32(s.student_id),100)<35 THEN 50+MOD(CRC32(CONCAT(s.student_id,c.course_code,'presentation')),30) ELSE 68+MOD(CRC32(CONCAT(s.student_id,c.course_code,'presentation')),31) END,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 22+MOD(CRC32(CONCAT(s.student_id,c.course_code,'assignment')),23) WHEN MOD(CRC32(s.student_id),100)<35 THEN 50+MOD(CRC32(CONCAT(s.student_id,c.course_code,'assignment')),30) ELSE 68+MOD(CRC32(CONCAT(s.student_id,c.course_code,'assignment')),31) END,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 38+MOD(CRC32(CONCAT(s.student_id,c.course_code,'attendance')),21) WHEN MOD(CRC32(s.student_id),100)<35 THEN 61+MOD(CRC32(CONCAT(s.student_id,c.course_code,'attendance')),9) ELSE 80+MOD(CRC32(CONCAT(s.student_id,c.course_code,'attendance')),20) END,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 1+MOD(CRC32(CONCAT(s.student_id,c.course_code,'miss')),2) WHEN MOD(CRC32(s.student_id),100)<35 AND MOD(CRC32(CONCAT(s.student_id,c.course_code,'miss')),5)=0 THEN 1 ELSE 0 END
FROM student_courses sc
JOIN students s ON s.id = sc.student_id
JOIN courses  c ON c.id = sc.course_id
WHERE sc.status = 'ENROLLED' AND sc.academic_year = '2026' AND sc.semester = 'Fall'
  AND NOT (LOWER(c.course_title) LIKE '% lab' OR LOWER(c.course_title) LIKE '% lab %' OR LOWER(c.course_title) LIKE 'lab %' OR LOWER(c.course_title) LIKE '%laboratory%')
  AND NOT EXISTS (SELECT 1 FROM course_performance p WHERE p.student_course_id = sc.id);

-- 6b. Lab courses
INSERT INTO course_performance
  (student_course_id, assessment1, assessment2, assessment3, lab_performance, lab_evaluation, lab_report, attendance, missing_assessments)
SELECT sc.id,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 22+MOD(CRC32(CONCAT(s.student_id,c.course_code,'assessment1')),23) WHEN MOD(CRC32(s.student_id),100)<35 THEN 50+MOD(CRC32(CONCAT(s.student_id,c.course_code,'assessment1')),30) ELSE 68+MOD(CRC32(CONCAT(s.student_id,c.course_code,'assessment1')),31) END,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 22+MOD(CRC32(CONCAT(s.student_id,c.course_code,'assessment2')),23) WHEN MOD(CRC32(s.student_id),100)<35 THEN 50+MOD(CRC32(CONCAT(s.student_id,c.course_code,'assessment2')),30) ELSE 68+MOD(CRC32(CONCAT(s.student_id,c.course_code,'assessment2')),31) END,
       CASE WHEN MOD(CRC32(s.student_id),100)>=12 AND MOD(CRC32(CONCAT(s.student_id,c.course_code,'assessment3n')),9)=0 THEN NULL ELSE CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 22+MOD(CRC32(CONCAT(s.student_id,c.course_code,'assessment3')),23) WHEN MOD(CRC32(s.student_id),100)<35 THEN 50+MOD(CRC32(CONCAT(s.student_id,c.course_code,'assessment3')),30) ELSE 68+MOD(CRC32(CONCAT(s.student_id,c.course_code,'assessment3')),31) END END,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 22+MOD(CRC32(CONCAT(s.student_id,c.course_code,'labPerformance')),23) WHEN MOD(CRC32(s.student_id),100)<35 THEN 50+MOD(CRC32(CONCAT(s.student_id,c.course_code,'labPerformance')),30) ELSE 68+MOD(CRC32(CONCAT(s.student_id,c.course_code,'labPerformance')),31) END,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 22+MOD(CRC32(CONCAT(s.student_id,c.course_code,'labEvaluation')),23) WHEN MOD(CRC32(s.student_id),100)<35 THEN 50+MOD(CRC32(CONCAT(s.student_id,c.course_code,'labEvaluation')),30) ELSE 68+MOD(CRC32(CONCAT(s.student_id,c.course_code,'labEvaluation')),31) END,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 22+MOD(CRC32(CONCAT(s.student_id,c.course_code,'labReport')),23) WHEN MOD(CRC32(s.student_id),100)<35 THEN 50+MOD(CRC32(CONCAT(s.student_id,c.course_code,'labReport')),30) ELSE 68+MOD(CRC32(CONCAT(s.student_id,c.course_code,'labReport')),31) END,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 38+MOD(CRC32(CONCAT(s.student_id,c.course_code,'attendance')),21) WHEN MOD(CRC32(s.student_id),100)<35 THEN 61+MOD(CRC32(CONCAT(s.student_id,c.course_code,'attendance')),9) ELSE 80+MOD(CRC32(CONCAT(s.student_id,c.course_code,'attendance')),20) END,
       CASE WHEN MOD(CRC32(s.student_id),100)<12 THEN 1+MOD(CRC32(CONCAT(s.student_id,c.course_code,'miss')),2) WHEN MOD(CRC32(s.student_id),100)<35 AND MOD(CRC32(CONCAT(s.student_id,c.course_code,'miss')),5)=0 THEN 1 ELSE 0 END
FROM student_courses sc
JOIN students s ON s.id = sc.student_id
JOIN courses  c ON c.id = sc.course_id
WHERE sc.status = 'ENROLLED' AND sc.academic_year = '2026' AND sc.semester = 'Fall'
  AND (LOWER(c.course_title) LIKE '% lab' OR LOWER(c.course_title) LIKE '% lab %' OR LOWER(c.course_title) LIKE 'lab %' OR LOWER(c.course_title) LIKE '%laboratory%')
  AND NOT EXISTS (SELECT 1 FROM course_performance p WHERE p.student_course_id = sc.id);

-- Quick check
SELECT c.course_code, s.batch, sc.section, COUNT(*) AS students, ROUND(AVG(p.attendance),1) AS avg_attendance
FROM course_performance p
JOIN student_courses sc ON sc.id = p.student_course_id
JOIN students s ON s.id = sc.student_id
JOIN courses c ON c.id = sc.course_id
GROUP BY c.course_code, s.batch, sc.section
ORDER BY s.batch, c.course_code;

DROP TEMPORARY TABLE IF EXISTS pa_demo_cohort;
DROP TEMPORARY TABLE IF EXISTS pa_seed_numbers;
