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

def get_next_weekday(start_date: datetime.date, weekday_name: str) -> datetime.date:
    days = ["monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"]
    target_idx = days.index(weekday_name.lower())
    current_idx = start_date.weekday()
    days_ahead = (target_idx - current_idx + 7) % 7
    if days_ahead == 0:
        days_ahead = 7
    return start_date + datetime.timedelta(days=days_ahead)


# ============================================================================
# 1. ACADEMIC REQUESTS & TICKETS TESTS
# ============================================================================

def test_student_create_academic_request_and_notification():
    """Verify student can create an academic request, which creates a notification for faculty and audit log."""
    db = SessionLocal()
    student = db.query(m.User).filter_by(role="student").first()
    faculty = db.query(m.User).filter_by(role="faculty", email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    db.close()

    headers_student = get_auth_header(student.id, student.email, student.role)

    payload = {
        "faculty_id": faculty.id,
        "course_id": course.id,
        "category": "makeup_exam",
        "subject": "Midterm makeup exam request due to illness",
        "description": "I was hospitalized on the exam date and attached the doctor certificate."
    }

    resp = client.post("/api/requests", json=payload, headers=headers_student)
    assert resp.status_code == 201
    data = resp.json()
    assert data["subject"] == payload["subject"]
    assert data["status"] == "pending"
    assert data["student_name"] == student.name
    assert data["faculty_name"] == faculty.name
    req_id = data["id"]

    # Verify notification created for faculty
    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)
    notif_resp = client.get("/api/notifications?unread_only=true", headers=headers_faculty)
    assert notif_resp.status_code == 200
    notifs = notif_resp.json()
    assert any("Academic Request" in n["title"] and student.name in n["message"] for n in notifs)

    # Verify audit log entry (dept head has department-wide audit log visibility)
    db = SessionLocal()
    dept_head = db.query(m.User).filter_by(role="dept_head").first()
    db.close()
    headers_dept_head = get_auth_header(dept_head.id, dept_head.email, dept_head.role)
    audit_resp = client.get("/api/audit-logs?action=CREATE_ACADEMIC_REQUEST", headers=headers_dept_head)
    assert audit_resp.status_code == 200
    logs = audit_resp.json()
    assert any(l["entity_id"] == str(req_id) for l in logs)

def test_academic_request_validation():
    """Verify input validation for academic tickets (invalid category, non-existent faculty, non-student caller)."""
    db = SessionLocal()
    student = db.query(m.User).filter_by(role="student").first()
    faculty = db.query(m.User).filter_by(role="faculty", email="faculty@diu.edu.bd").first()
    db.close()

    headers_student = get_auth_header(student.id, student.email, student.role)
    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)

    # 1. Invalid category
    r_bad_cat = client.post("/api/requests", json={
        "faculty_id": faculty.id,
        "category": "scholarship_inquiry",
        "subject": "Scholarship status",
        "description": "Please check my scholarship."
    }, headers=headers_student)
    assert r_bad_cat.status_code == 422

    # 2. Non-existent faculty ID
    r_bad_fac = client.post("/api/requests", json={
        "faculty_id": 99999,
        "category": "general",
        "subject": "General question",
        "description": "Can I meet you during office hours?"
    }, headers=headers_student)
    assert r_bad_fac.status_code == 404

    # 3. Faculty user cannot submit a ticket (scoped to student)
    r_fac_post = client.post("/api/requests", json={
        "faculty_id": faculty.id,
        "category": "general",
        "subject": "Test ticket",
        "description": "Faculty submitting ticket."
    }, headers=headers_faculty)
    assert r_fac_post.status_code == 403

