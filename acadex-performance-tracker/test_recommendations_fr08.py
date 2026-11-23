import io
import pytest
import datetime
from fastapi.testclient import TestClient
from sqlalchemy.orm import Session
from app.main import app
from app.database import SessionLocal
import app.models as m
from app.auth import create_access_token, hash_password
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
# FR-08: RECOMMENDATION LETTERS & VERIFICATION TEST SUITE
# ============================================================================

def test_student_request_recommendation_and_notification():
    """Verify student can request a recommendation letter, notifying faculty and recording audit trail."""
    db = SessionLocal()
    student = db.query(m.User).filter_by(role="student").first()
    faculty = db.query(m.User).filter_by(role="faculty", email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    db.close()

    headers_student = get_auth_header(student.id, student.email, student.role)

    payload = {
        "faculty_id": faculty.id,
        "course_id": course.id,
        "purpose": "graduate_admission",
        "target_institution": "Carnegie Mellon University",
        "student_achievements": "Lead author on distributed systems paper, Dean's List 2025"
    }

    resp = client.post("/api/recommendations/request", json=payload, headers=headers_student)
    assert resp.status_code == 201
    data = resp.json()
    assert data["status"] == "requested"
    assert data["target_institution"] == "Carnegie Mellon University"
    assert data["purpose"] == "graduate_admission"
    assert data["verification_code"].startswith("REC-DIU-")
    assert data["student_name"] == student.name
    assert data["faculty_name"] == faculty.name

    # Verify notification dispatched to faculty
    db2 = SessionLocal()
    notif = db2.query(m.Notification).filter_by(user_id=faculty.id, title="New Recommendation Letter Request").first()
    assert notif is not None
    assert student.name in notif.message
    assert "Carnegie Mellon University" in notif.message

    # Verify audit log
    audit = db2.query(m.AuditLog).filter_by(action="CREATE_RECOMMENDATION_REQUEST", user_id=student.id).first()
    assert audit is not None
    db2.close()


def test_faculty_generate_ai_draft_with_academic_records():
    """Verify faculty can draft a letter using AI synthesis pulling real course marks."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(role="faculty", email="faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    rec_requested = db.query(m.RecommendationLetter).filter_by(status="requested", faculty_id=faculty.id).first()
    db.close()

    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)

    # Trigger draft generation on existing request
    resp = client.post(f"/api/recommendations/{rec_requested.id}/draft", headers=headers_faculty)
    assert resp.status_code == 200
    data = resp.json()
    assert data["status"] == "draft"
    assert data["letter_content"] is not None
    assert "DAFFODIL INTERNATIONAL UNIVERSITY" in data["letter_content"]
    assert "OFFICIAL LETTER OF RECOMMENDATION" in data["letter_content"]
    assert data["verification_code"] in data["letter_content"]
    assert student.name in data["letter_content"]

    # Also test POST /api/recommendations/generate with recommendation_id
    resp_gen = client.post("/api/recommendations/generate", json={"recommendation_id": rec_requested.id}, headers=headers_faculty)
    assert resp_gen.status_code == 200
    assert resp_gen.json()["status"] == "draft"


def test_faculty_direct_recommendation_creation():
    """Verify faculty can directly initiate and draft a recommendation for any student."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(role="faculty", email="faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    db.close()

    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)

    payload = {
        "student_id": student.id,
        "course_id": course.id,
        "purpose": "internship",
        "target_institution": "Google Brain / DeepMind",
        "student_achievements": "Top 1% Kaggle competitor, 4.0 GPA in Systems Engineering"
    }

    resp = client.post("/api/recommendations/direct", json=payload, headers=headers_faculty)
    assert resp.status_code == 201
    data = resp.json()
    assert data["status"] == "draft"
    assert data["target_institution"] == "Google Brain / DeepMind"
    assert data["letter_content"] is not None
    assert student.name in data["letter_content"]
    assert data["verification_code"].startswith("REC-DIU-")


