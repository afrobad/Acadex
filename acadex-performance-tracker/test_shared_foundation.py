import pytest
from fastapi.testclient import TestClient
from sqlalchemy.orm import Session
from app.main import app
from app.database import SessionLocal
import app.models as m
from app.auth import create_access_token, hash_password
from app.audit import log_audit
from seed import seed_database
import datetime

client = TestClient(app)

@pytest.fixture(autouse=True)
def setup_pristine_db():
    seed_database(verbose=False)
    yield
    seed_database(verbose=False)

def get_auth_header(user_id: int, email: str, role: str) -> dict:
    token = create_access_token({"sub": str(user_id), "email": email, "role": role})
    return {"Authorization": f"Bearer {token}"}

# ============================================================================
# 1. ROLE-BASED ACCESS CONTROL (RBAC) TESTS
# ============================================================================

def test_demo_accounts_login_and_roles():
    """Verify demo faculty, department head, and student credentials and roles."""
    # Demo Faculty
    r_fac = client.post("/api/auth/login", json={"email": "faculty@diu.edu.bd", "password": "Password123"})
    assert r_fac.status_code == 200
    assert r_fac.json()["user"]["role"] == "faculty"

    # Demo Department Head
    r_head = client.post("/api/auth/login", json={"email": "head@diu.edu.bd", "password": "Password123"})
    assert r_head.status_code == 200
    assert r_head.json()["user"]["role"] == "dept_head"

    # Demo Student
    r_stu = client.post("/api/auth/login", json={"email": "student@diu.edu.bd", "password": "Password123"})
    assert r_stu.status_code == 200
    assert r_stu.json()["user"]["role"] == "student"

def test_role_registration_validation():
    """Verify role validation on registration (faculty, dept_head, student allowed; unknown rejected)."""
    # Allowed roles
    for role in ["faculty", "dept_head", "student"]:
        r = client.post("/api/auth/register", json={
            "name": f"Test {role.title()}",
            "email": f"test.{role}@diu.edu.bd",
            "password": "Password123",
            "role": role
        })
        assert r.status_code == 201, f"Expected 201 for role {role}, got {r.status_code}: {r.text}"
        assert r.json()["user"]["role"] == role

    # Disallowed role
    r_bad = client.post("/api/auth/register", json={
        "name": "Super Hacker",
        "email": "hacker@diu.edu.bd",
        "password": "Password123",
        "role": "superadmin"
    })
    assert r_bad.status_code == 422
    assert "role" in r_bad.text.lower()

def test_require_role_guard_enforcement():
    """Verify require_role allows authorized users, blocks unauthorized with 403, and unauthenticated with 401."""
    # Unauthenticated -> 401
    r_unauth = client.get("/api/audit-logs")
    assert r_unauth.status_code == 401

    # Student accessing audit-logs (which requires dept_head or faculty) -> 403
    db = SessionLocal()
    student = db.query(m.User).filter_by(role="student").first()
    faculty = db.query(m.User).filter_by(role="faculty").first()
    dept_head = db.query(m.User).filter_by(role="dept_head").first()

    headers_student = get_auth_header(student.id, student.email, student.role)
    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)
    headers_head = get_auth_header(dept_head.id, dept_head.email, dept_head.role)
    db.close()

    r_forbidden = client.get("/api/audit-logs", headers=headers_student)
    assert r_forbidden.status_code == 403
    assert "access forbidden" in r_forbidden.json()["detail"].lower()

    # Faculty allowed
    r_fac_ok = client.get("/api/audit-logs", headers=headers_faculty)
    assert r_fac_ok.status_code == 200

    # Dept Head allowed
    r_head_ok = client.get("/api/audit-logs", headers=headers_head)
    assert r_head_ok.status_code == 200

# ============================================================================
# 2. NOTIFICATION SYSTEM TESTS
# ============================================================================

