import io
import json
import pytest
import openpyxl
from unittest.mock import patch, MagicMock
from fastapi.testclient import TestClient

from app.main import app
from app.database import SessionLocal
from app import models as m
from seed import seed_database, seed_if_empty

client = TestClient(app)


@pytest.fixture(autouse=True)
def reset_db():
    seed_database(verbose=False)
    yield
    seed_database(verbose=False)


def _login(email: str, password: str = "Password123") -> dict:
    res = client.post("/api/auth/login", json={"email": email, "password": password})
    assert res.status_code == 200, res.text
    token = res.json()["access_token"]
    return {"Authorization": f"Bearer {token}"}


def test_idempotent_seed_if_empty_and_student_registration_persistence():
    # Calling seed_if_empty multiple times should never crash or duplicate users
    seed_if_empty(verbose=False)
    seed_if_empty(verbose=False)

    # Register a new student and verify Student record + course enrollment + persistence
    reg_res = client.post("/api/auth/register", json={
        "name": "Ayesha Siddika",
        "email": "ayesha.new@diu.edu.bd",
        "password": "Password123",
        "role": "student"
    })
    assert reg_res.status_code == 201, reg_res.text
    student_headers = {"Authorization": f"Bearer {reg_res.json()['access_token']}"}

    # Verify Student row was created in DB
    db = SessionLocal()
    try:
        st = db.query(m.Student).filter(m.Student.email == "ayesha.new@diu.edu.bd").first()
        assert st is not None
        assert st.name == "Ayesha Siddika"
    finally:
        db.close()

    # Enroll in CSE 221 (no prerequisites) via catalog
    cat_res = client.get("/api/courses/catalog", headers=student_headers)
    assert cat_res.status_code == 200
    cse221 = next(c for c in cat_res.json() if c["code"] == "CSE 221")
    enr_res = client.post(f"/api/courses/{cse221['id']}/register", headers=student_headers)
    assert enr_res.status_code == 201, enr_res.text

    # Student can immediately fetch their live academic document
    doc_res = client.get("/api/students/me/academic-document", headers=student_headers)
    assert doc_res.status_code == 200
    doc = doc_res.json()
    assert doc["student_email"] == "ayesha.new@diu.edu.bd"
    assert any(c["course_code"] == "CSE 221" for c in doc["courses"])


