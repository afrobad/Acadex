import pytest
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
# 1. CONTEXT-AWARE AI CHAT ASSISTANT TESTS
# ============================================================================

def test_ai_chat_with_course_context_and_persistence():
    """Verify chat session creation, live course metrics injection, and message persistence."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    db.close()

    headers = get_auth_header(faculty.id, faculty.email, faculty.role)

    # 1. Ask context-aware question regarding students in danger zone
    payload = {
        "message": "Which students are currently at risk or in critical danger zone for this course?",
        "course_id": course.id
    }
    resp = client.post("/api/ai/chat", json=payload, headers=headers)
    assert resp.status_code == 200
    data = resp.json()
    assert "session_id" in data
    session_id = data["session_id"]
    assert data["user_message"]["content"] == payload["message"]
    assert data["user_message"]["role"] == "user"
    assert data["assistant_message"]["role"] == "assistant"
    # Verify deterministic response cites live course metrics
    asst_text = data["assistant_message"]["content"]
    assert course.code in asst_text
    assert "Danger Zone" in asst_text or "Critical" in asst_text

    # 2. Send follow-up in the same session
    followup_payload = {
        "message": "Can you suggest assessment and rubric strategies to help them recover?",
        "session_id": session_id,
        "course_id": course.id
    }
    followup_resp = client.post("/api/ai/chat", json=followup_payload, headers=headers)
    assert followup_resp.status_code == 200
    followup_data = followup_resp.json()
    assert followup_data["session_id"] == session_id
    assert "Assessment" in followup_data["assistant_message"]["content"] or "Rubric" in followup_data["assistant_message"]["content"]

    # 3. Retrieve message history for this session
    msg_resp = client.get(f"/api/ai/sessions/{session_id}/messages", headers=headers)
    assert msg_resp.status_code == 200
    messages = msg_resp.json()
    assert len(messages) == 4  # 2 user turns + 2 assistant turns
    assert messages[0]["role"] == "user"
    assert messages[1]["role"] == "assistant"
    assert messages[2]["role"] == "user"
    assert messages[3]["role"] == "assistant"


def test_ai_chat_general_without_course():
    """Verify chat works without course_id for general faculty pedagogy inquiries."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    db.close()

    headers = get_auth_header(faculty.id, faculty.email, faculty.role)

    payload = {
        "message": "How should I structure my weekly class routine and office hours?"
    }
    resp = client.post("/api/ai/chat", json=payload, headers=headers)
    assert resp.status_code == 200
    data = resp.json()
    assert data["session_id"] is not None
    assert "Faculty Routine" in data["assistant_message"]["content"] or "Acadex" in data["assistant_message"]["content"]


