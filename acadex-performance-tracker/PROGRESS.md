# Acadex Implementation Progress

## Branch: `full-build`

### Shared Foundation (Completed)
- [x] RBAC: `User.role` extended with `faculty`, `dept_head`, `student`
- [x] RBAC: `require_role(*roles)` FastAPI dependency
- [x] Demo users in `seed.py`: `head@diu.edu.bd` and `student@diu.edu.bd`
- [x] Notification System: `notifications` table, `GET /api/notifications`, `PATCH /api/notifications/{id}/read`
- [x] Notification UI: Navbar bell icon with unread badge and dropdown menu
- [x] Audit Logging: `audit_logs` table, `log_audit(...)` helper, sensitive action hooks
- [x] Navigation Shell: 6 new module tabs and responsive placeholder cards in `static/index.html`
- [x] Shared Foundation Test Suite: 8/8 tests passed (37/37 total tests passed)

### FR-04: Centralized Assessment and Marks Management
- [x] Step 1 Planning approved
- [x] Database models: `assessment_items`, `marks_history`, `mark_change_requests`, `Course.is_marks_locked`
- [x] Schemas and validation
- [x] Assessment Items CRUD & 100-mark plan validation
- [x] Bulk Marks Upsert integrated with `marks_history` and locked course protection
- [x] In-Memory Excel / CSV Upload Preview endpoint
- [x] Course Marks Lock and Dept Head Approval Workflow
- [x] Marks Export endpoint (.xlsx / .csv)
- [x] Comprehensive test suite for FR-04 backend (`test_marks_management_fr04.py`, 42/42 tests passing)
- [x] Step 2: Frontend wiring in `static/index.html` (Marks & Assessments tab)
  - [x] Assessment Items Manager (item chips, plan total weight warning badge, add/rename/delete)
  - [x] Centralized Marks Grid (student search, dirty-cell tracking, atomic save, inline error tooltips)
  - [x] Per-cell and per-row Marks History modal (`/api/courses/{id}/marks/history`)
  - [x] In-memory Excel/CSV Upload with Preview modal (file validation, match statistics, save valid rows)
  - [x] Course Lock / Unlock toggle and Locked mark status
  - [x] Mark Change Request flow on locked cells and Dept Head Pending Approvals review panel
  - [x] Export marks buttons (.xlsx and .csv)
  - [x] All 42 automated tests verified passing

### FR-05: Academic Request, Ticket & Counselling Appointment Management
- [x] Step 1 Planning approved
- [x] Database models (`app/models.py`):
  - `AcademicRequest` (`academic_requests`): student_id, course_id, faculty_id, category, subject, description, status, faculty_remark, timestamps
  - `CounsellingSlot` (`counselling_slots`): faculty_id, day_of_week, start_time, end_time, room_or_link, is_active
  - `CounsellingAppointment` (`counselling_appointments`): slot_id, student_id, faculty_id, appointment_date, topic, status, meeting_notes
- [x] Schemas and validation (`app/schemas.py`)
- [x] Academic Request APIs (`app/main.py`):
  - `GET /api/requests` (scoped list & filter by status, category, course)
  - `POST /api/requests` (student submission, faculty notification, audit logging)
  - `PATCH /api/requests/{id}` (faculty review, status update, faculty remark, student notification, audit logging)
- [x] Counselling Slot APIs (`app/main.py`):
  - `GET /api/counselling/slots`
  - `POST /api/counselling/slots`
  - `DELETE /api/counselling/slots/{id}` (with faculty ownership RBAC isolation)
  - `GET /api/counselling/available-slots` (day matching and appointment reservation check)
- [x] Counselling Appointment APIs (`app/main.py`):
  - `POST /api/counselling/book` (double-booking conflict prevention with HTTP 409, weekday validation, faculty notification, audit logging)
  - `GET /api/counselling/appointments` (scoped by role with status/date filters)
  - `PATCH /api/counselling/appointments/{id}` (faculty complete/cancel with meeting notes, student cancellation, cross-role RBAC enforcement)