def test_faculty_edit_and_finalize_recommendation():
    """Verify faculty can edit letter content, remarks, and finalize with verification code lock."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(role="faculty", email="faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    rec_requested = db.query(m.RecommendationLetter).filter_by(status="requested", faculty_id=faculty.id).first()
    db.close()

    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)

    # 1. Edit letter content and faculty remarks
    custom_content = (
        "# DAFFODIL INTERNATIONAL UNIVERSITY\n"
        "Official Recommendation for Tanvir Rahman.\n\n"
        "Tanvir has demonstrated exceptional analytical capability and leadership in SE 331."
    )
    edit_payload = {
        "letter_content": custom_content,
        "faculty_remarks": "Reviewed and tailored for Stanford University admissions committee.",
        "status": "draft"
    }
    resp_patch = client.patch(f"/api/recommendations/{rec_requested.id}", json=edit_payload, headers=headers_faculty)
    assert resp_patch.status_code == 200
    data_patch = resp_patch.json()
    assert data_patch["faculty_remarks"] == edit_payload["faculty_remarks"]
    assert data_patch["status"] == "draft"

    # 2. Finalize letter
    resp_final = client.post(f"/api/recommendations/{rec_requested.id}/finalize", headers=headers_faculty)
    assert resp_final.status_code == 200
    data_final = resp_final.json()
    assert data_final["status"] == "finalized"
    assert data_final["finalized_at"] is not None
    assert data_final["verification_code"] is not None

    # Check notification sent to student
    db2 = SessionLocal()
    notif = db2.query(m.Notification).filter_by(user_id=student.id, title="Recommendation Letter Finalized").order_by(m.Notification.id.desc()).first()
    assert notif is not None
    assert data_final["verification_code"] in notif.message

    # Check audit log
    audit = db2.query(m.AuditLog).filter_by(action="FINALIZE_RECOMMENDATION", entity_id=str(rec_requested.id)).first()
    assert audit is not None
    db2.close()


def test_public_verification_endpoint():
    """Verify public unauthenticated endpoint validates genuine codes (200) vs invalid/unfinalized (404)."""
    # 1. Known seeded finalized letter (REC-DIU-20268801)
    resp = client.get("/api/recommendations/verify/REC-DIU-20268801")
    assert resp.status_code == 200
    data = resp.json()
    assert data["valid"] is True
    assert data["verification_code"] == "REC-DIU-20268801"
    assert data["student_name"] == "Tanvir Rahman"
    assert data["faculty_name"] == "Dr. Kamrul Hasan"
    assert data["target_institution"] == "DAAD German Academic Exchange Service"
    assert data["purpose"] == "scholarship"
    assert data["status"] == "finalized"
    assert "marks" not in data  # Ensure private continuous marks are not leaked

    # 2. Non-existent verification code -> 404
    resp_fake = client.get("/api/recommendations/verify/REC-DIU-FAKE9999")
    assert resp_fake.status_code == 404
    assert "Invalid or unverified" in resp_fake.json()["detail"]

    # 3. Seeded unfinalized letter (REC-DIU-20268800 is 'requested') -> 404
    resp_unfinal = client.get("/api/recommendations/verify/REC-DIU-20268800")
    assert resp_unfinal.status_code == 404


def test_recommendation_export_pdf_and_txt():
    """Verify clean streaming export for finalized letters in PDF and TXT formats."""
    db = SessionLocal()
    rec_finalized = db.query(m.RecommendationLetter).filter_by(status="finalized").first()
    student = db.query(m.User).filter_by(id=rec_finalized.student_id).first()
    faculty = db.query(m.User).filter_by(id=rec_finalized.faculty_id).first()
    rec_requested = db.query(m.RecommendationLetter).filter_by(status="requested").first()
    db.close()

    headers_student = get_auth_header(student.id, student.email, student.role)
    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)

    # 1. Export as TXT
    resp_txt = client.get(f"/api/recommendations/{rec_finalized.id}/export?format=txt", headers=headers_student)
    assert resp_txt.status_code == 200
    assert "text/plain" in resp_txt.headers["content-type"]
    assert "DAFFODIL INTERNATIONAL UNIVERSITY" in resp_txt.text
    assert rec_finalized.verification_code in resp_txt.text

    # 2. Export as PDF
    resp_pdf = client.get(f"/api/recommendations/{rec_finalized.id}/export?format=pdf", headers=headers_faculty)
    assert resp_pdf.status_code == 200
    assert "application/pdf" in resp_pdf.headers["content-type"]
    assert resp_pdf.content.startswith(b"%PDF-")  # Valid binary PDF header
    assert len(resp_pdf.content) > 1000

    # 3. Attempting to export an unfinalized letter -> 400 Bad Request
    resp_bad = client.get(f"/api/recommendations/{rec_requested.id}/export?format=pdf", headers=headers_faculty)
    assert resp_bad.status_code == 400
    assert "Only finalized" in resp_bad.json()["detail"]


def test_recommendation_cross_faculty_and_student_isolation():
    """Verify strict cross-faculty and student RBAC isolation (HTTP 403)."""
    db = SessionLocal()
    faculty1 = db.query(m.User).filter_by(role="faculty", email="faculty@diu.edu.bd").first()
    faculty2 = db.query(m.User).filter_by(role="faculty", email="sadia.faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    rec = db.query(m.RecommendationLetter).filter_by(faculty_id=faculty1.id).first()

    rec_id = rec.id
    f2_id = faculty2.id
    f2_email = faculty2.email
    f2_role = faculty2.role

    # Create another student
    other_student = m.User(
        name="Other Student",
        email="other.student@diu.edu.bd",
        hashed_password=hash_password("Password123"),
        role="student"
    )
    db.add(other_student)
    db.commit()
    db.refresh(other_student)
    other_student_id = other_student.id
    db.close()

    headers_faculty2 = get_auth_header(f2_id, f2_email, f2_role)
    headers_other_student = get_auth_header(other_student_id, "other.student@diu.edu.bd", "student")

    # Faculty 2 cannot draft or finalize Faculty 1's recommendation
    resp_draft = client.post(f"/api/recommendations/{rec_id}/draft", headers=headers_faculty2)
    assert resp_draft.status_code == 403

    resp_patch = client.patch(f"/api/recommendations/{rec_id}", json={"letter_content": "hacked"}, headers=headers_faculty2)
    assert resp_patch.status_code == 403

    resp_finalize = client.post(f"/api/recommendations/{rec_id}/finalize", headers=headers_faculty2)
    assert resp_finalize.status_code == 403

    # Other student cannot view or export this recommendation
    resp_view = client.get(f"/api/recommendations/{rec_id}", headers=headers_other_student)
    assert resp_view.status_code == 403

    resp_exp = client.get(f"/api/recommendations/{rec_id}/export?format=txt", headers=headers_other_student)
    assert resp_exp.status_code == 403


def test_faculty_reject_recommendation():
    """Verify faculty can reject a recommendation request and notify the student."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(role="faculty", email="faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(role="student").first()
    rec_requested = db.query(m.RecommendationLetter).filter_by(status="requested", faculty_id=faculty.id).first()
    db.close()

    headers_faculty = get_auth_header(faculty.id, faculty.email, faculty.role)

    reject_payload = {
        "status": "rejected",
        "faculty_remarks": "I cannot write this recommendation because you have not completed enough credits under my instruction."
    }

    resp = client.patch(f"/api/recommendations/{rec_requested.id}", json=reject_payload, headers=headers_faculty)
    assert resp.status_code == 200
    assert resp.json()["status"] == "rejected"
    assert resp.json()["faculty_remarks"] == reject_payload["faculty_remarks"]

    # Verify student notification
    db2 = SessionLocal()
    notif = db2.query(m.Notification).filter_by(user_id=student.id, title="Recommendation Request Declined").first()
    assert notif is not None
    assert faculty.name in notif.message
    db2.close()