def test_ai_session_listing_and_deletion():
    """Verify listing sessions with message_count and deleting a session."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    db.close()

    headers = get_auth_header(faculty.id, faculty.email, faculty.role)

    # Create two chat turns in a new session
    resp1 = client.post("/api/ai/chat", json={"message": "First inquiry on course syllabus"}, headers=headers)
    session_id = resp1.json()["session_id"]

    # List sessions
    list_resp = client.get("/api/ai/sessions", headers=headers)
    assert list_resp.status_code == 200
    sessions = list_resp.json()
    matched = next((s for s in sessions if s["id"] == session_id), None)
    assert matched is not None
    assert matched["message_count"] >= 2

    # Delete session
    del_resp = client.delete(f"/api/ai/sessions/{session_id}", headers=headers)
    assert del_resp.status_code == 200
    assert del_resp.json()["id"] == session_id

    # Verify session messages are also gone (cascade)
    verify_resp = client.get(f"/api/ai/sessions/{session_id}/messages", headers=headers)
    assert verify_resp.status_code == 404


# ============================================================================
# 2. ACADEMIC TEMPLATE GENERATOR TESTS
# ============================================================================

def test_template_generation_all_supported_types():
    """Verify template generation across notice, warning_email, rubric, syllabus, and exam_guideline."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    db.close()

    headers = get_auth_header(faculty.id, faculty.email, faculty.role)

    # 1. Notice Template
    notice_resp = client.post(
        "/api/ai/templates/generate",
        json={
            "template_type": "notice",
            "course_id": course.id,
            "topic_or_context": "Upcoming Lab Quiz 2 Rescheduling",
            "tone": "formal"
        },
        headers=headers
    )
    assert notice_resp.status_code == 201
    notice_data = notice_resp.json()
    assert notice_data["template_type"] == "notice"
    assert "Notice" in notice_data["title"]
    assert course.code in notice_data["content"]
    assert "Lab Quiz 2" in notice_data["content"]

    # 2. Warning Email Template (Firm Tone)
    warn_resp = client.post(
        "/api/ai/templates/generate",
        json={
            "template_type": "warning_email",
            "course_id": course.id,
            "topic_or_context": "Repeated Quiz Absence and Danger Zone Warning",
            "tone": "firm"
        },
        headers=headers
    )
    assert warn_resp.status_code == 201
    warn_data = warn_resp.json()
    assert warn_data["template_type"] == "warning_email"
    assert "Warning" in warn_data["title"] or "Urgent" in warn_data["title"]
    assert "Mandatory Action Required" in warn_data["content"]
    assert "counselling" in warn_data["content"].lower()

    # 3. Rubric Template
    rubric_resp = client.post(
        "/api/ai/templates/generate",
        json={
            "template_type": "rubric",
            "course_id": course.id,
            "topic_or_context": "Midterm Project Presentation",
            "tone": "formal"
        },
        headers=headers
    )
    assert rubric_resp.status_code == 201
    rubric_data = rubric_resp.json()
    assert rubric_data["template_type"] == "rubric"
    assert "Rubric" in rubric_data["title"]
    assert "| Criterion | Weight |" in rubric_data["content"]

    # 4. Syllabus Template
    syl_resp = client.post(
        "/api/ai/templates/generate",
        json={
            "template_type": "syllabus",
            "course_id": course.id,
            "topic_or_context": "Relational Algebra and Transaction Processing",
            "tone": "formal"
        },
        headers=headers
    )
    assert syl_resp.status_code == 201
    syl_data = syl_resp.json()
    assert "Syllabus" in syl_data["title"]
    assert "Course Learning Outcomes" in syl_data["content"]
    assert "Assessment & Grading Scheme" in syl_data["content"]

    # 5. Exam Guideline Template
    exam_resp = client.post(
        "/api/ai/templates/generate",
        json={
            "template_type": "exam_guideline",
            "course_id": course.id,
            "topic_or_context": "Final-Term Comprehensive Examination",
            "tone": "formal"
        },
        headers=headers
    )
    assert exam_resp.status_code == 201
    exam_data = exam_resp.json()
    assert "Exam Guidelines" in exam_data["title"]
    assert "Prohibited Materials" in exam_data["content"]


