# Acadex System Architecture

## Overview
Acadex is a specialized academic performance tracking and marks management platform built on FastAPI and SQLite/SQLAlchemy. It provides role-based access control (Faculty, Department Head, Student), automated risk classification (Danger Zone rules), explainable student performance warnings, and a centralized marks assessment engine.

---

## High-Level Module Structure

### 1. Authentication & RBAC (`app/auth.py`, `app/models.py`)
- **Roles**:
  - `faculty`: Manages assigned courses, enters marks, configures assessment items and danger rules.
  - `dept_head`: Oversees department performance metrics, inspects audit logs, reviews and approves/rejects mark change requests for locked courses.
  - `student`: Views enrolled course progress, attendance summary, and published marks.
- **Enforcement**:
  - `get_current_user`: Extracts and validates JWT Bearer tokens.
  - `require_role(*roles)`: FastAPI dependency enforcing role authorization with HTTP 403.

### 2. Notifications & Audit Trail (`app/models.py`, `app/audit.py`, `app/main.py`)
- **`notifications` Table**:
  - Per-user notifications with unread badge counter and real-time dropdown.
  - User-isolated query and mark-read endpoints.
- **`audit_logs` Table**:
  - Immutable audit trail recording sensitive operations (`CREATE_COURSE`, `UPDATE_MARKS`, `UPDATE_ASSESSMENT_PLAN`, `UPDATE_DANGER_RULES`, `LOCK_MARKS`, `APPROVE_MARK_CHANGE`, `REJECT_MARK_CHANGE`).

### 3. FR-03: Performance Tracker & Danger Zone Rules (`app/tracker.py`)
- Rule-based explainable risk classification:
  - Quiz danger limit, Midterm danger limit, Class performance limit (Attendance + Assignment + Presentation).
  - Classification: `Safe` (0 zones triggered), `Warning` (1 zone triggered), `Critical` (2+ zones triggered).

### 4. FR-04: Centralized Assessment & Marks Management
- **`assessment_items`**: Custom assessment entities per course (e.g., Quiz 1, Quiz 2, Assignment, Presentation, Midterm, Final) with custom max marks and due dates. Validates 100-mark total plan.
- **Dynamic Marks Grid**: Dynamic columns derived from assessment items, with atomic bulk upsert transactions.
- **`marks_history`**: Change logs recording `old_value`, `new_value`, change timestamp, modifier ID, and source (`grid`, `upload`, `approval`).
- **Lock & Approval Workflow**:
  - Courses can have marks locked (`is_marks_locked`).
  - Editing locked marks generates a `MarkChangeRequest` requiring Department Head approval with reason.
- **Excel & CSV In-Memory Processing**:
  - Dry-run upload preview (`POST /api/courses/{course_id}/marks/upload-preview`) with student matching and error highlighting.
  - Direct export to `.xlsx` and `.csv` (`GET /api/courses/{course_id}/marks/export`).