def test_recommendation_list_role_scoping():
    """Verify GET /api/recommendations properly scopes results by role."""
    db = SessionLocal()
    faculty1 = db.query(m.User).filter_by(role="faculty", email="faculty@diu.edu.bd").first()
    faculty2 = db.query(m.User).filter_by(role="faculty", email="sadia.faculty@diu.edu.bd").first()
    head = db.query(m.User).filter_by(role="dept_head").first()
    student = db.query(m.User).filter_by(role="student").first()
    db.close()

    headers_faculty1 = get_auth_header(faculty1.id, faculty1.email, faculty1.role)
    headers_faculty2 = get_auth_header(faculty2.id, faculty2.email, faculty2.role)
    headers_head = get_auth_header(head.id, head.email, head.role)
    headers_student = get_auth_header(student.id, student.email, student.role)

    # Faculty 1 sees their recommendations (at least 2 from seed)
    r1 = client.get("/api/recommendations", headers=headers_faculty1)
    assert r1.status_code == 200
    assert len(r1.json()) >= 2
    for item in r1.json():
        assert item["faculty_id"] == faculty1.id

    # Faculty 2 has 0 assigned in seed
    r2 = client.get("/api/recommendations", headers=headers_faculty2)
    assert r2.status_code == 200
    assert len(r2.json()) == 0

    # Dept Head sees all recommendations
    r_head = client.get("/api/recommendations", headers=headers_head)
    assert r_head.status_code == 200
    assert len(r_head.json()) >= 2

    # Student sees their own recommendations
    r_st = client.get("/api/recommendations", headers=headers_student)
    assert r_st.status_code == 200
    assert len(r_st.json()) >= 2
    for item in r_st.json():
        assert item["student_id"] == student.id