def test_template_listing_filtering_and_deletion():
    """Verify GET /api/ai/templates filtering and DELETE /api/ai/templates/{id}."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    db.close()

    headers = get_auth_header(faculty.id, faculty.email, faculty.role)

    # Generate template
    gen_resp = client.post(
        "/api/ai/templates/generate",
        json={
            "template_type": "notice",
            "course_id": course.id,
            "topic_or_context": "Special Makeup Session",
            "tone": "formal"
        },
        headers=headers
    )
    tpl_id = gen_resp.json()["id"]

    # List all
    all_resp = client.get("/api/ai/templates", headers=headers)
    assert all_resp.status_code == 200
    assert any(t["id"] == tpl_id for t in all_resp.json())

    # Filter by template_type
    filtered_resp = client.get("/api/ai/templates?template_type=notice", headers=headers)
    assert filtered_resp.status_code == 200
    assert all(t["template_type"] == "notice" for t in filtered_resp.json())

    # Delete template
    del_resp = client.delete(f"/api/ai/templates/{tpl_id}", headers=headers)
    assert del_resp.status_code == 200
    assert del_resp.json()["id"] == tpl_id

    # Verify deleted
    verify_resp = client.get("/api/ai/templates", headers=headers)
    assert not any(t["id"] == tpl_id for t in verify_resp.json())


# ============================================================================
# 3. RBAC & CROSS-FACULTY ISOLATION TESTS
# ============================================================================

def test_cross_faculty_rbac_isolation():
    """Verify that Faculty B cannot access Faculty A's chat sessions, messages, courses, or templates."""
    db = SessionLocal()
    faculty_a = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    faculty_b = db.query(m.User).filter_by(email="sadia.faculty@diu.edu.bd").first()
    student = db.query(m.User).filter_by(email="student@diu.edu.bd").first()
    course_a = db.query(m.Course).filter_by(faculty_id=faculty_a.id).first()
    db.close()

    headers_a = get_auth_header(faculty_a.id, faculty_a.email, faculty_a.role)
    headers_b = get_auth_header(faculty_b.id, faculty_b.email, faculty_b.role)
    headers_student = get_auth_header(student.id, student.email, student.role)

    # 1. Faculty A creates chat session and template
    chat_resp = client.post("/api/ai/chat", json={"message": "Inquiry A", "course_id": course_a.id}, headers=headers_a)
    session_id = chat_resp.json()["session_id"]

    tpl_resp = client.post(
        "/api/ai/templates/generate",
        json={"template_type": "notice", "course_id": course_a.id, "topic_or_context": "Private Notice"},
        headers=headers_a
    )
    tpl_id = tpl_resp.json()["id"]

    # 2. Faculty B tries to read Faculty A's session messages -> 403 Forbidden
    hack_msg = client.get(f"/api/ai/sessions/{session_id}/messages", headers=headers_b)
    assert hack_msg.status_code == 403

    # 3. Faculty B tries to delete Faculty A's session -> 403 Forbidden
    hack_del_sess = client.delete(f"/api/ai/sessions/{session_id}", headers=headers_b)
    assert hack_del_sess.status_code == 403

    # 4. Faculty B tries to chat targeting Faculty A's course -> 403 Forbidden
    hack_chat = client.post("/api/ai/chat", json={"message": "Snoop course", "course_id": course_a.id}, headers=headers_b)
    assert hack_chat.status_code == 403

    # 5. Faculty B tries to delete Faculty A's template -> 403 Forbidden
    hack_del_tpl = client.delete(f"/api/ai/templates/{tpl_id}", headers=headers_b)
    assert hack_del_tpl.status_code == 403

    # 6. Student tries to access faculty AI endpoints -> 403 Forbidden
    student_chat = client.post("/api/ai/chat", json={"message": "Student prompt"}, headers=headers_student)
    assert student_chat.status_code == 403

    student_tpl = client.post("/api/ai/templates/generate", json={"template_type": "notice"}, headers=headers_student)
    assert student_tpl.status_code == 403


def test_audit_logs_recorded_for_ai_actions():
    """Verify immutable audit trail records AI_CHAT_MESSAGE and GENERATE_TEMPLATE actions."""
    db = SessionLocal()
    faculty = db.query(m.User).filter_by(email="faculty@diu.edu.bd").first()
    course = db.query(m.Course).filter_by(faculty_id=faculty.id).first()
    db.close()

    headers = get_auth_header(faculty.id, faculty.email, faculty.role)

    # 1. Post Chat Message
    chat_resp = client.post("/api/ai/chat", json={"message": "Audit test prompt", "course_id": course.id}, headers=headers)
    assert chat_resp.status_code == 200

    # 2. Generate Template
    tpl_resp = client.post(
        "/api/ai/templates/generate",
        json={"template_type": "exam_guideline", "course_id": course.id, "topic_or_context": "Midterm Exam Rules"},
        headers=headers
    )
    assert tpl_resp.status_code == 201

    # 3. Check Audit Logs in DB
    db = SessionLocal()
    logs = db.query(m.AuditLog).filter_by(user_id=faculty.id).all()
    actions = [l.action for l in logs]
    db.close()

    assert "AI_CHAT_MESSAGE" in actions
    assert "GENERATE_TEMPLATE" in actions