- [x] Demo seed data in `seed.py` (2 academic requests, 2 counselling slots, 1 booked appointment)
- [x] Pytest suite (`test_requests_counselling_fr05.py` - 10/10 passed, 52/52 total tests passing)
- [x] Step 2: Frontend wiring in `static/index.html` (Academic Requests & Counselling Appointments tabs)
  - [x] Academic Requests & Tickets Panel (role-aware views, counters, status/category filters, Review & Remark modal)
  - [x] Counselling Slots & Appointments Manager (weekly recurring slot management, slot discovery by date, booking with conflict rejection, completion & cancellation)
  - [x] Student Detail Modal Quick Action ("Schedule Counselling" button)
  - [x] Full regression verification (52/52 tests passing)

### FR-06: Integrated Faculty Task & Schedule Management
- [x] Step 1 Planning approved
- [x] Database models (`app/models.py`):
  - `FacultyTask` (`faculty_tasks`): faculty_id, course_id (nullable), title, description, priority, due_date, status, is_auto_generated, created_at, updated_at
  - `ClassSchedule` (`class_schedules`): faculty_id, course_id, day_of_week, start_time, end_time, room, class_type, created_at
- [x] Schemas and validation (`app/schemas.py`):
  - `FacultyTaskCreate`, `FacultyTaskUpdate`, `FacultyTaskOut`, `AutoSuggestResponse`
  - `ClassScheduleCreate`, `ClassScheduleOut`
- [x] Faculty Tasks APIs (`app/main.py`):
  - `GET /api/tasks` (scoped to faculty_id == current_user.id with status, priority, course_id filters)
  - `POST /api/tasks` (course ownership validation, audit logging)
  - `PATCH /api/tasks/{id}` (RBAC cross-faculty 403 enforcement, audit logging)
  - `DELETE /api/tasks/{id}` (RBAC cross-faculty 403 enforcement, audit logging)
- [x] Smart Deterministic Task Generator (`POST /api/tasks/auto-suggest`):
  - Detects Critical danger-zone students via `compute_warnings`
  - Detects pending academic requests awaiting review
  - Detects unrecorded assessment items missing marks
  - Deduplication prevents re-generating tasks for existing active ("todo", "in_progress") titles
  - Audit logging (`AUTO_GENERATE_TASKS`)
- [x] Class Routine & Schedules APIs (`app/main.py`):
  - `GET /api/schedules` (filtered by day_of_week, course_id, faculty_id)
  - `POST /api/schedules` (overlapping time-slot conflict rejection with HTTP 409 Conflict, time validation with HTTP 400, audit logging)
  - `DELETE /api/schedules/{id}` (cross-faculty RBAC isolation 403, audit logging)
- [x] Demo seed data in `seed.py` (2 sample tasks, 3 weekly class routine slots)
- [x] Pytest suite (`test_tasks_schedule_fr06.py` - 8/8 passed, 60/60 total tests passing)
- [x] Step 2: Frontend wiring in `static/index.html` (Tasks & Schedule tab, `#tab-tasks`)
  - [x] Faculty Task Board (Kanban 3-column view: To Do, In Progress, Done)
  - [x] Priority filters (all, urgent, high, medium, low) and Course filter dropdown
  - [x] Task cards with priority badges, course tags, due dates, and "Auto-Generated" badge
  - [x] Quick status-move buttons (`▶ In Progress`, `✔ Done`, `◀ To Do`, `↺ Reopen`, `🗑 Delete`)
  - [x] "+ New Task" modal (`POST /api/tasks`)
  - [x] "✨ Smart Auto-Suggest Tasks" button (`POST /api/tasks/auto-suggest`) with toast feedback
  - [x] Weekly Class Routine & Timetable grid grouped by day of week (Sunday to Saturday) with class type badge
  - [x] "+ Add Class Slot" modal (`POST /api/schedules`) with conflict alert container for HTTP 409
  - [x] Slot deletion (`DELETE /api/schedules/{id}`)
  - [x] Floating toast notification utility (`showToast`)
  - [x] All 60 automated tests verified passing

