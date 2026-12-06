import io
import csv
import openpyxl
import pytest
from fastapi.testclient import TestClient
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
# 1. ASSESSMENT ITEMS TESTS
# ============================================================================

def test_assessment_items_crud_and_plan_total():
    """Verify listing, adding, updating, deleting assessment items and 100-mark validation."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id, code="SE 331").first()
    fac_id, fac_email, fac_role, course_id = faculty.id, faculty.email, faculty.role, course.id
    db.close()

    headers = get_auth_header(fac_id, fac_email, fac_role)

    # 1. Fetch seeded items
    r = client.get(f"/api/courses/{course_id}/assessment-items", headers=headers)
    assert r.status_code == 200
    data = r.json()
    assert data["course_id"] == course_id
    assert len(data["items"]) >= 5
    assert "total_max_marks" in data
    assert "is_plan_100" in data

    # 2. Add a new item: Quiz 3
    r_create = client.post(f"/api/courses/{course_id}/assessment-items", json={
        "name": "Quiz 3",
        "category": "quiz",
        "max_marks": 10.0,
        "due_date": "2026-12-01"
    }, headers=headers)
    assert r_create.status_code == 201
    item_id = r_create.json()["id"]
    assert r_create.json()["name"] == "Quiz 3"

    # 3. Duplicate item rejection
    r_dup = client.post(f"/api/courses/{course_id}/assessment-items", json={
        "name": "Quiz 3",
        "category": "quiz",
        "max_marks": 10.0
    }, headers=headers)
    assert r_dup.status_code == 400
    assert "already exists" in r_dup.json()["detail"].lower()

    # 4. Rename and update item
    r_update = client.put(f"/api/courses/{course_id}/assessment-items/{item_id}", json={
        "name": "Quiz 3 (Surprise)",
        "max_marks": 15.0
    }, headers=headers)
    assert r_update.status_code == 200
    assert r_update.json()["name"] == "Quiz 3 (Surprise)"
    assert r_update.json()["max_marks"] == 15.0

    # 5. Delete item
    r_del = client.delete(f"/api/courses/{course_id}/assessment-items/{item_id}", headers=headers)
    assert r_del.status_code == 200
    assert "deleted" in r_del.json()["message"].lower()

    # 6. Verify item is gone
    r_get_after = client.get(f"/api/courses/{course_id}/assessment-items", headers=headers)
    item_names = [it["name"] for it in r_get_after.json()["items"]]
    assert "Quiz 3 (Surprise)" not in item_names

# ============================================================================
# 2. EXCEL & CSV UPLOAD PREVIEW TESTS
# ============================================================================

def test_upload_preview_csv_and_xlsx_in_memory():
    """Verify dry-run upload preview with valid/invalid rows, file size limit, and supported formats."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id, code="SE 331").first()
    fac_id, fac_email, fac_role, course_id = faculty.id, faculty.email, faculty.role, course.id
    db.close()

    headers = get_auth_header(fac_id, fac_email, fac_role)

    # 1. Valid CSV Preview
    csv_content = (
        "student_code,Quiz 1,Quiz 2,Midterm\n"
        "241-35-101,9.0,4.5,24.0\n"
        "241-35-102,8.0,4.0,25.0\n"
        "999-99-999,5.0,5.0,15.0\n"  # Unenrolled student
    )
    files = {"file": ("marks_upload.csv", io.BytesIO(csv_content.encode("utf-8")), "text/csv")}
    r_csv = client.post(f"/api/courses/{course_id}/marks/upload-preview", files=files, headers=headers)
    assert r_csv.status_code == 200
    csv_data = r_csv.json()
    assert csv_data["total_rows"] == 3
    assert csv_data["valid_rows"] == 2
    assert csv_data["error_rows"] == 1
    assert csv_data["unmatched_students"] == 1
    assert csv_data["rows"][2]["is_valid"] is False
    assert any("not enrolled" in err.lower() for err in csv_data["rows"][2]["errors"])

    # 2. Valid XLSX Preview
    wb = openpyxl.Workbook()
    ws = wb.active
    ws.append(["student_code", "Quiz 1", "Midterm"])
    ws.append(["241-35-101", 9.5, 24.0])
    ws.append(["241-35-102", -2.0, 24.0])  # Negative mark error
    excel_buf = io.BytesIO()
    wb.save(excel_buf)
    excel_buf.seek(0)

    files_xlsx = {"file": ("marks.xlsx", excel_buf, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")}
    r_xlsx = client.post(f"/api/courses/{course_id}/marks/upload-preview", files=files_xlsx, headers=headers)
    assert r_xlsx.status_code == 200
    xlsx_data = r_xlsx.json()
    assert xlsx_data["total_rows"] == 2
    assert xlsx_data["valid_rows"] == 1
    assert xlsx_data["error_rows"] == 1
    assert any("negative" in err.lower() for err in xlsx_data["rows"][1]["errors"])

    # 3. Reject unsupported file format (.txt)
    files_bad = {"file": ("marks.txt", io.BytesIO(b"some,data"), "text/plain")}
    r_bad = client.post(f"/api/courses/{course_id}/marks/upload-preview", files=files_bad, headers=headers)
    assert r_bad.status_code == 400
    assert "only .xlsx and .csv" in r_bad.json()["detail"].lower()

    # 4. Enforce 2 MB limit
    oversized = io.BytesIO(b"0" * (2 * 1024 * 1024 + 100))
    files_large = {"file": ("huge.csv", oversized, "text/csv")}
    r_large = client.post(f"/api/courses/{course_id}/marks/upload-preview", files=files_large, headers=headers)
    assert r_large.status_code == 413
    assert "exceeds" in r_large.json()["detail"].lower()

# ============================================================================
# 3. MARKS HISTORY TESTS
# ============================================================================

def test_marks_history_recording():
    """Verify marks changes write immutable history records with old and new values."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id, code="SE 331").first()
    fac_id, fac_email, fac_role, course_id = faculty.id, faculty.email, faculty.role, course.id
    db.close()

    headers = get_auth_header(fac_id, fac_email, fac_role)

    # Bulk update a mark
    payload = [{
        "student_code": "241-35-101",
        "category": "quiz",
        "assessment": "Quiz 1",
        "obtained": 9.5,
        "total": 10.0
    }]
    r_bulk = client.post(f"/api/courses/{course_id}/marks/bulk", json=payload, headers=headers)
    assert r_bulk.status_code == 200

    # Query history
    r_hist = client.get(f"/api/courses/{course_id}/marks/history?student_code=241-35-101&assessment=Quiz 1", headers=headers)
    assert r_hist.status_code == 200
    histories = r_hist.json()
    assert len(histories) >= 1
    latest = histories[0]
    assert latest["student_code"] == "241-35-101"
    assert latest["assessment"] == "Quiz 1"
    assert latest["new_value"] == 9.5
    assert latest["source"] == "grid"

# ============================================================================
# 4. COURSE LOCK & DEPT HEAD APPROVAL WORKFLOW TESTS
# ============================================================================

def test_marks_lock_and_approval_workflow():
    """Verify locking marks blocks direct edits, routes changes to approval, and executes Dept Head decisions."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    dept_head = db.query(m.User).filter_by(email="head@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id, code="SE 331").first()

    fac_id, fac_email, fac_role = faculty.id, faculty.email, faculty.role
    head_id, head_email, head_role = dept_head.id, dept_head.email, dept_head.role
    course_id = course.id
    db.close()

    fac_headers = get_auth_header(fac_id, fac_email, fac_role)
    head_headers = get_auth_header(head_id, head_email, head_role)

    # 1. Lock course marks
    r_lock = client.post(f"/api/courses/{course_id}/marks/lock", headers=fac_headers)
    assert r_lock.status_code == 200
    assert r_lock.json()["is_marks_locked"] is True

    # 2. Direct bulk edits blocked on locked course
    r_blocked = client.post(f"/api/courses/{course_id}/marks/bulk", json=[{
        "student_code": "241-35-101",
        "category": "quiz",
        "assessment": "Quiz 1",
        "obtained": 10.0,
        "total": 10.0
    }], headers=fac_headers)
    assert r_blocked.status_code == 403
    assert "locked" in r_blocked.json()["detail"].lower()

    # 3. Submit mark change request as faculty
    r_req = client.post(f"/api/courses/{course_id}/marks/change-requests", json={
        "student_code": "241-35-101",
        "category": "quiz",
        "assessment": "Quiz 1",
        "new_value": 10.0,
        "reason": "Recalculated after reviewing script dispute."
    }, headers=fac_headers)
    assert r_req.status_code == 201
    req_id = r_req.json()["id"]
    assert r_req.json()["status"] == "pending"
    assert r_req.json()["new_value"] == 10.0

    # 4. Verify Dept Head received notification
    r_notifs = client.get("/api/notifications", headers=head_headers)
    assert r_notifs.status_code == 200
    notif_titles = [n["title"] for n in r_notifs.json()]
    assert "Mark Change Request" in notif_titles

    # 5. Dept Head approves request
    r_app = client.patch(f"/api/marks/change-requests/{req_id}/approve", json={
        "review_reason": "Verified and approved."
    }, headers=head_headers)
    assert r_app.status_code == 200
    assert r_app.json()["status"] == "approved"

    # Verify mark updated in database
    db2 = SessionLocal()
    st = db2.query(m.Student).filter_by(student_code="241-35-101").first()
    updated_mark = db2.query(m.Mark).filter_by(student_id=st.id, course_id=course_id, assessment="Quiz 1").first()
    assert updated_mark.obtained == 10.0

    # Verify history recorded with source="approval"
    hist = db2.query(m.MarksHistory).filter_by(student_id=st.id, course_id=course_id, assessment="Quiz 1").order_by(m.MarksHistory.id.desc()).first()
    assert hist.source == "approval"
    assert hist.new_value == 10.0
    db2.close()

    # 6. Test Rejection flow: Create a second request to test rejection
    r_req2 = client.post(f"/api/courses/{course_id}/marks/change-requests", json={
        "student_code": "241-35-102",
        "category": "quiz",
        "assessment": "Quiz 1",
        "new_value": 10.0,
        "reason": "Requesting bonus mark without justification."
    }, headers=fac_headers)
    assert r_req2.status_code == 201
    req2_id = r_req2.json()["id"]

    # Rejection requires reason (empty reason -> 422)
    r_rej_empty = client.patch(f"/api/marks/change-requests/{req2_id}/reject", json={
        "review_reason": "   "
    }, headers=head_headers)
    assert r_rej_empty.status_code == 422

    # Rejection with reason -> 200
    r_rej = client.patch(f"/api/marks/change-requests/{req2_id}/reject", json={
        "review_reason": "Policy does not permit unjustified bonus marks."
    }, headers=head_headers)
    assert r_rej.status_code == 200
    assert r_rej.json()["status"] == "rejected"

    # Unlock marks
    r_unlock = client.post(f"/api/courses/{course_id}/marks/unlock", headers=fac_headers)
    assert r_unlock.status_code == 200
    assert r_unlock.json()["is_marks_locked"] is False

# ============================================================================
# 5. EXPORT AND ISOLATION TESTS
# ============================================================================

def test_export_marks_csv_and_xlsx_and_rbac():
    """Verify exporting course marks to CSV and Excel (openpyxl readable) and RBAC 404 for unowned courses."""
    db = SessionLocal()
    faculty1 = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    faculty2 = db.query(m.User).filter_by(email="sadia.faculty@diu.edu.bd").first()
    course1 = db.query(m.Course).filter_by(faculty_id=faculty1.id, code="SE 331").first()

    fac1_id, fac1_email, fac1_role = faculty1.id, faculty1.email, faculty1.role
    fac2_id, fac2_email, fac2_role = faculty2.id, faculty2.email, faculty2.role
    course1_id = course1.id
    db.close()

    fac1_headers = get_auth_header(fac1_id, fac1_email, fac1_role)
    fac2_headers = get_auth_header(fac2_id, fac2_email, fac2_role)

    # 1. Export CSV
    r_csv = client.get(f"/api/courses/{course1_id}/marks/export?format=csv", headers=fac1_headers)
    assert r_csv.status_code == 200
    assert "text/csv" in r_csv.headers["content-type"]
    csv_text = r_csv.text
    assert "Student ID" in csv_text
    assert "241-35-101" in csv_text

    # 2. Export XLSX and verify it opens with openpyxl
    r_xlsx = client.get(f"/api/courses/{course1_id}/marks/export?format=xlsx", headers=fac1_headers)
    assert r_xlsx.status_code == 200
    assert "openxmlformats" in r_xlsx.headers["content-type"]
    wb = openpyxl.load_workbook(io.BytesIO(r_xlsx.content))
    ws = wb.active
    rows = list(ws.iter_rows(values_only=True))
    assert len(rows) > 1
    assert "Student ID" in rows[0]

    # 3. RBAC isolation: Faculty 2 cannot export Faculty 1's course -> 404
    r_iso = client.get(f"/api/courses/{course1_id}/marks/export?format=csv", headers=fac2_headers)
    assert r_iso.status_code == 404
    assert "not found" in r_iso.json()["detail"].lower()