def test_faculty_list_and_filter_requests():
    """Verify faculty can list and filter assigned academic requests, and student sees own requests."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    db.close()

    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)
    headers_student = get_auth_header(student.id, student.email, student.role)

    # Faculty sees seeded requests
    r_all = client.get("/api/requests", headers=headers_faculty)
    assert r_all.status_code == 200
    items = r_all.json()
    assert len(items) >= 2

    # Filter by status=pending
    r_pending = client.get("/api/requests?status=pending", headers=headers_faculty)
    assert r_pending.status_code == 200
    pending_items = r_pending.json()
    assert all(i["status"] == "pending" for i in pending_items)
    assert len(pending_items) >= 1

    # Filter by category=attendance_issue
    r_att = client.get("/api/requests?category=attendance_issue", headers=headers_faculty)
    assert r_att.status_code == 200
    att_items = r_att.json()
    assert all(i["category"] == "attendance_issue" for i in att_items)

    # Student sees own requests
    r_student = client.get("/api/requests", headers=headers_student)
    assert r_student.status_code == 200
    assert len(r_student.json()) >= 2

def test_faculty_update_request_status_and_remark():
    """Verify faculty can update status/remark, triggering student notification and audit log."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    req = db.query(m.AcademicRequest).filter_by(status="pending", faculty_id=faculty.id).first()
    req_id = req.id
    db.close()

    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)
    headers_student = get_auth_header(student.id, student.email, student.role)

    payload = {
        "status": "resolved",
        "faculty_remark": "Verified question 3 and credited 2 marks to your Quiz 2 score."
    }
    patch_resp = client.patch(f"/api/requests/{req_id}", json=payload, headers=headers_faculty)
    assert patch_resp.status_code == 200
    data = patch_resp.json()
    assert data["status"] == "resolved"
    assert data["faculty_remark"] == payload["faculty_remark"]

    # Verify student received notification
    notif_resp = client.get("/api/notifications?unread_only=true", headers=headers_student)
    assert notif_resp.status_code == 200
    notifs = notif_resp.json()
    assert any("Academic Request Resolved" in n["title"] and "resolved" in n["message"] for n in notifs)

    # Verify audit log recorded
    audit_resp = client.get("/api/audit-logs?action=UPDATE_ACADEMIC_REQUEST", headers=headers_faculty)
    assert audit_resp.status_code == 200
    logs = audit_resp.json()
    assert any(l["entity_id"] == str(req_id) for l in logs)