### FR-07: Context-Aware AI Assistant & Academic Template Generator
- [x] Step 1 Planning approved
- [x] Shared AI Service Layer (`app/ai_service.py`):
  - Dual-mode architecture: calls Gemini/OpenAI API if keys configured; seamlessly falls back to offline deterministic academic generator with zero downtime
  - Domain-rich prompt crafting with live course metrics (Danger Zone student counts, average scores, pending tasks)
  - Multi-type template generation (`syllabus`, `notice`, `exam_guideline`, `warning_email`, `rubric`)
- [x] Database models (`app/models.py`):
  - `AIChatSession` (`ai_chat_sessions`): faculty_id, course_id (nullable), title, created_at, cascade-delete messages
  - `AIChatMessage` (`ai_chat_messages`): session_id, role (user, assistant), content, created_at
  - `GeneratedTemplate` (`generated_templates`): faculty_id, course_id (nullable), template_type, title, content, created_at
- [x] Schemas and validation (`app/schemas.py`):
  - `AIChatRequest`, `AIChatResponse`, `AIChatMessageOut`, `AIChatSessionOut`
  - `TemplateGenerateRequest`, `GeneratedTemplateOut`
- [x] Backend APIs (`app/main.py`):
  - `GET /api/ai/sessions` (faculty-scoped session list with message counts)
  - `GET /api/ai/sessions/{id}/messages` (chronological turn history, 403/404 isolation)
  - `DELETE /api/ai/sessions/{id}` (session deletion with audit logging)
  - `POST /api/ai/chat` (live course metric injection, multi-turn history, user/assistant message persistence, audit logging)
  - `POST /api/ai/templates/generate` (metadata-enriched academic markdown generation, DB persistence, audit logging)
  - `GET /api/ai/templates` (faculty-scoped template list with course_id and template_type filters)
  - `DELETE /api/ai/templates/{id}` (scoped template deletion with audit logging)
- [x] Demo seed data in `seed.py` (sample chat session with intervention dialogue, sample syllabus and warning email templates)
- [x] Pytest suite (`test_ai_assistant_fr07.py` - 7/7 passed, 67/67 total tests passing)
- [x] Step 2: Frontend wiring in `static/index.html` (AI Assistant & Templates tab, `#tab-ai`):
  - [x] Sub-tab navigation (`Context-Aware AI Assistant` vs `Academic Document & Template Generator`)
  - [x] AI Assistant Chat sidebar (session list, active highlights, turn count, + New Chat, delete session)
  - [x] Course context selector with live status badge (`Live Context Injected` vs `General Pedagogical Mode`)
  - [x] Quick inquiry prompt chips (Danger-Zone analysis, intervention plan, quiz & rubric ideas, active course tasks)
  - [x] Real-time message streaming with user/assistant speech bubbles, formatted Markdown display, loading indicator
  - [x] Academic Document & Template Generator form (type, linked course, tone, custom context)
  - [x] Live Document Preview card with one-click Markdown clipboard copy and .md / .txt file download
  - [x] Saved Templates Library with category filtering (`notice`, `warning_email`, `rubric`, `syllabus`, `exam_guideline`), Preview, and Delete
  - [x] All 67 automated tests verified passing

### FR-02: Intelligent Course Registration & Prerequisite Verification (Completed)
- [x] Database model (`app/models.py`):
  - `CoursePrerequisite` (`course_prerequisites`) with `id`, `course_id`, `prerequisite_course_id`, and unique constraint `(course_id, prerequisite_course_id)`
  - `Course.credits` (`Integer`, default `3`) with safe SQLite `PRAGMA table_info` schema migration
- [x] Schemas & validation (`app/schemas.py`):
  - `CoursePrerequisiteCreate`, `CoursePrerequisiteOut`, `CatalogPrerequisiteItem`, `CourseCatalogItemOut`, `CourseRegistrationOut`
- [x] Backend Endpoints (`app/main.py`):
  - `POST /api/courses/{course_id}/prerequisites`: Faculty (own course) & Dept Head prerequisite linking with self-prereq/duplicate rejection and audit logging
  - `DELETE /api/courses/{course_id}/prerequisites/{prereq_id}`: Faculty (own course) & Dept Head prerequisite removal with audit logging
  - `GET /api/courses/catalog`: Authenticated catalog with credits, prerequisites, and student eligibility (`is_enrolled`, `is_eligible`, `missing_prerequisites`)
  - `POST /api/courses/{course_id}/register`: Student self-registration with duplicate `409 Conflict` check, >= 40% prerequisite standing verification (`400 Bad Request` on missing prerequisites), confirmation notification, and audit logging