def test_notification_retrieval_and_filtering():
    """Verify GET /api/notifications returns user-isolated notifications with unread filtering."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(role="faculty").first()
    student = db.query(m.User).filter_by(role="student").first()

    fac_id, fac_email, fac_role = faculty.id, faculty.email, faculty.role
    stu_id, stu_email, stu_role = student.id, student.email, student.role
    db.close()

    fac_headers = get_auth_header(fac_id, fac_email, fac_role)
    stu_headers = get_auth_header(stu_id, stu_email, stu_role)

    # 1. Fetch all faculty notifications
    r_all = client.get("/api/notifications", headers=fac_headers)
    assert r_all.status_code == 200
    fac_notifs = r_all.json()
    assert len(fac_notifs) >= 2
    # Verify all returned belong to faculty
    for n in fac_notifs:
        assert n["user_id"] == fac_id

    # 2. Fetch unread faculty notifications only
    r_unread = client.get("/api/notifications?unread_only=true", headers=fac_headers)
    assert r_unread.status_code == 200
    unread_notifs = r_unread.json()
    assert all(n["is_read"] is False for n in unread_notifs)
    assert len(unread_notifs) <= len(fac_notifs)

    # 3. User isolation: student should not see faculty notifications
    r_stu = client.get("/api/notifications", headers=stu_headers)
    assert r_stu.status_code == 200
    stu_notifs = r_stu.json()
    for n in stu_notifs:
        assert n["user_id"] == stu_id

def test_notification_mark_as_read_flow():
    """Verify PATCH /api/notifications/{id}/read and security isolation."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(role="faculty").first()
    student = db.query(m.User).filter_by(role="student").first()

    fac_id, fac_email, fac_role = faculty.id, faculty.email, faculty.role
    stu_id, stu_email, stu_role = student.id, student.email, student.role

    # Create fresh unread notification for faculty
    notif = m.Notification(
        user_id=fac_id,
        title="Test Notification",
        message="Please check your assessment schedule",
        link="#overview",
        is_read=False
    )
    db.add(notif)
    db.commit()
    db.refresh(notif)
    notif_id = notif.id
    db.close()

    fac_headers = get_auth_header(fac_id, fac_email, fac_role)
    stu_headers = get_auth_header(stu_id, stu_email, stu_role)

    # Cross-user attempt: student attempts to mark faculty notification as read -> 404
    r_cross = client.patch(f"/api/notifications/{notif_id}/read", headers=stu_headers)
    assert r_cross.status_code == 404

    # Non-existent notification -> 404
    r_404 = client.patch("/api/notifications/999999/read", headers=fac_headers)
    assert r_404.status_code == 404

    # Faculty marks own notification as read -> 200
    r_read = client.patch(f"/api/notifications/{notif_id}/read", headers=fac_headers)
    assert r_read.status_code == 200
    data = r_read.json()
    assert data["id"] == notif_id
    assert data["is_read"] is True

    # Verify state in DB
    db2 = SessionLocal()
    check = db2.get(m.Notification, notif_id)
    assert check.is_read is True
    db2.close()

def test_notification_mark_all_read():
    """Verify PATCH /api/notifications/mark-all-read marks all user's unread notifications."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(role="faculty").first()
    fac_id, fac_email, fac_role = faculty.id, faculty.email, faculty.role
    db.close()
    fac_headers = get_auth_header(fac_id, fac_email, fac_role)

    r_mark_all = client.patch("/api/notifications/mark-all-read", headers=fac_headers)
    assert r_mark_all.status_code == 200

    r_unread = client.get("/api/notifications?unread_only=true", headers=fac_headers)
    assert r_unread.status_code == 200
    assert len(r_unread.json()) == 0

# ============================================================================
# 3. AUDIT LOGGING TESTS
# ============================================================================

def test_log_audit_helper_and_persistence():
    """Verify log_audit creates well-formed audit records."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(role="faculty").first()
    fac_id = faculty.id

    entry = log_audit(
        db,
        action="TEST_ACTION",
        entity_type="test_entity",
        entity_id=123,
        user_id=fac_id,
        details={"key": "value", "count": 42}
    )

    assert entry.id is not None
    assert entry.action == "TEST_ACTION"
    assert entry.entity_type == "test_entity"
    assert entry.entity_id == "123"
    assert '"key": "value"' in entry.details
    assert entry.created_at is not None
    db.close()

def test_sensitive_actions_generate_audit_logs():
    """Verify course creation, assessment plan update, and danger rule configuration write audit entries."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(role="faculty").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    fac_id, fac_email, fac_role = faculty.id, faculty.email, faculty.role
    course_id = course.id
    db.close()

    headers = get_auth_header(fac_id, fac_email, fac_role)

    # 1. Update Assessment Plan
    new_plan = [
        {"category": "quiz", "max_marks": 15.0},
        {"category": "assignment", "max_marks": 5.0},
        {"category": "midterm", "max_marks": 30.0},
        {"category": "final", "max_marks": 40.0},
        {"category": "presentation", "max_marks": 8.0},
        {"category": "attendance", "max_marks": 7.0},
    ]
    r_plan = client.put(f"/api/courses/{course_id}/assessment-plan", json=new_plan, headers=headers)
    assert r_plan.status_code == 200

    # 2. Update Danger Zone Rules
    r_danger = client.put(f"/api/courses/{course_id}/danger-zone-rules", json={
        "quiz_limit": 11.0,
        "midterm_limit": 16.0,
        "class_limit": 14.0
    }, headers=headers)
    assert r_danger.status_code == 200

    # 3. Create Course
    r_course = client.post("/api/courses", json={
        "code": "SE 999",
        "name": "Advanced Architecture"
    }, headers=headers)
    assert r_course.status_code == 201

    # Verify audit entries through GET /api/audit-logs
    r_logs = client.get("/api/audit-logs", headers=headers)
    assert r_logs.status_code == 200
    logs = r_logs.json()
    actions = [l["action"] for l in logs]
    assert "UPDATE_ASSESSMENT_PLAN" in actions
    assert "UPDATE_DANGER_RULES" in actions
    assert "CREATE_COURSE" in actions
