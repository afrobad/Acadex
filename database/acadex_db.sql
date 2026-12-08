-- ============================================================================
-- Acadex AI Academic Hub - MySQL 8+ Complete Schema & Idempotent Seed Script
-- 18+ Core SRS Entities + Supporting Tables
-- Synthetic Data Only (DIU Software Engineering Demo Environment)
-- ============================================================================

CREATE DATABASE IF NOT EXISTS acadex_db
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE acadex_db;

-- 1. Users (Multi-role accounts: STUDENT, FACULTY, MENTOR, DEPT_ADMIN, SYS_ADMIN)
CREATE TABLE IF NOT EXISTS users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(80) NOT NULL,
    email VARCHAR(120) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(120) NOT NULL,
    department VARCHAR(100) NOT NULL DEFAULT 'Software Engineering',
    active_role VARCHAR(30) NOT NULL DEFAULT 'STUDENT',
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_username (username),
    UNIQUE KEY uk_users_email (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS user_roles (
    user_id BIGINT NOT NULL,
    role VARCHAR(30) NOT NULL,
    PRIMARY KEY (user_id, role),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 2. Students
CREATE TABLE IF NOT EXISTS students (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT DEFAULT NULL,
    student_id VARCHAR(30) NOT NULL,
    full_name VARCHAR(120) NOT NULL,
    email VARCHAR(120) NOT NULL,
    phone VARCHAR(30) DEFAULT NULL,
    batch VARCHAR(30) NOT NULL DEFAULT 'Batch 42',
    semester VARCHAR(50) NOT NULL DEFAULT 'Fall 2026',
    section VARCHAR(30) NOT NULL DEFAULT 'B2',
    department VARCHAR(100) NOT NULL DEFAULT 'Software Engineering',
    newly_registered TINYINT(1) NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_students_student_id (student_id),
    KEY idx_students_user (user_id),
    CONSTRAINT fk_students_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 3. Mentor Assignments
CREATE TABLE IF NOT EXISTS mentor_assignments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    mentor_user_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    notes VARCHAR(255) DEFAULT NULL,
    assigned_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_mentor_student (mentor_user_id, student_id),
    CONSTRAINT fk_mentor_user FOREIGN KEY (mentor_user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_mentor_student FOREIGN KEY (student_id) REFERENCES students (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 4. Courses (THEORY or LAB)
CREATE TABLE IF NOT EXISTS courses (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(30) NOT NULL,
    title VARCHAR(160) NOT NULL,
    course_type VARCHAR(20) NOT NULL DEFAULT 'THEORY',
    section VARCHAR(30) NOT NULL,
    batch VARCHAR(30) NOT NULL DEFAULT 'Batch 42',
    semester VARCHAR(50) NOT NULL,
    credit_hours DECIMAL(3,1) NOT NULL DEFAULT 3.0,
    department VARCHAR(100) NOT NULL DEFAULT 'Software Engineering',
    faculty_user_id BIGINT DEFAULT NULL,
    faculty_name VARCHAR(120) NOT NULL DEFAULT 'Rahat Uddin Azad',
    room VARCHAR(60) DEFAULT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_courses_code (code),
    CONSTRAINT fk_courses_faculty FOREIGN KEY (faculty_user_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 5. Prerequisites
CREATE TABLE IF NOT EXISTS prerequisites (
    id BIGINT NOT NULL AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    required_course_id BIGINT NOT NULL,
    minimum_grade_point DECIMAL(3,2) NOT NULL DEFAULT 2.00,
    PRIMARY KEY (id),
    UNIQUE KEY uk_prereq_pair (course_id, required_course_id),
    CONSTRAINT fk_prereq_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE,
    CONSTRAINT fk_prereq_req FOREIGN KEY (required_course_id) REFERENCES courses (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 6. Sections (Course in a Semester taught by a Faculty Member)
CREATE TABLE IF NOT EXISTS sections (
    id BIGINT NOT NULL AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    section_name VARCHAR(30) NOT NULL,
    batch VARCHAR(30) NOT NULL DEFAULT 'Batch 42',
    semester VARCHAR(50) NOT NULL DEFAULT 'Fall 2026',
    faculty_user_id BIGINT NOT NULL,
    faculty_name VARCHAR(120) NOT NULL,
    room VARCHAR(60) DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_section_course_sem (course_id, section_name, semester),
    CONSTRAINT fk_sections_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE,
    CONSTRAINT fk_sections_faculty FOREIGN KEY (faculty_user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 7. Enrollments (Multi-semester student enrollment history & grades)
CREATE TABLE IF NOT EXISTS enrollments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    student_id BIGINT NOT NULL,
    section_id BIGINT NOT NULL,
    course_id BIGINT NOT NULL,
    semester VARCHAR(50) NOT NULL DEFAULT 'Fall 2026',
    status VARCHAR(30) NOT NULL DEFAULT 'ENROLLED',
    grade_point DECIMAL(3,2) NOT NULL DEFAULT 0.00,
    letter_grade VARCHAR(5) NOT NULL DEFAULT 'I',
    enrolled_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_enrollment_student_section (student_id, section_id),
    CONSTRAINT fk_enroll_student FOREIGN KEY (student_id) REFERENCES students (id) ON DELETE CASCADE,
    CONSTRAINT fk_enroll_section FOREIGN KEY (section_id) REFERENCES sections (id) ON DELETE CASCADE,
    CONSTRAINT fk_enroll_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 8. Attendance Records (Per Enrollment & Class Date)
CREATE TABLE IF NOT EXISTS attendance_records (
    id BIGINT NOT NULL AUTO_INCREMENT,
    enrollment_id BIGINT NOT NULL,
    class_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PRESENT',
    marked_by VARCHAR(120) DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_attendance_enroll_date (enrollment_id, class_date),
    CONSTRAINT fk_attendance_enrollment FOREIGN KEY (enrollment_id) REFERENCES enrollments (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 9. Assessment Plans (Course 6-category weights totaling 100)
CREATE TABLE IF NOT EXISTS assessment_plans (
    id BIGINT NOT NULL AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    quiz DECIMAL(5,2) NOT NULL DEFAULT 15.00,
    assignment DECIMAL(5,2) NOT NULL DEFAULT 5.00,
    midterm DECIMAL(5,2) NOT NULL DEFAULT 25.00,
    final_exam DECIMAL(5,2) NOT NULL DEFAULT 40.00,
    presentation DECIMAL(5,2) NOT NULL DEFAULT 8.00,
    attendance DECIMAL(5,2) NOT NULL DEFAULT 7.00,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plan_course (course_id),
    CONSTRAINT fk_plan_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 10. Assessments (Individual assessment definitions per section)
CREATE TABLE IF NOT EXISTS assessments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    section_id BIGINT NOT NULL,
    course_id BIGINT NOT NULL,
    assessment_type VARCHAR(40) NOT NULL,
    component_key VARCHAR(40) NOT NULL DEFAULT 'quiz',
    title VARCHAR(160) NOT NULL,
    total_marks DECIMAL(5,2) NOT NULL,
    is_pending TINYINT(1) NOT NULL DEFAULT 0,
    held_date DATE DEFAULT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_assessment_total_pos CHECK (total_marks > 0),
    CONSTRAINT fk_assessments_section FOREIGN KEY (section_id) REFERENCES sections (id) ON DELETE CASCADE,
    CONSTRAINT fk_assessments_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 10b. Individual Assessment Scores (Chronological score log for trend & drop detection)
CREATE TABLE IF NOT EXISTS assessment_scores (
    id BIGINT NOT NULL AUTO_INCREMENT,
    assessment_id BIGINT NOT NULL,
    enrollment_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    obtained_marks DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    recorded_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_assessment_score (assessment_id, enrollment_id),
    CONSTRAINT chk_score_non_neg CHECK (obtained_marks >= 0),
    CONSTRAINT fk_score_assessment FOREIGN KEY (assessment_id) REFERENCES assessments (id) ON DELETE CASCADE,
    CONSTRAINT fk_score_enrollment FOREIGN KEY (enrollment_id) REFERENCES enrollments (id) ON DELETE CASCADE,
    CONSTRAINT fk_score_student FOREIGN KEY (student_id) REFERENCES students (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 11. Marks (Consolidated theory & lab category marks + optional enrollment/assessment link)
CREATE TABLE IF NOT EXISTS marks (
    id BIGINT NOT NULL AUTO_INCREMENT,
    course_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    enrollment_id BIGINT DEFAULT NULL,
    assessment_id BIGINT DEFAULT NULL,
    obtained_marks DECIMAL(5,2) DEFAULT NULL,
    quiz DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    assignment DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    midterm DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    final_exam DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    presentation DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    attendance DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    lab_task DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    lab_report DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    lab_performance DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    lab_evaluation DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    final_pending TINYINT(1) NOT NULL DEFAULT 0,
    total_marks DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    letter_grade VARCHAR(5) NOT NULL DEFAULT 'F',
    grade_point DECIMAL(3,2) NOT NULL DEFAULT 0.00,
    remarks VARCHAR(255) DEFAULT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_marks_course_student (course_id, student_id),
    KEY idx_marks_course (course_id),
    KEY idx_marks_student (student_id),
    CONSTRAINT chk_marks_non_neg CHECK (
        quiz >= 0 AND assignment >= 0 AND midterm >= 0 AND final_exam >= 0
        AND presentation >= 0 AND attendance >= 0 AND lab_task >= 0
        AND lab_report >= 0 AND lab_performance >= 0 AND lab_evaluation >= 0
        AND total_marks >= 0
    ),
    CONSTRAINT fk_marks_course FOREIGN KEY (course_id) REFERENCES courses (id) ON DELETE CASCADE,
    CONSTRAINT fk_marks_student FOREIGN KEY (student_id) REFERENCES students (id) ON DELETE CASCADE,
    CONSTRAINT fk_marks_enrollment FOREIGN KEY (enrollment_id) REFERENCES enrollments (id) ON DELETE SET NULL,
    CONSTRAINT fk_marks_assessment FOREIGN KEY (assessment_id) REFERENCES assessments (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 12. Assessment Templates
CREATE TABLE IF NOT EXISTS assessment_templates (
    id BIGINT NOT NULL AUTO_INCREMENT,
    template_code VARCHAR(40) NOT NULL,
    title VARCHAR(200) NOT NULL,
    course_code VARCHAR(30) NOT NULL,
    assessment_type VARCHAR(40) NOT NULL,
    total_marks INT NOT NULL DEFAULT 15,
    duration_minutes INT NOT NULL DEFAULT 30,
    obe_mapping VARCHAR(120) DEFAULT NULL,
    instructions TEXT DEFAULT NULL,
    questions_json LONGTEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_assessment_code (template_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 12b. Rubric Templates (FR-07 AI-Assisted Rubrics & Excel Evaluation Workbooks)
CREATE TABLE IF NOT EXISTS rubric_templates (
    id BIGINT NOT NULL AUTO_INCREMENT,
    faculty_id BIGINT NOT NULL,
    section_id BIGINT DEFAULT NULL,
    title VARCHAR(200) NOT NULL,
    assessment_type VARCHAR(40) NOT NULL DEFAULT 'RUBRIC',
    max_marks DECIMAL(6,2) NOT NULL DEFAULT 25.00,
    criteria_json LONGTEXT NOT NULL,
    source VARCHAR(30) NOT NULL DEFAULT 'AI_DRAFT',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_rubric_faculty (faculty_id),
    CONSTRAINT fk_rubric_faculty FOREIGN KEY (faculty_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_rubric_section FOREIGN KEY (section_id) REFERENCES sections (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 13. Early Warning Alerts
CREATE TABLE IF NOT EXISTS alerts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    enrollment_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    section_id BIGINT NOT NULL,
    alert_type VARCHAR(50) NOT NULL,
    severity VARCHAR(20) NOT NULL DEFAULT 'HIGH',
    message TEXT NOT NULL,
    recommended_action VARCHAR(300) DEFAULT NULL,
    follow_up_note TEXT DEFAULT NULL,
    email_sent TINYINT(1) NOT NULL DEFAULT 0,
    email_sent_at TIMESTAMP NULL DEFAULT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'NEW',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_alerts_enrollment FOREIGN KEY (enrollment_id) REFERENCES enrollments (id) ON DELETE CASCADE,
    CONSTRAINT fk_alerts_student FOREIGN KEY (student_id) REFERENCES students (id) ON DELETE CASCADE,
    CONSTRAINT fk_alerts_section FOREIGN KEY (section_id) REFERENCES sections (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 14. Academic Tickets
CREATE TABLE IF NOT EXISTS academic_tickets (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ticket_code VARCHAR(30) NOT NULL,
    student_id BIGINT DEFAULT NULL,
    section_id BIGINT DEFAULT NULL,
    assignee_id BIGINT DEFAULT NULL,
    student_name VARCHAR(120) NOT NULL,
    student_reg_id VARCHAR(30) NOT NULL,
    course_code VARCHAR(30) DEFAULT NULL,
    category VARCHAR(50) NOT NULL COMMENT 'MAKEUP_QUIZ, MISSED_MIDTERM, ASSIGNMENT_EXTENSION, PRESENTATION_RESCHEDULING, COUNSELLING',
    subject VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    reason TEXT DEFAULT NULL,
    supporting_doc_url VARCHAR(300) DEFAULT NULL,
    attachment_path VARCHAR(300) DEFAULT NULL,
    priority VARCHAR(20) NOT NULL DEFAULT 'MEDIUM',
    status VARCHAR(30) NOT NULL DEFAULT 'SUBMITTED' COMMENT 'SUBMITTED, IN_REVIEW, AWAITING_STUDENT, APPROVED, REJECTED, RESCHEDULED, CLOSED',
    status_history_json LONGTEXT DEFAULT NULL,
    ai_suggested_reply TEXT DEFAULT NULL,
    faculty_remark TEXT DEFAULT NULL,
    counselling_slot VARCHAR(120) DEFAULT NULL,
    counselling_room VARCHAR(60) DEFAULT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tickets_code (ticket_code),
    KEY idx_tickets_status (status),
    KEY idx_tickets_assignee (assignee_id),
    KEY idx_tickets_student (student_id),
    KEY idx_tickets_section (section_id),
    CONSTRAINT fk_tickets_student FOREIGN KEY (student_id) REFERENCES students (id) ON DELETE SET NULL,
    CONSTRAINT fk_tickets_section FOREIGN KEY (section_id) REFERENCES sections (id) ON DELETE SET NULL,
    CONSTRAINT fk_tickets_assignee FOREIGN KEY (assignee_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 15. Counselling Appointments
CREATE TABLE IF NOT EXISTS counselling_appointments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ticket_id BIGINT DEFAULT NULL,
    student_id BIGINT DEFAULT NULL,
    mentor_or_faculty_id BIGINT DEFAULT NULL,
    student_name VARCHAR(120) NOT NULL,
    student_reg_id VARCHAR(30) NOT NULL,
    course_code VARCHAR(30) DEFAULT NULL,
    appointment_slot VARCHAR(120) NOT NULL,
    scheduled_at DATETIME DEFAULT NULL,
    duration_minutes INT NOT NULL DEFAULT 30,
    room VARCHAR(60) NOT NULL DEFAULT 'AB4-Faculty-308',
    room_or_link VARCHAR(160) DEFAULT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'REQUESTED' COMMENT 'REQUESTED, CONFIRMED, COMPLETED, CANCELLED',
    notes TEXT DEFAULT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_counselling_ticket (ticket_id),
    KEY idx_counselling_mentor_time (mentor_or_faculty_id, scheduled_at),
    CONSTRAINT fk_counselling_ticket FOREIGN KEY (ticket_id) REFERENCES academic_tickets (id) ON DELETE CASCADE,
    CONSTRAINT fk_counselling_student FOREIGN KEY (student_id) REFERENCES students (id) ON DELETE SET NULL,
    CONSTRAINT fk_counselling_assignee FOREIGN KEY (mentor_or_faculty_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 16. Faculty Tasks
CREATE TABLE IF NOT EXISTS faculty_tasks (
    id BIGINT NOT NULL AUTO_INCREMENT,
    faculty_user_id BIGINT DEFAULT NULL,
    section_id BIGINT DEFAULT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT DEFAULT NULL,
    course_code VARCHAR(30) DEFAULT NULL,
    category VARCHAR(50) NOT NULL DEFAULT 'GENERAL',
    priority VARCHAR(20) NOT NULL DEFAULT 'MEDIUM',
    status VARCHAR(30) NOT NULL DEFAULT 'TO_DO',
    source VARCHAR(30) NOT NULL DEFAULT 'MANUAL',
    due_date DATE DEFAULT NULL,
    event_start DATETIME DEFAULT NULL,
    event_end DATETIME DEFAULT NULL,
    calendar_synced TINYINT(1) NOT NULL DEFAULT 0,
    created_by_agent TINYINT(1) NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_tasks_status (status),
    KEY idx_tasks_faculty (faculty_user_id),
    CONSTRAINT fk_tasks_faculty FOREIGN KEY (faculty_user_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_tasks_section FOREIGN KEY (section_id) REFERENCES sections (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Supporting Tables: Schedule Slots, Policy Docs, Chat Sessions/Messages, Email Outbox
CREATE TABLE IF NOT EXISTS schedule_slots (
    id BIGINT NOT NULL AUTO_INCREMENT,
    faculty_user_id BIGINT DEFAULT NULL,
    day_of_week VARCHAR(20) NOT NULL,
    start_time VARCHAR(10) NOT NULL,
    end_time VARCHAR(10) NOT NULL,
    course_code VARCHAR(30) DEFAULT NULL,
    title VARCHAR(160) NOT NULL,
    slot_type VARCHAR(30) NOT NULL,
    room VARCHAR(60) NOT NULL,
    section VARCHAR(30) DEFAULT NULL,
    notes VARCHAR(255) DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_schedule_day (day_of_week),
    CONSTRAINT fk_schedule_faculty FOREIGN KEY (faculty_user_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS policy_documents (
    id BIGINT NOT NULL AUTO_INCREMENT,
    doc_code VARCHAR(40) NOT NULL,
    title VARCHAR(200) NOT NULL,
    category VARCHAR(60) NOT NULL,
    effective_term VARCHAR(50) NOT NULL,
    summary VARCHAR(500) NOT NULL,
    content LONGTEXT NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_policy_doc_code (doc_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS chat_sessions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    session_key VARCHAR(64) NOT NULL,
    user_id BIGINT DEFAULT NULL,
    title VARCHAR(160) NOT NULL,
    course_code VARCHAR(30) DEFAULT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_chat_session_key (session_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 17. Chat Messages
CREATE TABLE IF NOT EXISTS chat_messages (
    id BIGINT NOT NULL AUTO_INCREMENT,
    session_id VARCHAR(64) NOT NULL DEFAULT 'default-workspace',
    user_id BIGINT DEFAULT NULL,
    sender VARCHAR(20) NOT NULL,
    message_text LONGTEXT NOT NULL,
    detected_intent VARCHAR(80) DEFAULT NULL,
    action_summary TEXT DEFAULT NULL,
    metadata_json LONGTEXT DEFAULT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_chat_session (session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 18. Recommendation Letters
CREATE TABLE IF NOT EXISTS recommendation_letters (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ref_number VARCHAR(50) NOT NULL,
    student_id BIGINT DEFAULT NULL,
    faculty_user_id BIGINT DEFAULT NULL,
    section_id BIGINT DEFAULT NULL,
    student_name VARCHAR(120) NOT NULL,
    student_reg_id VARCHAR(30) NOT NULL,
    recipient_institution VARCHAR(200) NOT NULL,
    program_name VARCHAR(160) NOT NULL DEFAULT 'M.Sc. in Software Engineering',
    purpose VARCHAR(80) NOT NULL,
    achievements TEXT DEFAULT NULL,
    highlights_notes TEXT DEFAULT NULL,
    faculty_remarks TEXT DEFAULT NULL,
    draft_text LONGTEXT DEFAULT NULL,
    final_text LONGTEXT DEFAULT NULL,
    letter_body LONGTEXT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    verification_code VARCHAR(80) DEFAULT NULL,
    approved_at DATETIME DEFAULT NULL,
    issued_by VARCHAR(120) NOT NULL DEFAULT 'Rahat Uddin Azad',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rec_ref_number (ref_number),
    UNIQUE KEY uk_rec_verification_code (verification_code),
    CONSTRAINT fk_rec_student FOREIGN KEY (student_id) REFERENCES students (id) ON DELETE SET NULL,
    CONSTRAINT fk_rec_faculty FOREIGN KEY (faculty_user_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_rec_section FOREIGN KEY (section_id) REFERENCES sections (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 19. Audit Logs (Immutable NFR-08 Trail)
CREATE TABLE IF NOT EXISTS audit_logs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT DEFAULT NULL,
    actor VARCHAR(100) NOT NULL DEFAULT 'Acadex AI Agent',
    actor_role VARCHAR(40) DEFAULT 'FACULTY',
    action_type VARCHAR(60) NOT NULL,
    entity_type VARCHAR(60) NOT NULL,
    entity_id VARCHAR(60) DEFAULT NULL,
    description TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_audit_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 20. Email Outbox (Local MySQL fallback for Spring Mail)
CREATE TABLE IF NOT EXISTS email_outbox (
    id BIGINT NOT NULL AUTO_INCREMENT,
    recipient_email VARCHAR(160) NOT NULL,
    subject VARCHAR(200) NOT NULL,
    body LONGTEXT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'QUEUED_LOCAL',
    error_message VARCHAR(300) DEFAULT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- IDEMPOTENT SYNTHETIC SEED DATA (Password for all seeded users: acadex123)
-- BCrypt hash of "acadex123": $2a$10$7EqJtq98hPqEX7fNZaFWoOePaWxn96p36WQoeG6Lruj3vjPGga31l
-- Note: DataSeeder.java also reconciles BCrypt hashes cleanly at boot.
-- ============================================================================

INSERT IGNORE INTO users (id, username, email, password_hash, full_name, department, active_role, enabled) VALUES
(1, 'rahat.azad', 'rahat.azad@diu.edu.bd', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Rahat Uddin Azad', 'Software Engineering', 'FACULTY', 1),
(2, 'imran.mahmud', 'imran.mahmud@diu.edu.bd', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Dr. Imran Mahmud', 'Software Engineering', 'FACULTY', 1),
(3, 'mentor.swe', 'mentor.swe@diu.edu.bd', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Farhana Akter Mentor', 'Software Engineering', 'MENTOR', 1),
(4, 'dept.admin', 'dept.admin@diu.edu.bd', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'SWE Department Admin', 'Software Engineering', 'DEPT_ADMIN', 1),
(5, 'sys.admin', 'sys.admin@diu.edu.bd', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Acadex System Admin', 'IT Operations', 'SYS_ADMIN', 1),
(6, '241-35-459', 'aporajita.459@diu.edu.bd', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Aporajita Sanyal Pooja', 'Software Engineering', 'STUDENT', 1),
(7, '241-35-385', 'taif.385@diu.edu.bd', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Taif Al Nafin', 'Software Engineering', 'STUDENT', 1),
(8, '241-35-088', 'raisul.088@diu.edu.bd', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Raisul Islam Khan', 'Software Engineering', 'STUDENT', 1);

INSERT IGNORE INTO user_roles (user_id, role) VALUES
(1, 'FACULTY'), (1, 'MENTOR'), (1, 'DEPT_ADMIN'),
(2, 'FACULTY'),
(3, 'MENTOR'),
(4, 'DEPT_ADMIN'), (4, 'FACULTY'),
(5, 'SYS_ADMIN'), (5, 'DEPT_ADMIN'),
(6, 'STUDENT'),
(7, 'STUDENT'),
(8, 'STUDENT');

INSERT IGNORE INTO students (id, user_id, student_id, full_name, email, phone, batch, semester, section, department, newly_registered) VALUES
(1, 6, '241-35-459', 'Aporajita Sanyal Pooja', 'aporajita.459@diu.edu.bd', '+8801711224401', 'Batch 42', 'Fall 2026', 'B2', 'Software Engineering', 0),
(2, 7, '241-35-385', 'Taif Al Nafin', 'taif.385@diu.edu.bd', '+8801711224402', 'Batch 42', 'Fall 2026', 'B2', 'Software Engineering', 0),
(3, 8, '241-35-088', 'Raisul Islam Khan', 'raisul.088@diu.edu.bd', '+8801711224403', 'Batch 42', 'Fall 2026', 'B2', 'Software Engineering', 0),
(4, NULL, '241-35-101', 'Tanvir Rahman', 'tanvir.101@diu.edu.bd', '+8801711224404', 'Batch 42', 'Fall 2026', 'B2', 'Software Engineering', 0),
(5, NULL, '241-35-102', 'Nusrat Jahan Mim', 'nusrat.102@diu.edu.bd', '+8801711224405', 'Batch 42', 'Fall 2026', 'B2', 'Software Engineering', 0),
(6, NULL, '241-35-103', 'Mahmudul Hasan Rafi', 'mahmudul.103@diu.edu.bd', '+8801711224406', 'Batch 42', 'Fall 2026', 'B2', 'Software Engineering', 0),
(7, NULL, '241-35-104', 'Farhana Yasmin Toma', 'farhana.104@diu.edu.bd', '+8801711224407', 'Batch 42', 'Fall 2026', 'B2', 'Software Engineering', 0),
(8, NULL, '241-35-105', 'Sadia Afrin Nabila', 'sadia.105@diu.edu.bd', '+8801711224408', 'Batch 42', 'Fall 2026', 'A1', 'Software Engineering', 0),
(9, NULL, '241-35-106', 'Rakibul Islam Shuvo', 'rakibul.106@diu.edu.bd', '+8801711224409', 'Batch 42', 'Fall 2026', 'A1', 'Software Engineering', 0),
(10, NULL, '241-35-107', 'Tasnim Tabassum Orpa', 'tasnim.107@diu.edu.bd', '+8801711224410', 'Batch 42', 'Fall 2026', 'B2', 'Software Engineering', 0);

INSERT IGNORE INTO mentor_assignments (id, mentor_user_id, student_id, notes) VALUES
(1, 3, 1, 'Batch 42 B2 capstone advising'),
(2, 3, 6, 'Attendance recovery and mentoring check-in'),
(3, 3, 7, 'Pre-final performance trend follow-up'),
(4, 1, 2, 'Honors research mentorship'),
(5, 1, 6, 'Section B2 faculty advising follow-up');

INSERT IGNORE INTO courses (id, code, title, course_type, section, batch, semester, credit_hours, department, faculty_user_id, faculty_name, room) VALUES
(1, 'SE 331', 'Software Engineering Design Capstone Project', 'THEORY', 'B2', 'Batch 42', 'Fall 2026', 3.0, 'Software Engineering', 1, 'Rahat Uddin Azad', 'AB4-702'),
(2, 'SE 332', 'Information System Security', 'THEORY', 'B2', 'Batch 42', 'Fall 2026', 3.0, 'Software Engineering', 1, 'Rahat Uddin Azad', 'AB4-605'),
(3, 'SE 333', 'Software Quality Assurance Lab', 'LAB', 'A1', 'Batch 42', 'Fall 2026', 1.5, 'Software Engineering', 2, 'Dr. Imran Mahmud', 'KT-512'),
(4, 'SE 221', 'Software Architecture & Design', 'THEORY', 'B2', 'Batch 42', 'Spring 2026', 3.0, 'Software Engineering', 1, 'Rahat Uddin Azad', 'AB4-510');

INSERT IGNORE INTO prerequisites (id, course_id, required_course_id, minimum_grade_point) VALUES
(1, 1, 4, 2.25),
(2, 2, 4, 2.00);

INSERT IGNORE INTO sections (id, course_id, section_name, batch, semester, faculty_user_id, faculty_name, room) VALUES
(1, 1, 'B2', 'Batch 42', 'Fall 2026', 1, 'Rahat Uddin Azad', 'AB4-702'),
(2, 2, 'B2', 'Batch 42', 'Fall 2026', 1, 'Rahat Uddin Azad', 'AB4-605'),
(3, 3, 'A1', 'Batch 42', 'Fall 2026', 2, 'Dr. Imran Mahmud', 'KT-512'),
(4, 4, 'B2', 'Batch 42', 'Spring 2026', 1, 'Rahat Uddin Azad', 'AB4-510');

INSERT IGNORE INTO enrollments (id, student_id, section_id, course_id, semester, status, grade_point, letter_grade) VALUES
(1, 1, 1, 1, 'Fall 2026', 'ENROLLED', 4.00, 'A+'),
(2, 2, 1, 1, 'Fall 2026', 'ENROLLED', 4.00, 'A+'),
(3, 3, 1, 1, 'Fall 2026', 'ENROLLED', 3.75, 'A'),
(4, 4, 1, 1, 'Fall 2026', 'ENROLLED', 3.50, 'A-'),
(5, 5, 1, 1, 'Fall 2026', 'ENROLLED', 4.00, 'A+'),
(6, 6, 1, 1, 'Fall 2026', 'ENROLLED', 3.25, 'B+'),
(7, 1, 2, 2, 'Fall 2026', 'ENROLLED', 4.00, 'A+'),
(8, 2, 2, 2, 'Fall 2026', 'ENROLLED', 4.00, 'A+'),
(9, 3, 2, 2, 'Fall 2026', 'ENROLLED', 3.50, 'A-'),
(10, 6, 2, 2, 'Fall 2026', 'ENROLLED', 3.00, 'B'),
(11, 8, 3, 3, 'Fall 2026', 'ENROLLED', 3.75, 'A'),
(12, 9, 3, 3, 'Fall 2026', 'ENROLLED', 3.50, 'A-'),
(13, 1, 4, 4, 'Spring 2026', 'COMPLETED', 4.00, 'A+'),
(14, 2, 4, 4, 'Spring 2026', 'COMPLETED', 3.75, 'A'),
(15, 7, 1, 1, 'Fall 2026', 'ENROLLED', 2.50, 'C+'),
(16, 10, 1, 1, 'Fall 2026', 'ENROLLED', 0.00, 'F'),
(17, 3, 4, 4, 'Spring 2026', 'COMPLETED', 3.75, 'A'),
(18, 6, 4, 4, 'Spring 2026', 'COMPLETED', 3.00, 'B'),
(19, 7, 4, 4, 'Spring 2026', 'COMPLETED', 3.75, 'A');

INSERT IGNORE INTO attendance_records (id, enrollment_id, class_date, status, marked_by) VALUES
(1, 1, '2026-10-01', 'PRESENT', 'Rahat Uddin Azad'),
(2, 1, '2026-10-05', 'PRESENT', 'Rahat Uddin Azad'),
(3, 1, '2026-10-08', 'PRESENT', 'Rahat Uddin Azad'),
(4, 1, '2026-10-12', 'PRESENT', 'Rahat Uddin Azad'),
(5, 1, '2026-10-15', 'PRESENT', 'Rahat Uddin Azad'),
(6, 1, '2026-10-19', 'PRESENT', 'Rahat Uddin Azad'),
(7, 1, '2026-10-22', 'PRESENT', 'Rahat Uddin Azad'),
(8, 1, '2026-10-26', 'PRESENT', 'Rahat Uddin Azad'),
(9, 1, '2026-10-29', 'PRESENT', 'Rahat Uddin Azad'),
(10, 1, '2026-11-02', 'PRESENT', 'Rahat Uddin Azad'),
(11, 2, '2026-10-01', 'PRESENT', 'Rahat Uddin Azad'),
(12, 2, '2026-10-05', 'PRESENT', 'Rahat Uddin Azad'),
(13, 2, '2026-10-08', 'PRESENT', 'Rahat Uddin Azad'),
(14, 2, '2026-10-12', 'PRESENT', 'Rahat Uddin Azad'),
(15, 2, '2026-10-15', 'PRESENT', 'Rahat Uddin Azad'),
(16, 2, '2026-10-19', 'PRESENT', 'Rahat Uddin Azad'),
(17, 2, '2026-10-22', 'PRESENT', 'Rahat Uddin Azad'),
(18, 2, '2026-10-26', 'PRESENT', 'Rahat Uddin Azad'),
(19, 2, '2026-10-29', 'PRESENT', 'Rahat Uddin Azad'),
(20, 2, '2026-11-02', 'ABSENT', 'Rahat Uddin Azad'),
(21, 3, '2026-10-01', 'PRESENT', 'Rahat Uddin Azad'),
(22, 3, '2026-10-05', 'PRESENT', 'Rahat Uddin Azad'),
(23, 3, '2026-10-08', 'PRESENT', 'Rahat Uddin Azad'),
(24, 3, '2026-10-12', 'PRESENT', 'Rahat Uddin Azad'),
(25, 3, '2026-10-15', 'ABSENT', 'Rahat Uddin Azad'),
(26, 4, '2026-10-01', 'PRESENT', 'Rahat Uddin Azad'),
(27, 4, '2026-10-05', 'PRESENT', 'Rahat Uddin Azad'),
(28, 4, '2026-10-08', 'PRESENT', 'Rahat Uddin Azad'),
(29, 4, '2026-10-12', 'PRESENT', 'Rahat Uddin Azad'),
(30, 4, '2026-10-15', 'ABSENT', 'Rahat Uddin Azad'),
(31, 5, '2026-10-01', 'PRESENT', 'Rahat Uddin Azad'),
(32, 5, '2026-10-05', 'PRESENT', 'Rahat Uddin Azad'),
(33, 5, '2026-10-08', 'PRESENT', 'Rahat Uddin Azad'),
(34, 5, '2026-10-12', 'PRESENT', 'Rahat Uddin Azad'),
(35, 5, '2026-10-15', 'PRESENT', 'Rahat Uddin Azad'),
-- 241-35-103 (enrollment 6 in SE 331): 11 PRESENT + 9 ABSENT out of 20 classes = 55.0% (below 60% threshold)
(36, 6, '2026-10-01', 'PRESENT', 'Rahat Uddin Azad'),
(37, 6, '2026-10-05', 'PRESENT', 'Rahat Uddin Azad'),
(38, 6, '2026-10-08', 'PRESENT', 'Rahat Uddin Azad'),
(39, 6, '2026-10-12', 'PRESENT', 'Rahat Uddin Azad'),
(40, 6, '2026-10-15', 'PRESENT', 'Rahat Uddin Azad'),
(41, 6, '2026-10-19', 'PRESENT', 'Rahat Uddin Azad'),
(42, 6, '2026-10-22', 'PRESENT', 'Rahat Uddin Azad'),
(43, 6, '2026-10-26', 'PRESENT', 'Rahat Uddin Azad'),
(44, 6, '2026-10-29', 'PRESENT', 'Rahat Uddin Azad'),
(45, 6, '2026-11-02', 'PRESENT', 'Rahat Uddin Azad'),
(46, 6, '2026-11-05', 'PRESENT', 'Rahat Uddin Azad'),
(47, 6, '2026-11-09', 'ABSENT', 'Rahat Uddin Azad'),
(48, 6, '2026-11-12', 'ABSENT', 'Rahat Uddin Azad'),
(49, 6, '2026-11-16', 'ABSENT', 'Rahat Uddin Azad'),
(50, 6, '2026-11-19', 'ABSENT', 'Rahat Uddin Azad'),
(51, 6, '2026-11-23', 'ABSENT', 'Rahat Uddin Azad'),
(52, 6, '2026-11-26', 'ABSENT', 'Rahat Uddin Azad'),
(53, 6, '2026-11-30', 'ABSENT', 'Rahat Uddin Azad'),
(54, 6, '2026-12-03', 'ABSENT', 'Rahat Uddin Azad'),
(55, 6, '2026-12-07', 'ABSENT', 'Rahat Uddin Azad'),
-- 241-35-104 (enrollment 15 in SE 331): 8 PRESENT out of 10 = 80.0% (not attendance-risk, declining marks risk)
(56, 15, '2026-10-01', 'PRESENT', 'Rahat Uddin Azad'),
(57, 15, '2026-10-05', 'PRESENT', 'Rahat Uddin Azad'),
(58, 15, '2026-10-08', 'PRESENT', 'Rahat Uddin Azad'),
(59, 15, '2026-10-12', 'PRESENT', 'Rahat Uddin Azad'),
(60, 15, '2026-10-15', 'PRESENT', 'Rahat Uddin Azad'),
(61, 15, '2026-10-19', 'PRESENT', 'Rahat Uddin Azad'),
(62, 15, '2026-10-22', 'PRESENT', 'Rahat Uddin Azad'),
(63, 15, '2026-10-26', 'PRESENT', 'Rahat Uddin Azad'),
(64, 15, '2026-10-29', 'ABSENT', 'Rahat Uddin Azad'),
(65, 15, '2026-11-02', 'ABSENT', 'Rahat Uddin Azad'),
-- SE 332 & SE 333 attendance samples
(66, 7, '2026-10-02', 'PRESENT', 'Rahat Uddin Azad'),
(67, 7, '2026-10-06', 'PRESENT', 'Rahat Uddin Azad'),
(68, 8, '2026-10-02', 'PRESENT', 'Rahat Uddin Azad'),
(69, 8, '2026-10-06', 'PRESENT', 'Rahat Uddin Azad'),
(70, 9, '2026-10-02', 'PRESENT', 'Rahat Uddin Azad'),
(71, 9, '2026-10-06', 'PRESENT', 'Rahat Uddin Azad'),
(72, 10, '2026-10-02', 'ABSENT', 'Rahat Uddin Azad'),
(73, 10, '2026-10-06', 'ABSENT', 'Rahat Uddin Azad'),
(74, 10, '2026-10-09', 'PRESENT', 'Rahat Uddin Azad'),
(75, 11, '2026-10-04', 'PRESENT', 'Dr. Imran Mahmud'),
(76, 11, '2026-10-11', 'PRESENT', 'Dr. Imran Mahmud'),
(77, 12, '2026-10-04', 'PRESENT', 'Dr. Imran Mahmud'),
(78, 12, '2026-10-11', 'ABSENT', 'Dr. Imran Mahmud');

INSERT IGNORE INTO assessment_plans (id, course_id, quiz, assignment, midterm, final_exam, presentation, attendance) VALUES
(1, 1, 15.00, 5.00, 25.00, 40.00, 8.00, 7.00),
(2, 2, 15.00, 5.00, 25.00, 40.00, 8.00, 7.00),
(3, 3, 15.00, 5.00, 25.00, 40.00, 8.00, 7.00);

INSERT IGNORE INTO assessments (id, section_id, course_id, assessment_type, component_key, title, total_marks, is_pending, held_date) VALUES
(1, 1, 1, 'QUIZ', 'quiz', 'SE 331 Architecture Quiz', 15.00, 0, '2026-10-15'),
(2, 1, 1, 'ASSIGNMENT', 'assignment', 'SE 331 SRS Specification', 5.00, 0, '2026-10-25'),
(3, 1, 1, 'MIDTERM', 'midterm', 'SE 331 Midterm Evaluation', 25.00, 0, '2026-11-10'),
(4, 1, 1, 'PRESENTATION', 'presentation', 'SE 331 Pre-Final Pitch', 8.00, 0, '2026-11-28'),
(5, 1, 1, 'FINAL_EXAM', 'final_exam', 'SE 331 Final Examination', 40.00, 1, NULL),
(6, 2, 2, 'QUIZ', 'quiz', 'SE 332 Threat Modeling Quiz', 15.00, 0, '2026-10-18'),
(7, 2, 2, 'MIDTERM', 'midterm', 'SE 332 Security Midterm', 25.00, 0, '2026-11-12'),
(8, 2, 2, 'FINAL_EXAM', 'final_exam', 'SE 332 Final Examination', 40.00, 1, NULL),
(9, 3, 3, 'LAB_TASK', 'lab_task', 'SE 333 Automated JUnit Lab Task', 25.00, 0, '2026-10-20'),
(10, 3, 3, 'LAB_REPORT', 'lab_report', 'SE 333 Test Plan Lab Report', 25.00, 0, '2026-11-05'),
(11, 3, 3, 'LAB_EVALUATION', 'lab_evaluation', 'SE 333 Lab Evaluation', 25.00, 0, '2026-11-25'),
(12, 1, 1, 'ATTENDANCE', 'attendance', 'SE 331 Attendance Component', 7.00, 0, '2026-12-01'),
(13, 3, 3, 'LAB_PERFORMANCE', 'lab_performance', 'SE 333 Lab Performance', 15.00, 0, '2026-11-15'),
(14, 3, 3, 'LAB_FINAL', 'final_exam', 'SE 333 Lab Final Exam', 10.00, 0, '2026-12-05');

INSERT IGNORE INTO assessment_scores (id, assessment_id, enrollment_id, student_id, obtained_marks) VALUES
-- 241-35-459 (top performer across SE 331)
(1, 1, 1, 1, 14.00), (2, 2, 1, 1, 5.00), (3, 3, 1, 1, 22.50), (4, 4, 1, 1, 7.50),
-- 241-35-385
(5, 1, 2, 2, 13.00), (6, 2, 2, 2, 4.50), (7, 3, 2, 2, 20.00), (8, 4, 2, 2, 7.00),
-- 241-35-088
(9, 1, 3, 3, 11.50), (10, 2, 3, 3, 4.00), (11, 3, 3, 3, 18.00), (12, 4, 3, 3, 6.50),
-- 241-35-101
(13, 1, 4, 4, 11.00), (14, 2, 4, 4, 4.00), (15, 3, 4, 4, 17.00), (16, 4, 4, 4, 6.00),
-- 241-35-102
(17, 1, 5, 5, 13.50), (18, 2, 5, 5, 4.50), (19, 3, 5, 5, 21.00), (20, 4, 5, 5, 7.00),
-- 241-35-103 (low attendance 55% in SE 331)
(21, 1, 6, 6, 10.00), (22, 2, 6, 6, 3.50), (23, 3, 6, 6, 15.50), (24, 4, 6, 6, 5.50),
-- 241-35-104 (declining performance: Quiz 12/15 = 80%, Assignment 4/5 = 80%, Midterm 11/25 = 44%, Presentation 3/8 = 37.5%)
(25, 1, 15, 7, 12.00), (26, 2, 15, 7, 4.00), (27, 3, 15, 7, 11.00), (28, 4, 15, 7, 3.00);

INSERT IGNORE INTO marks (id, course_id, student_id, enrollment_id, assessment_id, obtained_marks, quiz, assignment, midterm, final_exam, presentation, attendance, lab_task, lab_report, lab_performance, lab_evaluation, final_pending, total_marks, letter_grade, grade_point, remarks) VALUES
(1, 1, 1, 1, 1, 56.00, 14.00, 5.00, 22.50, 0.00, 7.50, 7.00, 0.00, 0.00, 0.00, 0.00, 1, 56.00, 'B-', 2.75, 'Pre-final 56.00/60 (93.3%); Final pending'),
(2, 1, 2, 2, 1, 51.00, 13.00, 4.50, 20.00, 0.00, 7.00, 6.50, 0.00, 0.00, 0.00, 0.00, 1, 51.00, 'C+', 2.50, 'Pre-final 51.00/60 (85.0%); Final pending'),
(3, 1, 3, 3, 1, 46.00, 11.50, 4.00, 18.00, 0.00, 6.50, 6.00, 0.00, 0.00, 0.00, 0.00, 1, 46.00, 'C', 2.25, 'Pre-final 46.00/60 (76.7%); Final pending'),
(4, 1, 4, 4, 1, 44.00, 11.00, 4.00, 17.00, 0.00, 6.00, 6.00, 0.00, 0.00, 0.00, 0.00, 1, 44.00, 'D', 2.00, 'Pre-final 44.00/60 (73.3%); Final pending'),
(5, 1, 5, 5, 1, 52.50, 13.50, 4.50, 21.00, 0.00, 7.00, 6.50, 0.00, 0.00, 0.00, 0.00, 1, 52.50, 'C+', 2.50, 'Pre-final 52.50/60 (87.5%); Final pending'),
(6, 1, 6, 6, 1, 38.50, 10.00, 3.50, 15.50, 0.00, 5.50, 4.00, 0.00, 0.00, 0.00, 0.00, 1, 38.50, 'F', 0.00, 'Pre-final 38.50/60 (64.2%); attendance 55% — Final pending'),
(7, 2, 1, 7, 7, 56.50, 14.00, 5.00, 23.00, 0.00, 7.50, 7.00, 0.00, 0.00, 0.00, 0.00, 1, 56.50, 'B-', 2.75, 'Pre-final 56.50/60 (94.2%); Final pending'),
(8, 2, 2, 8, 7, 50.00, 12.50, 4.50, 19.50, 0.00, 7.00, 6.50, 0.00, 0.00, 0.00, 0.00, 1, 50.00, 'C+', 2.50, 'Pre-final 50.00/60 (83.3%); Final pending'),
(9, 2, 3, 9, 7, 44.50, 11.00, 4.00, 17.50, 0.00, 6.00, 6.00, 0.00, 0.00, 0.00, 0.00, 1, 44.50, 'D', 2.00, 'Pre-final 44.50/60 (74.2%); Final pending'),
(10, 2, 6, 10, 7, 39.00, 9.50, 3.50, 15.00, 0.00, 5.50, 5.50, 0.00, 0.00, 0.00, 0.00, 1, 39.00, 'F', 0.00, 'Pre-final 39.00/60 (65.0%); Final pending'),
(11, 3, 8, 11, 9, 77.00, 12.50, 4.50, 19.00, 29.00, 6.00, 6.00, 22.00, 21.00, 18.00, 16.00, 0, 77.00, 'A', 3.75, 'Strong automated JUnit lab suite'),
(12, 3, 9, 12, 9, 71.00, 11.50, 4.00, 17.50, 26.50, 6.00, 5.50, 20.00, 19.50, 16.50, 15.00, 0, 71.00, 'A-', 3.50, 'Solid Selenium boundary lab suite'),
(13, 1, 7, 15, 1, 35.50, 12.00, 4.00, 11.00, 0.00, 3.00, 5.50, 0.00, 0.00, 0.00, 0.00, 1, 35.50, 'F', 0.00, 'Declining trajectory from Quiz (80%) to Midterm (44%) & Presentation (37.5%); Final pending');

INSERT IGNORE INTO alerts (id, enrollment_id, student_id, section_id, alert_type, severity, message, recommended_action, follow_up_note, email_sent, email_sent_at, status) VALUES
(1, 6, 6, 1, 'LOW_ATTENDANCE', 'HIGH', 'Attendance in SE 331 (Sec B2) is 55.0% (11/20 classes), below the 60.0% policy minimum.', 'Send early warning email and schedule mandatory attendance recovery counselling slot.', NULL, 0, NULL, 'NEW'),
(2, 15, 7, 1, 'DECLINING_PERFORMANCE', 'HIGH', 'Performance in SE 331 dropped by 36.25 percentage points (from 80.0% early components to 40.75% midterm/presentation) and term standing fell vs Spring 2026 GPA 3.75.', 'Schedule pre-final academic advising session and assign remedial sprint review.', NULL, 0, NULL, 'NEW'),
(3, 10, 6, 2, 'LOW_ATTENDANCE', 'MEDIUM', 'Attendance in SE 332 (Sec B2) is 33.3% (1/3 classes), requiring immediate check-in.', 'Review medical makeup ticket TKT-2026-101 and monitor attendance.', 'Medical documentation under review in TKT-2026-101.', 0, NULL, 'REVIEWED');

INSERT IGNORE INTO academic_tickets (id, ticket_code, student_id, section_id, assignee_id, student_name, student_reg_id, course_code, category, subject, description, reason, supporting_doc_url, attachment_path, priority, status, status_history_json, ai_suggested_reply, faculty_remark, counselling_slot, counselling_room) VALUES
(1, 'TKT-2026-101', 6, 2, 1, 'Mahmudul Hasan Rafi', '241-35-103', 'SE 332', 'MISSED_MIDTERM', 'Medical Makeup Midterm Request for SE 332', 'Sir, I was admitted for acute viral fever on Midterm day. Medical certificate and prescription are attached for verification under DIU Policy DIU-POL-02.', 'Acute viral fever hospitalization on SE 332 Midterm date; medical certificate attached.', 'https://drive.diu.edu.bd/docs/241-35-103-medical.pdf', 'https://drive.diu.edu.bd/docs/241-35-103-medical.pdf', 'URGENT', 'IN_REVIEW', '[{"timestamp":"2026-12-08T10:00:00","fromStatus":null,"toStatus":"SUBMITTED","actor":"241-35-103","actorRole":"STUDENT","remark":"Initial medical makeup submission"},{"timestamp":"2026-12-08T11:30:00","fromStatus":"SUBMITTED","toStatus":"IN_REVIEW","actor":"rahat.azad","actorRole":"FACULTY","remark":"Reviewing medical documentation"}]', 'Dear Mahmudul, your medical documentation satisfies DIU Exam Regulation DIU-POL-02 Section 4.2. Please attend the counselling slot at AB4-Faculty-308 with original prescriptions.', 'Medical prescription verified; counselling scheduled.', '2026-12-10 15:00-15:30', 'AB4-Faculty-308'),
(2, 'TKT-2026-102', 3, 1, 1, 'Raisul Islam Khan', '241-35-088', 'SE 331', 'ASSIGNMENT_EXTENSION', '48-Hour Extension for SE 331 Capstone SRS Draft', 'Dear Sir, our team had a Git merge conflict during final UML diagram export. Requesting a 48-hour grace period for Section B2 submission.', 'Git merge conflict delayed UML diagram export for Capstone SRS draft.', NULL, NULL, 'MEDIUM', 'SUBMITTED', '[{"timestamp":"2026-12-08T12:00:00","fromStatus":null,"toStatus":"SUBMITTED","actor":"241-35-088","actorRole":"STUDENT","remark":"Extension requested"}]', 'Dear Raisul, I have received your SE 331 extension request. Please ensure the updated SRS repository link is committed before Friday 11:59 PM.', NULL, NULL, NULL),
(3, 'TKT-2026-103', 1, 1, 1, 'Aporajita Sanyal Pooja', '241-35-459', 'SE 331', 'COUNSELLING', 'Capstone Architecture & MSc Advising Slot', 'Sir, I would like a 20-minute counselling session to review our SE 331 microservice deployment diagram and discuss graduate recommendation timelines.', 'Review SE 331 deployment diagram and graduate recommendation timelines.', NULL, NULL, 'MEDIUM', 'RESCHEDULED', '[{"timestamp":"2026-12-08T09:00:00","fromStatus":null,"toStatus":"SUBMITTED","actor":"241-35-459","actorRole":"STUDENT","remark":"Requested advising session"},{"timestamp":"2026-12-08T09:30:00","fromStatus":"SUBMITTED","toStatus":"IN_REVIEW","actor":"rahat.azad","actorRole":"FACULTY","remark":"Checking availability"},{"timestamp":"2026-12-08T10:15:00","fromStatus":"IN_REVIEW","toStatus":"RESCHEDULED","actor":"rahat.azad","actorRole":"FACULTY","remark":"Confirmed for Dec 11 morning office hours"}]', 'Dear Aporajita, your counselling appointment is confirmed in AB4-Faculty-308.', 'Confirmed for capstone & MSc advising.', '2026-12-11 11:30-12:00', 'AB4-Faculty-308'),
(4, 'TKT-2026-104', 4, 2, 1, 'Tanvir Rahman', '241-35-101', 'SE 332', 'MAKEUP_QUIZ', 'Makeup Quiz-2 Request (DIU Hackathon Duty)', 'Sir, I represented DIU SWE at the National Cyber Security Hackathon on Quiz-2 date. Official department participation letter attached.', 'Represented DIU SWE at National Cyber Security Hackathon on Quiz-2 date.', 'https://drive.diu.edu.bd/docs/241-35-101-hackathon.pdf', 'https://drive.diu.edu.bd/docs/241-35-101-hackathon.pdf', 'HIGH', 'APPROVED', '[{"timestamp":"2026-12-07T14:00:00","fromStatus":null,"toStatus":"SUBMITTED","actor":"241-35-101","actorRole":"STUDENT","remark":"Hackathon duty letter uploaded"},{"timestamp":"2026-12-07T16:00:00","fromStatus":"SUBMITTED","toStatus":"IN_REVIEW","actor":"rahat.azad","actorRole":"FACULTY","remark":"Verifying letter"},{"timestamp":"2026-12-07T17:00:00","fromStatus":"IN_REVIEW","toStatus":"APPROVED","actor":"rahat.azad","actorRole":"FACULTY","remark":"Approved makeup Quiz-2 per DIU-POL-02 Section 4.1"}]', 'Approved makeup Quiz-2 per DIU-POL-02 Section 4.1 (Official University Representation).', 'Verified official DIU SWE representation letter.', NULL, NULL),
(5, 'TKT-2026-105', 2, 1, 1, 'Taif Al Nafin', '241-35-385', 'SE 331', 'PRESENTATION_RESCHEDULING', 'Shift Pre-Final Defense Slot by 1 Day', 'Sir, I have a conflicting SWE internship technical interview scheduled on Monday morning.', 'Conflicting SWE internship interview during defense morning slot.', NULL, NULL, 'MEDIUM', 'AWAITING_STUDENT', '[{"timestamp":"2026-12-08T13:00:00","fromStatus":null,"toStatus":"SUBMITTED","actor":"241-35-385","actorRole":"STUDENT","remark":"Interview conflict notice"},{"timestamp":"2026-12-08T13:30:00","fromStatus":"SUBMITTED","toStatus":"IN_REVIEW","actor":"rahat.azad","actorRole":"FACULTY","remark":"Reviewing defense schedule"},{"timestamp":"2026-12-08T14:00:00","fromStatus":"IN_REVIEW","toStatus":"AWAITING_STUDENT","actor":"rahat.azad","actorRole":"FACULTY","remark":"Please attach official interview confirmation email"}]', NULL, 'Please upload the official interview invitation screenshot.', NULL, NULL),
(6, 'TKT-2026-106', 5, 1, 1, 'Nusrat Jahan Mim', '241-35-102', 'SE 331', 'ASSIGNMENT_EXTENSION', 'Retroactive Late Submission Waiver Request', 'Requesting waiver after deadline elapsed without prior communication.', 'Missed deadline without prior notice.', NULL, NULL, 'LOW', 'REJECTED', '[{"timestamp":"2026-12-05T10:00:00","fromStatus":null,"toStatus":"SUBMITTED","actor":"241-35-102","actorRole":"STUDENT","remark":"Submitted post-deadline request"},{"timestamp":"2026-12-05T12:00:00","fromStatus":"SUBMITTED","toStatus":"IN_REVIEW","actor":"rahat.azad","actorRole":"FACULTY","remark":"Checking submission log"},{"timestamp":"2026-12-05T15:00:00","fromStatus":"IN_REVIEW","toStatus":"REJECTED","actor":"rahat.azad","actorRole":"FACULTY","remark":"Post-deadline waiver without valid emergency proof cannot be approved under DIU-POL-02."}]', NULL, 'Post-deadline waiver without valid emergency proof cannot be approved under DIU-POL-02.', NULL, NULL),
(7, 'TKT-2026-107', 8, 3, 2, 'Sadia Afrin Nabila', '241-35-105', 'SE 333', 'MAKEUP_QUIZ', 'SE 333 Lab Quiz Makeup Request', 'Submitted medical certificate for SE 333 Lab Quiz absence.', 'Missed SE 333 Lab Quiz due to medical appointment.', NULL, NULL, 'MEDIUM', 'CLOSED', '[{"timestamp":"2026-12-01T10:00:00","fromStatus":null,"toStatus":"SUBMITTED","actor":"241-35-105","actorRole":"STUDENT","remark":"Created"},{"timestamp":"2026-12-01T12:00:00","fromStatus":"SUBMITTED","toStatus":"IN_REVIEW","actor":"imran.mahmud","actorRole":"FACULTY","remark":"Reviewing"},{"timestamp":"2026-12-01T14:00:00","fromStatus":"IN_REVIEW","toStatus":"APPROVED","actor":"imran.mahmud","actorRole":"FACULTY","remark":"Approved lab makeup"},{"timestamp":"2026-12-03T16:00:00","fromStatus":"APPROVED","toStatus":"CLOSED","actor":"imran.mahmud","actorRole":"FACULTY","remark":"Makeup completed and closed"}]', NULL, 'Lab makeup quiz graded and ticket closed.', NULL, NULL),
(8, 'TKT-2026-108', 10, NULL, NULL, 'Tasnim Tabassum Orpa', '241-35-107', NULL, 'COUNSELLING', 'General Semester Deferment Consultation', 'Need departmental guidance on credit load planning for next semester.', 'Need general departmental credit load consultation.', NULL, NULL, 'MEDIUM', 'SUBMITTED', '[{"timestamp":"2026-12-08T15:00:00","fromStatus":null,"toStatus":"SUBMITTED","actor":"241-35-107","actorRole":"STUDENT","remark":"Awaiting departmental assignment"}]', NULL, NULL, NULL, NULL);

INSERT IGNORE INTO counselling_appointments (id, ticket_id, student_id, mentor_or_faculty_id, student_name, student_reg_id, course_code, appointment_slot, scheduled_at, duration_minutes, room, room_or_link, status, notes) VALUES
(1, 1, 6, 1, 'Mahmudul Hasan Rafi', '241-35-103', 'SE 332', '2026-12-10 15:00-15:30', '2026-12-10 15:00:00', 30, 'AB4-Faculty-308', 'AB4-Faculty-308', 'CONFIRMED', 'Verify original medical discharge summary for SE 332 makeup midterm.'),
(2, 3, 1, 1, 'Aporajita Sanyal Pooja', '241-35-459', 'SE 331', '2026-12-11 11:30-12:00', '2026-12-11 11:30:00', 30, 'AB4-Faculty-308', 'https://meet.google.com/acadex-diu-b2', 'REQUESTED', 'Review SE 331 capstone microservice architecture and MSc reference.'),
(3, 4, 4, 1, 'Tanvir Rahman', '241-35-101', 'SE 332', '2026-12-06 10:00-10:30', '2026-12-06 10:00:00', 30, 'AB4-Faculty-308', 'AB4-Faculty-308', 'COMPLETED', 'Hackathon representation makeup completed.'),
(4, 2, 3, 1, 'Raisul Islam Khan', '241-35-088', 'SE 331', '2026-12-09 09:00-09:30', '2026-12-09 09:00:00', 30, 'AB4-Faculty-308', 'AB4-Faculty-308', 'CANCELLED', 'Cancelled after team resolved merge conflict.');

INSERT IGNORE INTO faculty_tasks (id, faculty_user_id, section_id, title, description, course_code, category, priority, status, source, due_date, event_start, event_end, calendar_synced, created_by_agent) VALUES
(1, 1, 1, 'Finalize SE 331 CO-PO Attainment Mapping', 'Upload Bloom taxonomy mapping matrix for Capstone milestone evaluations to DIU OBE portal.', 'SE 331', 'OBE', 'HIGH', 'IN_PROGRESS', 'MANUAL', '2026-12-12', '2026-12-12 10:00:00', '2026-12-12 11:30:00', 0, 0),
(2, 1, 2, 'Moderate SE 332 Final Question Paper', 'Complete departmental moderation checklist before exam controller submission.', 'SE 332', 'EXAM_PREP', 'URGENT', 'TO_DO', 'MANUAL', '2026-12-11', '2026-12-11 14:00:00', '2026-12-11 15:30:00', 0, 0),
(3, 1, 2, 'Verify SE 332 Makeup Midterm Eligibility for B2', 'Review medical documents for ticket TKT-2026-101 and log decision.', 'SE 332', 'ADVISING', 'HIGH', 'TO_DO', 'AI_EXTRACTED', '2026-12-14', NULL, NULL, 0, 1),
(4, 1, 1, 'Publish Batch 42 Section B2 Attendance Summary', 'Export attendance records from Acadex gradebook.', 'SE 331', 'ADMIN', 'LOW', 'DONE', 'MANUAL', '2026-12-05', NULL, NULL, 0, 0),
(5, 1, 1, 'Submit Overdue SE 331 Pre-Final Audit Report', 'Overdue departmental audit checklist requiring immediate sign-off.', 'SE 331', 'OBE', 'URGENT', 'TO_DO', 'MANUAL', '2026-12-01', NULL, NULL, 0, 0),
(6, 2, 3, 'Calibrate SE 333 QA Lab Grading Rubric', 'Imran Mahmud section lab evaluation rubric task.', 'SE 333', 'GRADING', 'MEDIUM', 'TO_DO', 'MANUAL', '2026-12-15', '2026-12-15 11:00:00', '2026-12-15 12:00:00', 0, 0);

INSERT IGNORE INTO schedule_slots (id, faculty_user_id, day_of_week, start_time, end_time, course_code, title, slot_type, room, section, notes) VALUES
(1, 1, 'SUNDAY', '08:30', '10:00', 'SE 331', 'Software Engineering Design Capstone Project', 'LECTURE', 'AB4-702', 'B2', 'Sprint architecture & milestone review'),
(2, 1, 'SUNDAY', '11:30', '13:00', 'SE 332', 'Information System Security', 'LECTURE', 'AB4-605', 'B2', 'Symmetric/Asymmetric cryptography & PKI'),
(3, 1, 'SUNDAY', '14:30', '16:00', NULL, 'Faculty Counselling & Script Review Hours', 'OFFICE_HOURS', 'AB4-Faculty-308', 'B2', 'Ticket resolution and student advising'),
(4, 1, 'MONDAY', '10:00', '11:30', 'SE 331', 'SE 331 Capstone Lab & Design Studio', 'LAB', 'KT-512', 'B2', 'Batch 42 team architecture mentoring'),
(5, 1, 'TUESDAY', '08:30', '10:00', 'SE 332', 'Information System Security', 'LECTURE', 'AB4-605', 'B2', 'OWASP Top 10 & Secure SDLC'),
(6, 1, 'TUESDAY', '11:30', '13:00', NULL, 'SWE OBE & Curriculum Moderation Meeting', 'MEETING', 'AB4-Conf-2', NULL, 'Fall 2026 exam moderation'),
(7, 1, 'WEDNESDAY', '10:00', '11:30', 'SE 331', 'Software Engineering Design Capstone Project', 'LECTURE', 'AB4-702', 'B2', 'Integration testing & CI/CD audit'),
(8, 1, 'THURSDAY', '10:00', '12:00', NULL, 'Batch 42 B2 Thesis & Counselling Hours', 'OFFICE_HOURS', 'AB4-Faculty-308', 'B2', 'Scheduled student counselling appointments');

INSERT IGNORE INTO policy_documents (id, doc_code, title, category, effective_term, summary, content) VALUES
(1, 'DIU-POL-01', 'DIU Uniform Grading System & Mark Distribution', 'GRADING', 'Fall 2026', 'Standard 100-mark 6-category split (Quiz 15, Assignment 5, Midterm 25, Final 40, Presentation 8, Attendance 7) and DIU 4.00 GPA scale.', 'Section 1.1 (Grading Scale): Daffodil International University (DIU) Department of Software Engineering follows the UGC-approved 4.00 GPA grading scale: 80-100 = A+ (4.00), 75-79 = A (3.75), 70-74 = A- (3.50), 65-69 = B+ (3.25), 60-64 = B (3.00), 55-59 = B- (2.75), 50-54 = C+ (2.50), 45-49 = C (2.25), 40-44 = D (2.00), Below 40 = F (0.00).\nSection 1.2 (Assessment Breakdown): Default theory course assessment plan totals 100 marks: Quiz 15%, Assignment 5%, Midterm Examination 25%, Final Examination 40%, Presentation 8%, and Attendance 7%.'),
(2, 'DIU-POL-02', 'Makeup Quiz & Midterm Examination Policy', 'EXAM_RULES', 'Fall 2026', 'Eligibility rules for medical, bereavement, and official DIU representation makeup assessments.', 'Section 4.1 (Eligibility): A student missing a Quiz or Midterm Examination due to hospitalization, documented medical emergency, immediate family bereavement, or official university representation may apply for a makeup assessment.\nSection 4.2 (Submission & Approval): The Academic Ticket must be submitted within 72 hours of the missed assessment with verifiable supporting documentation. Faculty advisors may approve one makeup Quiz directly; Midterm makeup requests require Head of Department endorsement and Exam Controller fee clearance.'),
(3, 'DIU-POL-03', 'Script Recheck & Grade Challenge Procedure', 'GRADING', 'Fall 2026', 'Student grade review window (5 working days) and faculty re-evaluation protocol.', 'Section 3.1 (Review Window): Students may request a script review within 5 working days of mark publication via an Academic Ticket.\nSection 3.2 (Rubric Walkthrough): The course teacher reviews the physical or digital script with the student during scheduled office hours using the official rubric. Any mark revision must be logged in the audit trail before final semester grade submission.'),
(4, 'DIU-POL-04', 'OBE Course File & CO-PO Attainment Standard', 'OBE', 'Fall 2026', 'BAETE-aligned Course Outcome (CO) to Program Outcome (PO) mapping requirements for SWE courses.', 'Section 5.1 (Course Outcome Mapping): Every SWE theory and lab course must maintain an OBE course file mapping each quiz, assignment, midterm, and final question to specific Course Outcomes (CO1-CO4) and Bloom Taxonomy levels (C2-C6).\nSection 5.2 (Attainment Threshold): Target attainment threshold is 60% of students scoring >= 60% in each CO.');

INSERT IGNORE INTO assessment_templates (id, template_code, title, course_code, assessment_type, total_marks, duration_minutes, obe_mapping, instructions, questions_json) VALUES
(1, 'ASM-SE331-PRES', 'SE 331 Capstone Final Defense Rubric', 'SE 331', 'RUBRIC', 8, 30, 'CO3 -> PO3 (Design/Development), Bloom C5', 'Evaluate Batch 42 Section B2 capstone teams using the weighted criteria below.', '[{"qNo":1,"marks":3,"co":"CO3","question":"System Architecture, Clean Domain Separation & Database Normalization"},{"qNo":2,"marks":3,"co":"CO4","question":"Live Working Demo, API Validation & End-to-End Integration"},{"qNo":3,"marks":2,"co":"CO2","question":"Presentation Clarity, Technical Q&A & Documentation Quality"}]'),
(2, 'ASM-SE332-Q2', 'SE 332 Quiz 2: Threat Modeling & Cryptography', 'SE 332', 'QUIZ', 15, 25, 'CO2 -> PO2 (Problem Analysis), Bloom C4', 'Answer all 3 questions concisely. Show STRIDE categories clearly.', '[{"qNo":1,"marks":5,"co":"CO2","question":"Classify three STRIDE threats against a university gradebook REST API and propose concrete mitigations."},{"qNo":2,"marks":5,"co":"CO3","question":"Compare AES-GCM vs. RSA-OAEP for encrypting stored academic transcripts."},{"qNo":3,"marks":5,"co":"CO4","question":"Explain how TLS 1.3 prevents downgrade and replay attacks."}]');

INSERT IGNORE INTO rubric_templates (id, faculty_id, section_id, title, assessment_type, max_marks, criteria_json, source) VALUES
(1, 1, 1, 'SE 331 Pre-Final Defense Evaluation Rubric', 'PRESENTATION', 8.00, '[{"criterion":"System Architecture & DB Schema","description":"Clean domain boundaries, MySQL normalization, and API design","coTag":"CO3","maxMarks":3.0},{"criterion":"End-to-End Integration & Testing","description":"Working Spring Boot + React flow and verified JUnit coverage","coTag":"CO4","maxMarks":3.0},{"criterion":"Presentation Clarity & Q&A","description":"Technical articulation and trace accuracy","coTag":"CO2","maxMarks":2.0}]', 'AI_DRAFT'),
(2, 1, 2, 'SE 332 Security Audit Midterm Rubric', 'MIDTERM', 25.00, '[{"criterion":"STRIDE Threat Modeling","description":"Identify realistic attack surfaces and trust boundaries","coTag":"CO2","maxMarks":10.0},{"criterion":"Cryptographic Design","description":"Correct selection of symmetric/asymmetric ciphers and key handling","coTag":"CO3","maxMarks":8.0},{"criterion":"OWASP Mitigation Analysis","description":"Actionable mitigations for injection and auth flaws","coTag":"CO4","maxMarks":7.0}]', 'MANUAL'),
(3, 2, 3, 'SE 333 Automated QA Lab Evaluation Rubric', 'LAB_EVALUATION', 25.00, '[{"criterion":"Test Suite Coverage","description":"Boundary and negative test coverage in JUnit","coTag":"CO3","maxMarks":15.0},{"criterion":"Assertion Quality & Reporting","description":"Clear assertions and defect documentation","coTag":"CO4","maxMarks":10.0}]', 'MANUAL');

INSERT IGNORE INTO chat_sessions (id, session_key, user_id, title, course_code) VALUES
(1, 'default-workspace', 1, 'SE 331 & SE 332 Faculty Operations', 'SE 331');

INSERT IGNORE INTO chat_messages (id, session_id, user_id, sender, message_text, detected_intent, action_summary, metadata_json) VALUES
(1, 'default-workspace', 1, 'AGENT', 'Welcome back, Rahat Uddin Azad · Faculty (DIU SWE, Batch 42, Section B2). Tell Acadex what you need — it understands, acts, and gets it done.', 'SYSTEM_GREETING', 'Workspace initialized for Rahat Uddin Azad (SE 331 & SE 332)', '{"navigateTab":"overview"}');

INSERT IGNORE INTO recommendation_letters (id, ref_number, student_id, faculty_user_id, section_id, student_name, student_reg_id, recipient_institution, program_name, purpose, achievements, highlights_notes, faculty_remarks, draft_text, final_text, letter_body, status, verification_code, approved_at, issued_by) VALUES
(1, 'REC-DIU-2026-041', 1, 1, 1, 'Aporajita Sanyal Pooja', '241-35-459', 'Technical University of Munich (TUM)', 'M.Sc. in Software Engineering', 'HIGHER_STUDY', 'SE 331 Pre-Final: 56.00/60 (93.33%), Attendance 100%, Spring 2026 SE 221: A+ (4.00)', 'Led Batch 42 Section B2 capstone architecture.', 'Consistently top-performing student in design capstone and security engineering.', NULL, 'To the Admissions Committee,\nTechnical University of Munich (TUM)\n\nIt is my pleasure to recommend Aporajita Sanyal Pooja (Student ID: 241-35-459, Batch 42, Section B2) from the Department of Software Engineering at Daffodil International University (DIU) for the M.Sc. in Software Engineering program at Technical University of Munich (TUM).\n\nAcross my courses SE 331 and SE 332, and Spring 2026 SE 221 (A+, GP 4.00), she demonstrated exceptional architectural precision and collaborative leadership.\n\nI endorse her application with my highest confidence.\n\nSincerely,\nRahat Uddin Azad\nFaculty Member, Department of Software Engineering\nDaffodil International University (DIU)\nVerification Code: REC-DIU-2026-041', 'To the Admissions Committee,\nTechnical University of Munich (TUM)\n\nIt is my pleasure to recommend Aporajita Sanyal Pooja (Student ID: 241-35-459, Batch 42, Section B2) from the Department of Software Engineering at Daffodil International University (DIU) for the M.Sc. in Software Engineering program at Technical University of Munich (TUM).\n\nAcross my courses SE 331 and SE 332, and Spring 2026 SE 221 (A+, GP 4.00), she demonstrated exceptional architectural precision and collaborative leadership.\n\nI endorse her application with my highest confidence.\n\nSincerely,\nRahat Uddin Azad\nFaculty Member, Department of Software Engineering\nDaffodil International University (DIU)\nVerification Code: REC-DIU-2026-041', 'APPROVED', 'REC-DIU-2026-041', '2026-12-08 12:00:00', 'Rahat Uddin Azad'),
(2, 'REC-DRAFT-2026-002', 2, 1, 1, 'Taif Al Nafin', '241-35-385', 'ETH Zurich', 'M.Sc. in Computer Science', 'SCHOLARSHIP', 'SE 331 Pre-Final: 51.00/60 (85.00%), Spring 2026 SE 221: A (3.75)', 'Strong API modeling and sprint coordination.', 'Recommended for graduate scholarship consideration.', 'Draft recommendation for Taif Al Nafin (241-35-385) in SE 331.', NULL, 'Draft recommendation for Taif Al Nafin (241-35-385) in SE 331.', 'DRAFT', NULL, NULL, 'Rahat Uddin Azad'),
(3, 'REC-DIU-2026-099', 8, 2, 3, 'Sadia Afrin Nabila', '241-35-105', 'KTH Royal Institute', 'QA Engineering Internship', 'INTERNSHIP', 'SE 333 QA Lab: 77.00/100 (A, GP 3.75)', 'Automated JUnit regression test suite.', 'Strong QA engineer candidate.', 'Approved QA internship reference.', 'Approved QA internship reference.', 'Approved QA internship reference.', 'APPROVED', 'REC-DIU-2026-099', '2026-12-08 14:00:00', 'Dr. Imran Mahmud');

INSERT IGNORE INTO audit_logs (id, user_id, actor, actor_role, action_type, entity_type, entity_id, description) VALUES
(1, 1, 'Rahat Uddin Azad', 'FACULTY', 'TICKET_APPROVE', 'ACADEMIC_TICKET', 'TKT-2026-104', 'Approved makeup Quiz-2 for Tanvir Rahman (241-35-101) per DIU-POL-02 Section 4.1.'),
(2, 1, 'Acadex AI Agent', 'FACULTY', 'TASK_EXTRACT', 'FACULTY_TASK', '3', 'Extracted AI task: Verify SE 332 Makeup Midterm Eligibility for B2.'),
(3, 1, 'Acadex AI Agent', 'FACULTY', 'LETTER_DRAFT', 'RECOMMENDATION_LETTER', 'REC-DIU-2026-041', 'Generated recommendation letter REC-DIU-2026-041 for Aporajita Sanyal Pooja (241-35-459).');