- [x] Seed data (`seed.py`): Idempotent seeding of `SE 331` requiring `CSE 221` and demo student record
- [x] Frontend UI (`static/index.html`):
  - "Manage Course Prerequisites" card in `#tab-setup`
  - "Course Registration" tab (`#tab-registration`) with credits, prerequisite badges, eligible Register button, and disabled Prerequisite Missing badge
- [x] Pytest suite (`test_prerequisites_fr02.py` - 3/3 passed)

### FR-01 through FR-08 Status: 100% Complete!
- All functional requirements (FR-01 through FR-08) implemented and verified (79/79 tests passing).

### FR-08: Automated Recommendation Letter Generator & Verification Portal
- [x] Step 1 Planning approved
- [x] Database model (`app/models.py`):
  - `RecommendationLetter` (`recommendation_letters`): id, verification_code (unique string `REC-DIU-XXXXXX`), student_id, faculty_id, course_id, purpose, target_institution, student_achievements, status, letter_content, faculty_remarks, created_at, finalized_at
- [x] Dual-Mode AI Synthesis (`app/ai_service.py`):
  - `generate_recommendation_letter(...)` with live LLM engine and deterministic fallback
  - Pulls student's enrolled courses with this faculty, exact continuous percentage/marks, academic standing, student achievements, and verification code
- [x] Schemas & validation (`app/schemas.py`):
  - `RecommendationRequestCreate`, `RecommendationDirectCreate`, `RecommendationUpdate`, `RecommendationOut`, `RecommendationVerifyOut`
- [x] Backend Endpoints (`app/main.py`):
  - `POST /api/recommendations/request`: Student request submission with faculty notification and audit log
  - `POST /api/recommendations/direct`: Faculty direct draft initiation with AI synthesis
  - `GET /api/recommendations`: Role-scoped recommendation list (student, faculty, dept_head)
  - `GET /api/recommendations/{id}`: Detailed recommendation letter fetch with RBAC isolation
  - `POST /api/recommendations/{id}/draft` & `POST /api/recommendations/generate`: Generate/regenerate AI draft with real course marks
  - `PATCH /api/recommendations/{id}`: Edit content, remarks, or reject with student notification
  - `POST /api/recommendations/{id}/finalize`: Finalization locking status, generating verification code, student notification, and audit log
  - `GET /api/recommendations/{id}/export?format=pdf|txt`: Streams ReportLab institutional PDF or clean TXT document for finalized letters
  - `GET /api/recommendations/verify/{verification_code}`: Public unauthenticated endpoint returning authenticity metadata without leaking marks
- [x] Seed data (`seed.py`): Idempotent seeding of 1 requested recommendation and 1 finalized recommendation with known code `REC-DIU-20268801`
- [x] Pytest suite (`test_recommendations_fr08.py` - 9/9 passed, 76/76 total tests passing)
- [x] Step 2: Frontend wiring in `static/index.html` (Recommendation Letters tab, `#tab-recommendations`):
  - [x] Public Authenticity Verification Widget with live check against `/api/recommendations/verify/{code}`, green certified card & red invalid alert
  - [x] Role-aware summary stats bar (Requested, Drafts, Finalized, Rejected counters) for faculty / dept head
  - [x] Faculty / Dept Head View: "+ Write New Recommendation" direct modal (`#modal-write-rec`), filterable letter cards, and comprehensive "Recommendation Letter Editor" (`#modal-rec-editor`) with dual-mode AI draft synthesis, live letter editing, save draft, rejection with remarks, and finalization & code issuance
  - [x] Student View: "+ Request Recommendation Letter" modal (`#modal-request-rec`) targeting faculty, purpose, course, and key achievements; status tracking badges; and one-click printable PDF & TXT downloads
  - [x] Tab switching hook integrated into `switchTab('recommendations')`
  - [x] Full test suite verified passing (76/76 tests passed via pytest)