def test_auto_upload_excel_updates_all_6_categories_and_reports_unmatched():
    faculty_headers = _login("faculty@diu.edu.bd")

    # Create a fresh course (has no AssessmentItems yet, testing auto-creation of all 6)
    c_res = client.post("/api/courses", headers=faculty_headers, json={
        "code": "SE 490",
        "name": "Automated Testing Lab",
        "credits": 3
    })
    assert c_res.status_code == 201
    course_id = c_res.json()["id"]

    # Enroll demo student (241-35-301)
    enr_res = client.post(f"/api/courses/{course_id}/students", headers=faculty_headers, json={
        "student_code": "241-35-301",
        "name": "Tanvir Rahman",
        "email": "student@diu.edu.bd"
    })
    assert enr_res.status_code == 201

    # Build an .xlsx workbook with 1 registered student + 1 unregistered student
    wb = openpyxl.Workbook()
    ws = wb.active
    ws.append(["Student ID", "Student Name", "Mid", "Final", "Assignment", "Presentation", "Quiz", "Attendance"])
    ws.append(["241-35-301", "Tanvir Rahman", 24, 35, 4.5, 7, 13, 6.5])
    ws.append(["241-35-999", "Unregistered Ghost", 20, 30, 4, 6, 12, 5])
    buf = io.BytesIO()
    wb.save(buf)
    buf.seek(0)

    up_res = client.post(
        f"/api/courses/{course_id}/auto-upload-marks",
        headers=faculty_headers,
        files={"file": ("marks.xlsx", buf.getvalue(), "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")}
    )
    assert up_res.status_code == 200, up_res.text
    data = up_res.json()
    assert data["source_type"] == "excel"
    assert data["updated_count"] == 1
    assert data["unmatched_count"] == 1
    assert data["unmatched_rows"][0]["student_id"] == "241-35-999"
    assert len(data["auto_created_assessments"]) == 6

    st_update = data["updated_students"][0]
    assert st_update["student_code"] == "241-35-301"
    assert st_update["new_marks"] == {
        "mid": 24.0,
        "final": 35.0,
        "assignment": 4.5,
        "presentation": 7.0,
        "quiz": 13.0,
        "attendance": 6.5,
    }
    assert st_update["total_obtained"] == 90.0
    assert st_update["letter_grade"] == "A+"
    assert st_update["danger_status"] == "safe"

    # Verify StudentDocument persisted in SQLite and Student PDF works immediately
    student_headers = _login("student@diu.edu.bd")
    doc_res = client.get("/api/students/me/academic-document", headers=student_headers)
    assert doc_res.status_code == 200
    doc = doc_res.json()
    se490 = next(c for c in doc["courses"] if c["course_code"] == "SE 490")
    assert se490["marks"]["mid"]["obtained"] == 24.0
    assert se490["marks"]["final"]["obtained"] == 35.0
    assert se490["marks"]["assignment"]["obtained"] == 4.5
    assert se490["marks"]["presentation"]["obtained"] == 7.0
    assert se490["marks"]["quiz"]["obtained"] == 13.0
    assert se490["marks"]["attendance"]["obtained"] == 6.5

    pdf_res = client.get("/api/students/me/academic-document/pdf", headers=student_headers)
    assert pdf_res.status_code == 200
    assert pdf_res.headers["content-type"] == "application/pdf"
    assert pdf_res.content[:4] == b"%PDF"


def test_auto_upload_csv_flexible_headers_and_danger_zone_recalculation():
    faculty_headers = _login("faculty@diu.edu.bd")
    courses = client.get("/api/courses", headers=faculty_headers).json()
    se331 = next(c for c in courses if c["code"] == "SE 331")

    # Enroll demo student in SE 331
    client.post(f"/api/courses/{se331['id']}/students", headers=faculty_headers, json={
        "student_code": "241-35-301",
        "name": "Tanvir Rahman",
        "email": "student@diu.edu.bd"
    })

    csv_content = (
        "Code,Full Name,Mid-Term,Final Exam,Assign,Pres,QZ,Att.\n"
        "241-35-301,Tanvir Rahman,8,12,1,2,4,2\n"
    ).encode("utf-8")

    up_res = client.post(
        f"/api/courses/{se331['id']}/auto-upload-marks",
        headers=faculty_headers,
        files={"file": ("sheet.csv", csv_content, "text/csv")}
    )
    assert up_res.status_code == 200, up_res.text
    data = up_res.json()
    assert data["source_type"] == "csv"
    assert data["updated_count"] == 1
    st = data["updated_students"][0]
    assert st["danger_status"] == "critical"
    assert st["letter_grade"] == "F"


