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
- [ ] Step 2: Frontend wiring in `static/index.html` (Marks & Assessments tab)
