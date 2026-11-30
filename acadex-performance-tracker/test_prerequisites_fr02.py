import pytest
from fastapi.testclient import TestClient
from app.main import app
from app.database import SessionLocal
import app.models as m
from seed import seed_database

client = TestClient(app)


@pytest.fixture(autouse=True)
def setup_pristine_db():
    seed_database(verbose=False)
    yield
    seed_database(verbose=False)


def _login(email: str, password: str = "Password123") -> dict:
    res = client.post("/api/auth/login", json={"email": email, "password": password})
    assert res.status_code == 200, f"Login failed for {email}: {res.text}"
    token = res.json()["access_token"]
    return {"Authorization": f"Bearer {token}"}


def test_add_and_delete_prerequisites_rbac_and_validation():
    fac_headers = _login("faculty@diu.edu.bd")
    other_fac_headers = _login("sadia.faculty@diu.edu.bd")
    head_headers = _login("head@diu.edu.bd")
    stu_headers = _login("student@diu.edu.bd")

    db = SessionLocal()
    se331 = db.query(m.Course).filter_by(code="SE 331").first()
    se311 = db.query(m.Course).filter_by(code="SE 311").first()
    cse221 = db.query(m.Course).filter_by(code="CSE 221").first()
    db.close()

    # Student cannot add prerequisite -> 403
    r_stu = client.post(
        f"/api/courses/{se311.id}/prerequisites",
        headers=stu_headers,
        json={"prerequisite_course_id": cse221.id},
    )
    assert r_stu.status_code == 403

    # Other faculty cannot add prerequisite to Dr. Kamrul's course -> 403
    r_other = client.post(
        f"/api/courses/{se311.id}/prerequisites",
        headers=other_fac_headers,
        json={"prerequisite_course_id": cse221.id},
    )
    assert r_other.status_code == 403

    # Self-prerequisite rejected -> 400
    r_self = client.post(
        f"/api/courses/{se311.id}/prerequisites",
        headers=fac_headers,
        json={"prerequisite_course_id": se311.id},
    )
    assert r_self.status_code == 400

    # Owner faculty can add prerequisite -> 201
    r_add = client.post(
        f"/api/courses/{se311.id}/prerequisites",
        headers=fac_headers,
        json={"prerequisite_course_id": cse221.id},
    )
    assert r_add.status_code == 201, r_add.text
    prereq_id = r_add.json()["id"]
    assert r_add.json()["prerequisite_code"] == "CSE 221"

    # Duplicate prerequisite rejected -> 400
    r_dup = client.post(
        f"/api/courses/{se311.id}/prerequisites",
        headers=fac_headers,
        json={"prerequisite_course_id": cse221.id},
    )
    assert r_dup.status_code == 400

    # Dept head can remove prerequisite -> 200
    r_del = client.delete(
        f"/api/courses/{se311.id}/prerequisites/{prereq_id}",
        headers=head_headers,
    )
    assert r_del.status_code == 200, r_del.text

    # Seeded SE 331 -> CSE 221 prerequisite exists in catalog
    r_cat = client.get("/api/courses/catalog", headers=fac_headers)
    assert r_cat.status_code == 200
    se331_cat = next(c for c in r_cat.json() if c["id"] == se331.id)
    assert any(p["code"] == "CSE 221" for p in se331_cat["prerequisites"])


def test_catalog_eligibility_and_registration_blocking():
    stu_headers = _login("student@diu.edu.bd")

    # Fetch catalog as demo student
    r_cat = client.get("/api/courses/catalog", headers=stu_headers)
    assert r_cat.status_code == 200
    catalog = r_cat.json()

    se331 = next(c for c in catalog if c["code"] == "SE 331")
    cse221 = next(c for c in catalog if c["code"] == "CSE 221")

    assert se331["credits"] == 3
    assert se331["is_enrolled"] is False
    assert se331["is_eligible"] is False
    assert "CSE 221" in se331["missing_prerequisites"]

    assert cse221["is_enrolled"] is False
    assert cse221["is_eligible"] is True
    assert cse221["missing_prerequisites"] == []

    # Attempt to register for SE 331 without CSE 221 -> 400 Bad Request
    r_blocked = client.post(f"/api/courses/{se331['id']}/register", headers=stu_headers)
    assert r_blocked.status_code == 400
    assert "CSE 221" in r_blocked.json()["detail"]


def test_duplicate_registration_returns_409_and_passing_prereq_allows_201():
    stu_headers = _login("student@diu.edu.bd")
    fac_headers = _login("faculty@diu.edu.bd")

    r_cat = client.get("/api/courses/catalog", headers=stu_headers)
    assert r_cat.status_code == 200
    catalog = r_cat.json()
    se331 = next(c for c in catalog if c["code"] == "SE 331")
    cse221 = next(c for c in catalog if c["code"] == "CSE 221")

    # 1. Student registers for CSE 221 (no prerequisites) -> 201
    r_reg_cse = client.post(f"/api/courses/{cse221['id']}/register", headers=stu_headers)
    assert r_reg_cse.status_code == 201, r_reg_cse.text
    student_code = r_reg_cse.json()["student_code"]

    # 2. Duplicate registration for CSE 221 -> 409 Conflict
    r_dup = client.post(f"/api/courses/{cse221['id']}/register", headers=stu_headers)
    assert r_dup.status_code == 409

    # 3. Failing marks (< 40%) in CSE 221 still blocks SE 331 -> 400
    r_fail_mark = client.post(
        f"/api/courses/{cse221['id']}/marks",
        headers=fac_headers,
        json={
            "student_code": student_code,
            "category": "quiz",
            "assessment": "Quiz 1",
            "obtained": 3.0,
            "total": 10.0,
        },
    )
    assert r_fail_mark.status_code == 201, r_fail_mark.text

    r_still_blocked = client.post(f"/api/courses/{se331['id']}/register", headers=stu_headers)
    assert r_still_blocked.status_code == 400
    assert "CSE 221" in r_still_blocked.json()["detail"]

    # 4. Add passing marks (>= 40% standing) in CSE 221 -> SE 331 becomes eligible
    r_pass_mark = client.post(
        f"/api/courses/{cse221['id']}/marks",
        headers=fac_headers,
        json={
            "student_code": student_code,
            "category": "midterm",
            "assessment": "Midterm",
            "obtained": 25.0,
            "total": 30.0,
        },
    )
    assert r_pass_mark.status_code == 201, r_pass_mark.text

    # Catalog now shows SE 331 as eligible
    r_cat_after = client.get("/api/courses/catalog", headers=stu_headers)
    assert r_cat_after.status_code == 200
    se331_after = next(c for c in r_cat_after.json() if c["code"] == "SE 331")
    assert se331_after["is_eligible"] is True
    assert se331_after["missing_prerequisites"] == []

    # 5. Register for SE 331 -> 201 Created
    r_reg_se331 = client.post(f"/api/courses/{se331['id']}/register", headers=stu_headers)
    assert r_reg_se331.status_code == 201, r_reg_se331.text
    assert r_reg_se331.json()["course_code"] == "SE 331"

    # Verify notification and audit log were created
    r_notif = client.get("/api/notifications", headers=stu_headers)
    assert r_notif.status_code == 200
    assert any("SE 331" in n["title"] for n in r_notif.json())

    head_headers = _login("head@diu.edu.bd")
    r_audit = client.get("/api/audit-logs", headers=head_headers)
    assert r_audit.status_code == 200
    assert any(a["action"] == "STUDENT_SELF_REGISTER" for a in r_audit.json())