def test_auto_upload_image_gemini_vision_mock_and_fallback():
    faculty_headers = _login("faculty@diu.edu.bd")
    courses = client.get("/api/courses", headers=faculty_headers).json()
    cse221 = next(c for c in courses if c["code"] == "CSE 221")

    client.post(f"/api/courses/{cse221['id']}/students", headers=faculty_headers, json={
        "student_code": "241-35-301",
        "name": "Tanvir Rahman",
        "email": "student@diu.edu.bd"
    })

    fake_png = b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR"

    # 1. Without GEMINI_API_KEY and without ocr_text -> clean 400 notice (no 500 crash)
    with patch.dict("os.environ", {"GEMINI_API_KEY": ""}, clear=False):
        r_no_key = client.post(
            f"/api/courses/{cse221['id']}/auto-upload-marks",
            headers=faculty_headers,
            files={"file": ("photo.png", fake_png, "image/png")}
        )
        assert r_no_key.status_code == 400
        assert "GEMINI_API_KEY" in r_no_key.json()["detail"]

        # 2. Structured OCR text fallback works when GEMINI_API_KEY is unset
        r_fallback = client.post(
            f"/api/courses/{cse221['id']}/auto-upload-marks",
            headers=faculty_headers,
            files={"file": ("photo.png", fake_png, "image/png")},
            data={"ocr_text": "Student ID,Mid,Final,Assignment,Presentation,Quiz,Attendance\n241-35-301,25,36,4,7,14,6"}
        )
        assert r_fallback.status_code == 200, r_fallback.text
        assert r_fallback.json()["source_type"] == "image_ai_ocr"
        assert r_fallback.json()["updated_count"] == 1

    # 3. Mocked Gemini Vision API response (test extract_marks_from_image_gemini + endpoint)
    with patch.dict("os.environ", {"GEMINI_API_KEY": "test-gemini-key"}, clear=False), \
         patch("app.main.extract_marks_from_image_gemini", return_value=[{
             "student_id": "241-35-301",
             "student_name": "Tanvir Rahman",
             "email": "",
             "mid": 25.0,
             "final": 38.0,
             "assignment": 5.0,
             "presentation": 8.0,
             "quiz": 14.0,
             "attendance": 7.0,
         }]):
        r_img = client.post(
            f"/api/courses/{cse221['id']}/auto-upload-marks",
            headers=faculty_headers,
            files={"file": ("marksheet.jpg", fake_png, "image/jpeg")}
        )
        assert r_img.status_code == 200, r_img.text
        res_json = r_img.json()
        assert res_json["source_type"] == "image_ai_ocr"
        assert res_json["updated_count"] == 1
        assert res_json["updated_students"][0]["total_obtained"] == 97.0
        assert res_json["updated_students"][0]["letter_grade"] == "A+"


def test_auto_upload_template_download_and_rbac():
    faculty_headers = _login("faculty@diu.edu.bd")
    student_headers = _login("student@diu.edu.bd")
    courses = client.get("/api/courses", headers=faculty_headers).json()
    cid = courses[0]["id"]

    # Student cannot upload or download faculty template
    r_forbid = client.get(f"/api/courses/{cid}/marks/auto-upload-template?format=csv", headers=student_headers)
    assert r_forbid.status_code == 403

    r_csv = client.get(f"/api/courses/{cid}/marks/auto-upload-template?format=csv", headers=faculty_headers)
    assert r_csv.status_code == 200
    assert "Student ID" in r_csv.text

    r_xlsx = client.get(f"/api/courses/{cid}/marks/auto-upload-template?format=xlsx", headers=faculty_headers)
    assert r_xlsx.status_code == 200
    assert "spreadsheetml" in r_xlsx.headers["content-type"]


