import pytest
import datetime
from fastapi.testclient import TestClient
from sqlalchemy.orm import Session
from app.main import app
from app.database import SessionLocal
import app.models as m
from app.auth import create_access_token
from seed import seed_database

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
# 1. FACULTY TASKS CRUD & RBAC ISOLATION TESTS
# ============================================================================

def test_faculty_task_crud_lifecycle():
    """Verify full CRUD lifecycle for faculty tasks with status/priority filtering."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    db.close()

    headers = get_auth_header(faculty.id, faculty.email, faculty.role)

    # 1. Create a task
    payload = {
        "course_id": course.id,
        "title": "Prepare Quiz 2 Question Set",
        "description": "Include 3 conceptual and 2 programming questions.",
        "priority": "high",
        "due_date": str(datetime.date.today() + datetime.timedelta(days=4)),
        "status": "todo"
    }
    resp = client.post("/api/tasks", json=payload, headers=headers)
    assert resp.status_code == 201
    data = resp.json()
    task_id = data["id"]
    assert data["title"] == payload["title"]
    assert data["priority"] == "high"
    assert data["status"] == "todo"
    assert data["course_code"] == course.code
    assert data["is_auto_generated"] is False

    # 2. List tasks
    list_resp = client.get("/api/tasks", headers=headers)
    assert list_resp.status_code == 200
    tasks = list_resp.json()
    assert any(t["id"] == task_id for t in tasks)

    # Filter by priority
    filt_resp = client.get("/api/tasks?priority=high", headers=headers)
    assert filt_resp.status_code == 200
    for t in filt_resp.json():
        assert t["priority"] == "high"

    # Filter by status
    filt_status = client.get("/api/tasks?status=todo", headers=headers)
    assert filt_status.status_code == 200
    for t in filt_status.json():
        assert t["status"] == "todo"

    # 3. Update task
    update_payload = {
        "status": "in_progress",
        "priority": "urgent",
        "description": "Updated: questions drafted, need department review."
    }
    patch_resp = client.patch(f"/api/tasks/{task_id}", json=update_payload, headers=headers)
    assert patch_resp.status_code == 200
    updated = patch_resp.json()
    assert updated["status"] == "in_progress"
    assert updated["priority"] == "urgent"
    assert "need department review" in updated["description"]

    # 4. Delete task
    del_resp = client.delete(f"/api/tasks/{task_id}", headers=headers)
    assert del_resp.status_code == 200

    # Verify deleted
    get_after_del = client.get("/api/tasks", headers=headers)
    assert all(t["id"] != task_id for t in get_after_del.json())

def test_faculty_task_cross_faculty_rbac_isolation():
    """Verify cross-faculty RBAC isolation (other faculty/student cannot see or modify)."""
    db = SessionLocal()
    faculty_a = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    faculty_b = db.query(m.User).filter_by(email="sadia.faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    db.close()

    headers_a = get_auth_header(faculty_a.id, faculty_a.email, faculty_a.role)
    headers_b = get_auth_header(faculty_b.id, faculty_b.email, faculty_b.role)
    headers_s = get_auth_header(student.id, student.email, student.role)

    # Faculty A creates a task
    resp = client.post("/api/tasks", json={
        "title": "Faculty A Private Task",
        "priority": "medium",
        "status": "todo"
    }, headers=headers_a)
    assert resp.status_code == 201
    task_id = resp.json()["id"]

    # Student cannot view or create tasks (403 Forbidden)
    assert client.get("/api/tasks", headers=headers_s).status_code == 403
    assert client.post("/api/tasks", json={"title": "Hacked"}, headers=headers_s).status_code == 403

    # Faculty B lists tasks -> Faculty A's task should not be in the list
    list_b = client.get("/api/tasks", headers=headers_b)
    assert list_b.status_code == 200
    assert all(t["id"] != task_id for t in list_b.json())

    # Faculty B tries to patch Faculty A's task -> 403 Forbidden
    patch_b = client.patch(f"/api/tasks/{task_id}", json={"status": "done"}, headers=headers_b)
    assert patch_b.status_code == 403

    # Faculty B tries to delete Faculty A's task -> 403 Forbidden
    del_b = client.delete(f"/api/tasks/{task_id}", headers=headers_b)
    assert del_b.status_code == 403

# ============================================================================
# 2. CLASS ROUTINE & SCHEDULE TESTS
# ============================================================================

def test_schedule_creation_and_listing():
    """Verify class schedule creation and listing."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    db.close()

    headers = get_auth_header(faculty.id, faculty.email, faculty.role)

    # Create schedule slot on Wednesday
    payload = {
        "course_id": course.id,
        "day_of_week": "Wednesday",
        "start_time": "11:30 AM",
        "end_time": "01:00 PM",
        "room": "Room 501, AB-4",
        "class_type": "lecture"
    }
    resp = client.post("/api/schedules", json=payload, headers=headers)
    assert resp.status_code == 201
    data = resp.json()
    assert data["day_of_week"] == "Wednesday"
    assert data["start_time"] == "11:30 AM"
    assert data["end_time"] == "01:00 PM"
    assert data["course_code"] == course.code

    # List schedules
    list_resp = client.get("/api/schedules?day_of_week=Wednesday", headers=headers)
    assert list_resp.status_code == 200
    schedules = list_resp.json()
    assert any(s["id"] == data["id"] for s in schedules)