def test_academic_request_rbac_isolation():
    """Verify another faculty or student cannot update requests assigned to someone else."""
    db = SessionLocal()
    other_faculty = db.query(m.User).filter_by(email="sadia.faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    kamrul_faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    req = db.query(m.AcademicRequest).filter_by(faculty_id=kamrul_faculty.id).first()
    req_id = req.id
    db.close()

    headers_other_faculty = get_auth_header(other_faculty.id, other_faculty.email, other_faculty.role)
    headers_student = get_auth_header(student.id, student.email, student.role)

    # Other faculty PATCH -> 403 Forbidden
    r_patch_other = client.patch(f"/api/requests/{req_id}", json={"status": "resolved"}, headers=headers_other_faculty)
    assert r_patch_other.status_code == 403

    # Student PATCH -> 403 Forbidden
    r_patch_student = client.patch(f"/api/requests/{req_id}", json={"status": "resolved"}, headers=headers_student)
    assert r_patch_student.status_code == 403

    # Other faculty GET -> does not see Dr. Kamrul's requests
    r_get_other = client.get("/api/requests", headers=headers_other_faculty)
    assert r_get_other.status_code == 200
    assert not any(i["id"] == req_id for i in r_get_other.json())


# ============================================================================
# 2. COUNSELLING SLOTS TESTS
# ============================================================================

def test_faculty_manage_counselling_slots():
    """Verify faculty can create, list, and delete counselling slots."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    db.close()

    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)
    headers_student = get_auth_header(student.id, student.email, student.role)

    # 1. Faculty creates slot
    slot_payload = {
        "day_of_week": "Thursday",
        "start_time": "09:00 AM",
        "end_time": "10:30 AM",
        "room_or_link": "Room 501, AB-3",
        "is_active": True
    }
    r_create = client.post("/api/counselling/slots", json=slot_payload, headers=headers_faculty)
    assert r_create.status_code == 201
    created_slot = r_create.json()
    slot_id = created_slot["id"]
    assert created_slot["day_of_week"] == "Thursday"
    assert created_slot["faculty_id"] == faculty.id

    # 2. Slot is in list
    r_list = client.get("/api/counselling/slots", headers=headers_faculty)
    assert r_list.status_code == 200
    assert any(s["id"] == slot_id for s in r_list.json())

    # 3. Student cannot create slot (403)
    r_stu_create = client.post("/api/counselling/slots", json=slot_payload, headers=headers_student)
    assert r_stu_create.status_code == 403

    # 4. Faculty deletes slot
    r_del = client.delete(f"/api/counselling/slots/{slot_id}", headers=headers_faculty)
    assert r_del.status_code == 200

    # 5. Slot no longer exists in list
    r_list_after = client.get("/api/counselling/slots", headers=headers_faculty)
    assert not any(s["id"] == slot_id for s in r_list_after.json())

def test_slot_rbac_isolation():
    """Verify other faculty cannot delete a slot belonging to another faculty member."""
    db = SessionLocal()
    kamrul_faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    sadia_faculty = db.query(m.User).filter_by(email="sadia.faculty@diu.edu.bd").first()
    slot = db.query(m.CounsellingSlot).filter_by(faculty_id=kamrul_faculty.id).first()
    slot_id = slot.id
    db.close()

    headers_sadia = get_auth_header(sadia_faculty.id, sadia_faculty.email, sadia_faculty.role)
    r_del = client.delete(f"/api/counselling/slots/{slot_id}", headers=headers_sadia)
    assert r_del.status_code == 403


# ============================================================================
# 3. COUNSELLING APPOINTMENTS & CONFLICT PREVENTION TESTS
# ============================================================================

def test_student_available_slots_and_booking():
    """Verify student checks availability, books an appointment, and faculty gets notified."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    # Find Wednesday slot
    wed_slot = db.query(m.CounsellingSlot).filter_by(faculty_id=faculty.id, day_of_week="Wednesday").first()
    slot_id = wed_slot.id
    db.close()

    headers_student = get_auth_header(student.id, student.email, student.role)
    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)

    # Next Wednesday date
    today = datetime.date.today()
    wed_date = get_next_weekday(today, "Wednesday")
    date_str = wed_date.isoformat()

    # 1. Check available slots
    r_avail = client.get(f"/api/counselling/available-slots?faculty_id={faculty.id}&date={date_str}", headers=headers_student)
    assert r_avail.status_code == 200
    avail_list = r_avail.json()
    assert len(avail_list) >= 1
    target_slot_status = next((s for s in avail_list if s["slot"]["id"] == slot_id), None)
    assert target_slot_status is not None
    assert target_slot_status["is_available"] is True

    # 2. Book appointment
    book_payload = {
        "slot_id": slot_id,
        "appointment_date": date_str,
        "topic": "Discussion on Project Proposal and System Architecture"
    }
    r_book = client.post("/api/counselling/book", json=book_payload, headers=headers_student)
    assert r_book.status_code == 201
    appt_data = r_book.json()
    assert appt_data["slot_id"] == slot_id
    assert appt_data["status"] == "booked"
    assert appt_data["student_name"] == student.name
    appt_id = appt_data["id"]

    # 3. Faculty notification verified
    notif_resp = client.get("/api/notifications?unread_only=true", headers=headers_faculty)
    assert notif_resp.status_code == 200
    assert any("New Counselling Appointment" in n["title"] and student.name in n["message"] for n in notif_resp.json())

    # 4. Check available slots again -> slot should now be unavailable
    r_avail_after = client.get(f"/api/counselling/available-slots?faculty_id={faculty.id}&date={date_str}", headers=headers_student)
    avail_after_list = r_avail_after.json()
    target_after = next((s for s in avail_after_list if s["slot"]["id"] == slot_id), None)
    assert target_after is not None
    assert target_after["is_available"] is False