def test_admin_create_student_with_auth_and_zero_404_across_roles():
    admin_headers = _login("admin@diu.edu.bd")
    head_headers = _login("head@diu.edu.bd")

    # Admin & Dept Head get 200 (never 404) across course endpoints, tasks, and schedules
    for hdrs in (admin_headers, head_headers):
        courses = client.get("/api/courses", headers=hdrs).json()
        assert len(courses) >= 4
        se331 = next(c for c in courses if c["code"] == "SE 331")
        assert client.get(f"/api/courses/{se331['id']}/performance-warnings", headers=hdrs).status_code == 200
        assert client.get(f"/api/courses/{se331['id']}/marks/grid", headers=hdrs).status_code == 200
        assert client.get(f"/api/courses/{se331['id']}/assessment-plan", headers=hdrs).status_code == 200
        assert client.get(f"/api/courses/{se331['id']}/danger-zone-rules", headers=hdrs).status_code == 200
        assert client.get("/api/tasks", headers=hdrs).status_code == 200
        assert client.get("/api/schedules", headers=hdrs).status_code == 200

    # Admin creates a student with login + profile + SE 331 enrollment in one atomic call
    se331_id = next(c for c in client.get("/api/courses", headers=admin_headers).json() if c["code"] == "SE 331")["id"]
    create_res = client.post("/api/admin/students", headers=admin_headers, json={
        "name": "Admin Created Student",
        "email": "admin.created.stu@diu.edu.bd",
        "student_code": "241-35-777",
        "password": "Password123",
        "course_id": se331_id,
    })
    assert create_res.status_code == 201, create_res.text
    assert create_res.json()["enrolled_course_code"] == "SE 331"

    # Newly created student can log in and view Student Portal Dashboard (with 0/pending marks, no 404)
    stu_headers = _login("admin.created.stu@diu.edu.bd")
    dash_res = client.get("/api/student/dashboard", headers=stu_headers)
    assert dash_res.status_code == 200, dash_res.text
    dash = dash_res.json()
    assert dash["student_code"] == "241-35-777"
    assert any(c["course_code"] == "SE 331" for c in dash["courses"])

    # Seeded SE 331 student accounts can log in and view their risk status
    for stu_email in ("s1@diu.edu.bd", "s3@diu.edu.bd", "s5@diu.edu.bd"):
        s_hdr = _login(stu_email)
        s_dash = client.get("/api/student/dashboard", headers=s_hdr)
        assert s_dash.status_code == 200
        assert len(s_dash.json()["courses"]) >= 1


def test_tickets_approved_status_course_filter_and_counselling_approve():
    faculty_headers = _login("faculty@diu.edu.bd")
    courses = client.get("/api/courses", headers=faculty_headers).json()
    se331_id = next(c for c in courses if c["code"] == "SE 331")["id"]

    # 3 seeded tickets for SE 331 (pending, in_review, resolved)
    t_res = client.get(f"/api/requests?course_id={se331_id}", headers=faculty_headers)
    assert t_res.status_code == 200
    tickets = t_res.json()
    assert len(tickets) >= 3
    statuses = {t["status"] for t in tickets}
    assert {"pending", "in_review", "resolved"}.issubset(statuses)

    # Faculty can approve a pending ticket with remark and persist to DB
    pending_t = next(t for t in tickets if t["status"] == "pending")
    upd_t = client.patch(f"/api/requests/{pending_t['id']}", headers=faculty_headers, json={
        "status": "approved",
        "faculty_remark": "Approved for SE 331 re-evaluation."
    })
    assert upd_t.status_code == 200
    assert upd_t.json()["status"] == "approved"

    # 2 seeded booked counselling appointments; faculty can approve and complete with notes
    a_res = client.get("/api/counselling/appointments?status=booked", headers=faculty_headers)
    assert a_res.status_code == 200
    appts = a_res.json()
    assert len(appts) >= 2

    appt_id = appts[0]["id"]
    app_approve = client.patch(f"/api/counselling/appointments/{appt_id}", headers=faculty_headers, json={
        "status": "approved"
    })
    assert app_approve.status_code == 200
    assert app_approve.json()["status"] == "approved"

    app_done = client.patch(f"/api/counselling/appointments/{appt_id}", headers=faculty_headers, json={
        "status": "completed",
        "meeting_notes": "Reviewed SE 331 study plan."
    })
    assert app_done.status_code == 200
    assert app_done.json()["status"] == "completed"
    assert app_done.json()["meeting_notes"] == "Reviewed SE 331 study plan."