def test_schedule_overlapping_conflict_rejection():
    """Verify overlapping time-slot conflict detection returns HTTP 409 Conflict."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    db.close()

    headers = get_auth_header(faculty.id, faculty.email, faculty.role)

    # In seed data, Demo Faculty already has Sunday 08:30 AM - 10:00 AM (SE 331)
    # Attempt 1: Identical slot (08:30 AM - 10:00 AM)
    conflict_1 = {
        "course_id": course.id,
        "day_of_week": "Sunday",
        "start_time": "08:30 AM",
        "end_time": "10:00 AM",
        "room": "Room 999",
        "class_type": "lecture"
    }
    resp1 = client.post("/api/schedules", json=conflict_1, headers=headers)
    assert resp1.status_code == 409
    assert "conflict" in resp1.json()["detail"].lower()

    # Attempt 2: Overlapping slot (09:00 AM - 10:30 AM)
    conflict_2 = {
        "course_id": course.id,
        "day_of_week": "Sunday",
        "start_time": "09:00 AM",
        "end_time": "10:30 AM",
        "room": "Room 999",
        "class_type": "lecture"
    }
    resp2 = client.post("/api/schedules", json=conflict_2, headers=headers)
    assert resp2.status_code == 409

    # Attempt 3: Enclosed slot (08:45 AM - 09:45 AM)
    conflict_3 = {
        "course_id": course.id,
        "day_of_week": "Sunday",
        "start_time": "08:45 AM",
        "end_time": "09:45 AM",
        "room": "Room 999",
        "class_type": "lab"
    }
    resp3 = client.post("/api/schedules", json=conflict_3, headers=headers)
    assert resp3.status_code == 409

    # Invalid time: start >= end (10:00 AM - 08:30 AM)
    bad_time = {
        "course_id": course.id,
        "day_of_week": "Sunday",
        "start_time": "10:00 AM",
        "end_time": "08:30 AM",
        "room": "Room 999",
        "class_type": "lecture"
    }
    bad_resp = client.post("/api/schedules", json=bad_time, headers=headers)
    assert bad_resp.status_code == 400

def test_schedule_non_overlapping_same_day():
    """Verify adjacent or distinct time slots on the same day succeed without conflict."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    db.close()

    headers = get_auth_header(faculty.id, faculty.email, faculty.role)

    # In seed data, Demo Faculty has Sunday 08:30 AM - 10:00 AM
    # Create adjacent slot right after: Sunday 10:00 AM - 11:30 AM
    adjacent_slot = {
        "course_id": course.id,
        "day_of_week": "Sunday",
        "start_time": "10:00 AM",
        "end_time": "11:30 AM",
        "room": "Room 602, AB-4",
        "class_type": "lecture"
    }
    resp = client.post("/api/schedules", json=adjacent_slot, headers=headers)
    assert resp.status_code == 201

    # Create afternoon slot: Sunday 02:00 PM - 03:30 PM
    afternoon_slot = {
        "course_id": course.id,
        "day_of_week": "Sunday",
        "start_time": "02:00 PM",
        "end_time": "03:30 PM",
        "room": "Room 602, AB-4",
        "class_type": "counselling"
    }
    resp2 = client.post("/api/schedules", json=afternoon_slot, headers=headers)
    assert resp2.status_code == 201