def test_double_booking_conflict_prevention():
    """Verify double-booking attempts return 409 Conflict, and invalid date weekday returns 400 Bad Request."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    # Monday slot has a seeded booking
    mon_slot = db.query(m.CounsellingSlot).filter_by(faculty_id=faculty.id, day_of_week="Monday").first()
    seeded_appt = db.query(m.CounsellingAppointment).filter_by(slot_id=mon_slot.id, status="booked").first()
    booked_date = seeded_appt.appointment_date.isoformat()
    db.close()

    headers_student = get_auth_header(student.id, student.email, student.role)

    # 1. Attempt double-booking on already booked date -> 409 Conflict
    r_conflict = client.post("/api/counselling/book", json={
        "slot_id": mon_slot.id,
        "appointment_date": booked_date,
        "topic": "Another student trying to book same slot"
    }, headers=headers_student)
    assert r_conflict.status_code == 409
    assert "already booked" in r_conflict.json()["detail"].lower()

    # 2. Attempt booking Monday slot on a Tuesday date -> 400 Bad Request
    tuesday_date = get_next_weekday(datetime.date.today(), "Tuesday").isoformat()
    r_bad_day = client.post("/api/counselling/book", json={
        "slot_id": mon_slot.id,
        "appointment_date": tuesday_date,
        "topic": "Booking on wrong weekday"
    }, headers=headers_student)
    assert r_bad_day.status_code == 400
    assert "tuesday" in r_bad_day.json()["detail"].lower()

def test_appointment_status_update_and_cancellation():
    """Verify faculty marks appointment completed, student cancels appointment, and isolation rules hold."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    other_faculty = db.query(m.User).filter_by(email="sadia.faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    appt = db.query(m.CounsellingAppointment).filter_by(faculty_id=faculty.id, status="booked").first()
    appt_id = appt.id
    db.close()

    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)
    headers_other_faculty = get_auth_header(other_faculty.id, other_faculty.email, other_faculty.role)
    headers_student = get_auth_header(student.id, student.email, student.role)

    # 1. Unauthorized faculty cannot modify appointment -> 403
    r_unauth = client.patch(f"/api/counselling/appointments/{appt_id}", json={"status": "completed"}, headers=headers_other_faculty)
    assert r_unauth.status_code == 403

    # 2. Student cannot mark appointment as completed -> 403
    r_stu_complete = client.patch(f"/api/counselling/appointments/{appt_id}", json={"status": "completed"}, headers=headers_student)
    assert r_stu_complete.status_code == 403

    # 3. Faculty marks appointment completed with meeting notes -> 200
    r_complete = client.patch(f"/api/counselling/appointments/{appt_id}", json={
        "status": "completed",
        "meeting_notes": "Reviewed thesis outline and assigned literature survey."
    }, headers=headers_faculty)
    assert r_complete.status_code == 200
    data = r_complete.json()
    assert data["status"] == "completed"
    assert data["meeting_notes"] == "Reviewed thesis outline and assigned literature survey."

    # Verify student receives notification
    notif_resp = client.get("/api/notifications?unread_only=true", headers=headers_student)
    assert notif_resp.status_code == 200
    assert any("Counselling Appointment Completed" in n["title"] for n in notif_resp.json())

    # 4. Student can cancel their own appointment
    # Create another booking for cancellation test
    db = SessionLocal()
    wed_slot = db.query(m.CounsellingSlot).filter_by(faculty_id=faculty.id, day_of_week="Wednesday").first()
    db.close()
    wed_date = get_next_weekday(datetime.date.today(), "Wednesday").isoformat()

    r_new_book = client.post("/api/counselling/book", json={
        "slot_id": wed_slot.id,
        "appointment_date": wed_date,
        "topic": "To be cancelled"
    }, headers=headers_student)
    assert r_new_book.status_code == 201
    new_appt_id = r_new_book.json()["id"]

    # Student cancels
    r_cancel = client.patch(f"/api/counselling/appointments/{new_appt_id}", json={"status": "cancelled"}, headers=headers_student)
    assert r_cancel.status_code == 200
    assert r_cancel.json()["status"] == "cancelled"

    # Faculty receives cancellation notification
    fac_notifs = client.get("/api/notifications?unread_only=true", headers=headers_faculty).json()
    assert any("Cancelled" in n["title"] and student.name in n["message"] for n in fac_notifs)