def test_counselling_slots_and_approved_appointments_autosync_to_schedules():
    faculty_headers = _login("faculty@diu.edu.bd")

    # 1. Create a new recurring counselling slot -> immediately appears in /api/schedules
    slot_res = client.post("/api/counselling/slots", headers=faculty_headers, json={
        "day_of_week": "Thursday",
        "start_time": "03:00 PM",
        "end_time": "04:00 PM",
        "room_or_link": "Room 501, AB-4",
        "is_active": True
    })
    assert slot_res.status_code == 201
    slot_id = slot_res.json()["id"]

    sched_res = client.get("/api/schedules?day_of_week=Thursday", headers=faculty_headers)
    assert sched_res.status_code == 200
    schedules = sched_res.json()
    assert any(s["is_synced_counselling"] is True and s["sync_source"] == "counselling_slot" and s["room"] == "Room 501, AB-4" for s in schedules)

    # 2. Approve a booked appointment -> confirmed booking also appears in /api/schedules
    appts = client.get("/api/counselling/appointments?status=booked", headers=faculty_headers).json()
    assert len(appts) >= 1
    appt_id = appts[0]["id"]
    upd = client.patch(f"/api/counselling/appointments/{appt_id}", headers=faculty_headers, json={"status": "approved"})
    assert upd.status_code == 200

    all_scheds = client.get("/api/schedules", headers=faculty_headers).json()
    assert any(s["is_synced_counselling"] is True and s["sync_source"] == "counselling_appointment" for s in all_scheds)

    # Clean up created slot
    assert client.delete(f"/api/counselling/slots/{slot_id}", headers=faculty_headers).status_code == 200


def test_notice_to_task_extractor_and_interactive_smart_suggest():
    faculty_headers = _login("faculty@diu.edu.bd")

    # 1. Notice/Email-to-Task deterministic extraction (offline-safe without GEMINI_API_KEY)
    with patch.dict("os.environ", {"GEMINI_API_KEY": "", "OPENAI_API_KEY": ""}, clear=False):
        ext_res = client.post("/api/tasks/extract-from-notice", headers=faculty_headers, json={
            "text": "Urgent: Submit SE 331 Midterm evaluation sheets to Exam Office by 2026-12-20."
        })
        assert ext_res.status_code == 200, ext_res.text
        ext_data = ext_res.json()
        assert ext_data["source"] == "deterministic"
        assert len(ext_data["tasks"]) >= 1
        t0 = ext_data["tasks"][0]
        assert t0["course_code"] == "SE 331"
        assert t0["priority"] == "urgent"
        assert t0["due_date"] == "2026-12-20"

        # Save extracted preview to To Do
        save_res = client.post("/api/tasks", headers=faculty_headers, json={
            "title": t0["title"],
            "course_id": t0["course_id"],
            "priority": t0["priority"],
            "due_date": t0["due_date"],
            "status": "todo"
        })
        assert save_res.status_code == 201
        assert save_res.json()["status"] == "todo"

    # 2. Interactive Smart Auto-Suggest preview pulls Critical, Warning, Pending Tickets, Booked Counselling
    prev_res = client.get("/api/tasks/auto-suggest/preview", headers=faculty_headers)
    assert prev_res.status_code == 200, prev_res.text
    suggestions = prev_res.json()["suggestions"]
    cats = {s["category"] for s in suggestions}
    assert "CRITICAL STUDENTS" in cats
    assert "WARNING STUDENTS" in cats
    assert "PENDING TICKETS" in cats
    assert "BOOKED COUNSELLING" in cats

    # Accept one suggestion -> saves to To Do and deduplicates on next preview
    first_sug = suggestions[0]
    acc_res = client.post("/api/tasks", headers=faculty_headers, json={
        "title": first_sug["title"],
        "course_id": first_sug["course_id"],
        "priority": first_sug["priority"],
        "due_date": first_sug["due_date"],
        "description": first_sug["description"],
        "status": "todo"
    })
    assert acc_res.status_code == 201

    prev_after = client.get("/api/tasks/auto-suggest/preview", headers=faculty_headers).json()["suggestions"]
    assert all(s["suggestion_key"] != first_sug["suggestion_key"] for s in prev_after)