def test_schedule_cross_faculty_isolation():
    """Verify schedule isolation: another faculty cannot delete slots and can have own slots at same time."""
    db = SessionLocal()
    faculty_a = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    faculty_b = db.query(m.User).filter_by(email="sadia.faculty@diu.edu.bd").first()
    course_b = db.query(m.Course).filter_by(faculty_id=faculty_b.id).first()
    sched_a = db.query(m.ClassSchedule).filter_by(faculty_id=faculty_a.id).first()
    db.close()

    headers_b = get_auth_header(faculty_b.id, faculty_b.email, faculty_b.role)

    # Faculty B tries to delete Faculty A's schedule -> 403 Forbidden
    del_resp = client.delete(f"/api/schedules/{sched_a.id}", headers=headers_b)
    assert del_resp.status_code == 403

    # Faculty B can create a schedule at the same time as Faculty A (e.g. Sunday 08:30 AM - 10:00 AM)
    # because they are different faculty members in different rooms!
    slot_b = {
        "course_id": course_b.id,
        "day_of_week": "Sunday",
        "start_time": "08:30 AM",
        "end_time": "10:00 AM",
        "room": "Room 303, AB-1",
        "class_type": "lecture"
    }
    resp_b = client.post("/api/schedules", json=slot_b, headers=headers_b)
    assert resp_b.status_code == 201

# ============================================================================
# 3. SMART DETERMINISTIC TASK GENERATOR TESTS
# ============================================================================

def test_smart_auto_suggest_generation_and_deduplication():
    """Verify smart auto-suggest detects critical students, pending requests, and unrecorded marks, with deduplication."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    db.close()

    headers = get_auth_header(faculty.id, faculty.email, faculty.role)

    # 1. Trigger auto-suggest first time
    resp = client.post("/api/tasks/auto-suggest", headers=headers)
    assert resp.status_code == 200
    data = resp.json()
    assert data["tasks_created"] > 0
    created_count = data["tasks_created"]
    created_titles = [t["title"] for t in data["tasks"]]

    # Verify task properties
    for task in data["tasks"]:
        assert task["is_auto_generated"] is True
        assert task["status"] == "todo"
        assert task["faculty_id"] == faculty.id
        assert task["course_id"] is not None

    # 2. Trigger auto-suggest second time: deduplication must kick in!
    resp2 = client.post("/api/tasks/auto-suggest", headers=headers)
    assert resp2.status_code == 200
    data2 = resp2.json()
    # No new duplicate tasks should be created since active tasks with the same titles already exist
    assert data2["tasks_created"] == 0
    assert len(data2["tasks"]) == 0

    # 3. Mark one auto-generated task as "done", then re-run auto-suggest
    # Deduplication only protects active tasks ("todo", "in_progress")
    db = SessionLocal()
    completed_task = db.query(m.FacultyTask).filter_by(faculty_id=faculty.id, status="todo", is_auto_generated=True).first()
    target_title = completed_task.title
    completed_task.status = "done"
    db.commit()
    db.close()

    resp3 = client.post("/api/tasks/auto-suggest", headers=headers)
    assert resp3.status_code == 200
    data3 = resp3.json()
    # Now that the task is "done", auto-suggest can re-suggest it if the condition still holds
    assert any(t["title"] == target_title for t in data3["tasks"])

# ============================================================================
# 4. AUDIT LOGGING VERIFICATION
# ============================================================================

def test_audit_logging_tasks_and_schedules():
    """Verify audit log entries are generated for task and schedule actions."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    db.close()

    headers = get_auth_header(faculty.id, faculty.email, faculty.role)

    # 1. Task action: Create & Delete
    t_resp = client.post("/api/tasks", json={
        "course_id": course.id,
        "title": "Audit Test Task",
        "priority": "low"
    }, headers=headers)
    t_id = t_resp.json()["id"]

    client.delete(f"/api/tasks/{t_id}", headers=headers)

    # 2. Schedule action: Create & Delete
    s_resp = client.post("/api/schedules", json={
        "course_id": course.id,
        "day_of_week": "Friday",
        "start_time": "09:00 AM",
        "end_time": "10:30 AM",
        "room": "Room 701",
        "class_type": "lecture"
    }, headers=headers)
    s_id = s_resp.json()["id"]

    client.delete(f"/api/schedules/{s_id}", headers=headers)

    # 3. Check audit log records
    db = SessionLocal()
    create_task_log = db.query(m.AuditLog).filter_by(action="CREATE_FACULTY_TASK", entity_id=str(t_id)).first()
    delete_task_log = db.query(m.AuditLog).filter_by(action="DELETE_FACULTY_TASK", entity_id=str(t_id)).first()
    create_sched_log = db.query(m.AuditLog).filter_by(action="CREATE_CLASS_SCHEDULE", entity_id=str(s_id)).first()
    delete_sched_log = db.query(m.AuditLog).filter_by(action="DELETE_CLASS_SCHEDULE", entity_id=str(s_id)).first()
    db.close()

    assert create_task_log is not None
    assert delete_task_log is not None
    assert create_sched_log is not None
    assert delete_sched_log is not None
