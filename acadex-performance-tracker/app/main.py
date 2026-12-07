import os
import re
import io
import csv
import json
import datetime
import uuid
import html
from pathlib import Path
from contextlib import asynccontextmanager
import openpyxl
from typing import Optional, List, Dict, Any
from fastapi import FastAPI, Depends, HTTPException, Query, status, UploadFile, File, Form
from fastapi.staticfiles import StaticFiles
from fastapi.responses import FileResponse, StreamingResponse
from sqlalchemy import text
from sqlalchemy.orm import Session
from reportlab.lib.pagesizes import letter
from reportlab.platypus import SimpleDocTemplate, Paragraph, Spacer, HRFlowable, Table, TableStyle
from reportlab.lib.styles import getSampleStyleSheet, ParagraphStyle
from reportlab.lib import colors
from .database import Base, engine, get_db, DATABASE_URL
from . import models as m
from . import schemas as s
from .tracker import compute_warnings, compute_student_detail
from . import ai_service
from .auto_marks import (
    parse_spreadsheet_bytes,
    parse_ocr_text_fallback,
    extract_marks_from_image_gemini,
    process_auto_marks_upload,
    build_student_academic_document,
    generate_academic_document_pdf,
)
from .auth import (
    hash_password,
    verify_password,
    create_access_token,
    get_current_user,
    require_role
)
from .audit import log_audit

BASE_DIR = Path(__file__).resolve().parent.parent
STATIC_DIR = BASE_DIR / "static"


def _ensure_sqlite_schema():
    """Safely add new columns to existing SQLite tables if missing."""
    if not DATABASE_URL.startswith("sqlite"):
        return
    migrations = {
        "courses": [
            ("credits", "INTEGER NOT NULL DEFAULT 3"),
            ("is_marks_locked", "BOOLEAN NOT NULL DEFAULT 0"),
        ],
        "students": [
            ("email", "VARCHAR"),
        ],
        "recommendation_letters": [
            ("verification_code", "VARCHAR"),
        ],
    }
    with engine.begin() as conn:
        for table, cols_to_add in migrations.items():
            existing_cols = [row[1] for row in conn.execute(text(f"PRAGMA table_info({table})")).fetchall()]
            if not existing_cols:
                continue
            for col_name, col_def in cols_to_add:
                if col_name not in existing_cols:
                    conn.execute(text(f"ALTER TABLE {table} ADD COLUMN {col_name} {col_def}"))


def _init_database_on_startup():
    """Create missing tables, apply safe SQLite column migrations, and seed if empty."""
    Base.metadata.create_all(bind=engine)
    _ensure_sqlite_schema()
    try:
        from seed import seed_if_empty
        seed_if_empty(verbose=False)
    except Exception:
        pass


@asynccontextmanager
async def lifespan(app: FastAPI):
    _init_database_on_startup()
    yield


# Ensure tables exist at import time as well for TestClient / scripts
Base.metadata.create_all(bind=engine)
_ensure_sqlite_schema()

app = FastAPI(title="Acadex - AI Faculty Operations & Performance Tracker", lifespan=lifespan)

@app.post("/api/auth/register", response_model=s.Token, status_code=status.HTTP_201_CREATED)
def register(payload: s.UserRegister, db: Session = Depends(get_db)):
    email_clean = payload.email.lower().strip()
    existing_user = db.query(m.User).filter(m.User.email == email_clean).first()
    if existing_user:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Email is already registered"
        )

    try:
        user = m.User(
            name=payload.name.strip(),
            email=email_clean,
            hashed_password=hash_password(payload.password),
            role=payload.role
        )
        db.add(user)
        db.flush()

        if user.role == "student":
            _resolve_student_for_user(db, user, create_if_missing=True)

        db.commit()
        db.refresh(user)
    except HTTPException:
        db.rollback()
        raise
    except Exception as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail=f"Registration failed: {str(exc)}"
        )

    token = create_access_token({"sub": str(user.id), "email": user.email, "role": user.role})
    return {
        "access_token": token,
        "token_type": "bearer",
        "user": s.UserOut.model_validate(user)
    }

@app.post("/api/auth/login", response_model=s.Token)
def login(payload: s.UserLogin, db: Session = Depends(get_db)):
    email_clean = payload.email.lower().strip()
    user = db.query(m.User).filter(m.User.email == email_clean).first()
    if not user or not verify_password(payload.password, user.hashed_password):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid email or password",
            headers={"WWW-Authenticate": "Bearer"},
        )

    token = create_access_token({"sub": str(user.id), "email": user.email, "role": user.role})
    return {
        "access_token": token,
        "token_type": "bearer",
        "user": s.UserOut.model_validate(user)
    }

@app.get("/api/auth/me", response_model=s.UserOut)
def get_me(current_user: m.User = Depends(get_current_user)):
    return s.UserOut.model_validate(current_user)

def _is_admin_or_head(user: m.User) -> bool:
    return (user.role or "").strip().lower() in {"dept_head", "admin"}


@app.get("/api/courses")
def my_courses(
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    # Faculty sees only own courses (RBAC); Dept Head / Admin sees all courses
    if _is_admin_or_head(current_user):
        cs = db.query(m.Course).all()
    else:
        cs = db.query(m.Course).filter_by(faculty_id=current_user.id).all()
    return [{"id": c.id, "code": c.code, "name": c.name} for c in cs]

@app.post("/api/courses", response_model=s.CourseOut, status_code=status.HTTP_201_CREATED)
def create_course(
    payload: s.CourseCreate,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    # Validation: code unique per faculty
    clean_code = payload.code.strip()
    clean_name = payload.name.strip()
    existing = db.query(m.Course).filter(
        m.Course.faculty_id == current_user.id,
        m.Course.code.ilike(clean_code)
    ).first()
    if existing:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"You already teach a course with code '{clean_code}'."
        )

    # Create Course owned by logged-in faculty
    course = m.Course(
        code=clean_code,
        name=clean_name,
        credits=payload.credits,
        faculty_id=current_user.id
    )
    db.add(course)
    db.flush()

    # Automatically create the default AssessmentPlan:
    # quiz 15, assignment 5, midterm 25, final 40, presentation 8, attendance 7
    default_plan = [
        ("quiz", 15.0),
        ("assignment", 5.0),
        ("midterm", 25.0),
        ("final", 40.0),
        ("presentation", 8.0),
        ("attendance", 7.0),
    ]
    for cat, max_m in default_plan:
        db.add(m.AssessmentPlan(
            course_id=course.id,
            category=cat,
            max_marks=max_m
        ))

    # Automatically create the default DangerZoneRule:
    # quiz 10.0, midterm 15.0, class_perf 15.0
    db.add(m.DangerZoneRule(
        course_id=course.id,
        quiz_limit=10.0,
        midterm_limit=15.0,
        class_limit=15.0
    ))

    db.commit()
    db.refresh(course)
    log_audit(
        db,
        action="CREATE_COURSE",
        entity_type="course",
        entity_id=course.id,
        user_id=current_user.id,
        details={"code": course.code, "name": course.name}
    )
    return course

@app.post("/api/courses/{course_id}/students", response_model=s.StudentEnrollOut, status_code=status.HTTP_201_CREATED)
def enroll_student(
    course_id: int,
    payload: s.StudentEnroll,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):  # own course or admin/head, else 404
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    student_code = payload.student_code.strip()
    student = db.query(m.Student).filter(m.Student.student_code == student_code).first()

    if not student:
        student = m.Student(
            student_code=student_code,
            name=payload.name.strip(),
            email=str(payload.email).strip().lower()
        )
        db.add(student)
        db.flush()

    # Reject duplicate enrollment
    existing_enrollment = db.query(m.Enrollment).filter_by(course_id=course.id, student_id=student.id).first()
    if existing_enrollment:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Student '{student.student_code}' is already enrolled in course '{course.code}'."
        )

    enrollment = m.Enrollment(student_id=student.id, course_id=course.id)
    db.add(enrollment)
    db.commit()

    return {
        "student_id": student.id,
        "student_code": student.student_code,
        "name": student.name,
        "email": student.email,
        "course_id": course.id,
        "course_code": course.code,
        "message": f"Student {student.name} ({student.student_code}) successfully enrolled in {course.code}."
    }

@app.get("/api/courses/{course_id}/performance-warnings")
def warnings(
    course_id: int,
    attendance_threshold: float = Query(60, ge=0, le=100),
    marks_threshold: float = Query(40, ge=0, le=100),
    only_flagged: bool = False,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):  # faculty sees own courses; admin/head sees all
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    all_rows = compute_warnings(db, course_id, attendance_threshold, marks_threshold)
    safe_count = sum(1 for r in all_rows if r["level"] in ("safe", "ok"))
    crit_count = sum(1 for r in all_rows if r["level"] == "critical")
    warn_count = sum(1 for r in all_rows if r["level"] == "warning")
    summary = {
        "critical": crit_count,
        "warning": warn_count,
        "safe": safe_count,
        "ok": safe_count,
        "total": len(all_rows),
    }

    danger_zone_counts = {
        "quiz": sum(1 for r in all_rows if "quiz" in r.get("danger_zones", [])),
        "midterm": sum(1 for r in all_rows if "midterm" in r.get("danger_zones", [])),
        "class_perf": sum(1 for r in all_rows if "class_perf" in r.get("danger_zones", [])),
    }

    safe_students = [r for r in all_rows if r["level"] in ("safe", "ok")]
    doing_well = sorted(safe_students, key=lambda s: s.get("percentage_so_far", 0.0), reverse=True)

    critical_students = sorted([r for r in all_rows if r["level"] == "critical"], key=lambda s: s.get("percentage_so_far", 0.0))
    warning_students = sorted([r for r in all_rows if r["level"] == "warning"], key=lambda s: s.get("percentage_so_far", 0.0))
    needs_attention = critical_students + warning_students

    display_rows = [r for r in all_rows if r["level"] not in ("safe", "ok")] if only_flagged else all_rows
    return {
        "course": course.code,
        "attendance_threshold": attendance_threshold,
        "marks_threshold": marks_threshold,
        "summary": summary,
        "danger_zone_counts": danger_zone_counts,
        "doing_well": doing_well,
        "needs_attention": needs_attention,
        "students": display_rows,
        "all_students": all_rows
    }

@app.get("/api/courses/{course_id}/students/{student_code}/performance")
def get_student_performance(
    course_id: int,
    student_code: str,
    attendance_threshold: float = Query(60, ge=0, le=100),
    marks_threshold: float = Query(40, ge=0, le=100),
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):  # faculty sees own courses; admin/head sees all
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    student = db.query(m.Student).filter(m.Student.student_code == student_code.strip()).first()
    if not student:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Student with code '{student_code}' not found"
        )

    enrollment = db.query(m.Enrollment).filter_by(course_id=course_id, student_id=student.id).first()
    if not enrollment:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Student '{student_code}' is not enrolled in course '{course.code}'"
        )

    detail = compute_student_detail(db, course_id, student, attendance_threshold, marks_threshold)
    return detail

@app.post("/api/courses/{course_id}/attendance", status_code=status.HTTP_201_CREATED)
def record_attendance(
    course_id: int,
    payload: s.AttendanceCreate,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):  # faculty sees own courses; admin/head sees all
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    student = db.query(m.Student).filter(m.Student.student_code == payload.student_code.strip()).first()
    if not student:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Student with code '{payload.student_code}' not found"
        )

    enrollment = db.query(m.Enrollment).filter_by(course_id=course_id, student_id=student.id).first()
    if not enrollment:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Student '{payload.student_code}' is not enrolled in course '{course.code}'"
        )

    att = m.Attendance(
        student_id=student.id,
        course_id=course_id,
        date=payload.date,
        present=payload.present
    )
    db.add(att)
    db.commit()
    db.refresh(att)

    return {
        "id": att.id,
        "student_id": student.id,
        "student_code": student.student_code,
        "course_id": course_id,
        "date": str(att.date),
        "present": att.present,
        "message": f"Attendance recorded for {student.name} ({student.student_code})."
    }

@app.post("/api/courses/{course_id}/marks", status_code=status.HTTP_201_CREATED)
def record_mark(
    course_id: int,
    payload: s.MarkCreate,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):  # faculty sees own courses; admin/head sees all
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    student = db.query(m.Student).filter(m.Student.student_code == payload.student_code.strip()).first()
    if not student:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Student with code '{payload.student_code}' not found"
        )

    enrollment = db.query(m.Enrollment).filter_by(course_id=course_id, student_id=student.id).first()
    if not enrollment:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Student '{payload.student_code}' is not enrolled in course '{course.code}'"
        )

    mk = m.Mark(
        student_id=student.id,
        course_id=course_id,
        category=payload.category,
        assessment=payload.assessment,
        obtained=payload.obtained,
        total=payload.total
    )
    db.add(mk)
    db.commit()
    db.refresh(mk)

    return {
        "id": mk.id,
        "student_id": student.id,
        "student_code": student.student_code,
        "course_id": course_id,
        "category": mk.category,
        "assessment": mk.assessment,
        "obtained": mk.obtained,
        "total": mk.total,
        "percentage": round(mk.obtained / mk.total * 100, 1),
        "message": f"Mark recorded for {student.name} ({student.student_code}): {mk.assessment} ({mk.obtained}/{mk.total})."
    }

@app.get("/api/courses/{course_id}/assessment-plan")
def get_assessment_plan(
    course_id: int,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):  # faculty sees own courses; admin/head sees all
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    plans = db.query(m.AssessmentPlan).filter_by(course_id=course_id).all()
    items = [{"category": p.category, "max_marks": p.max_marks} for p in plans]
    total = round(sum(p.max_marks for p in plans), 2)
    return {
        "course_id": course.id,
        "course_code": course.code,
        "items": items,
        "total_max_marks": total
    }

@app.put("/api/courses/{course_id}/assessment-plan")
def update_assessment_plan(
    course_id: int,
    payload: list[s.AssessmentPlanItem],
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):  # faculty sees own courses; admin/head sees all
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    # Validate categories: must have all 6 categories, no duplicates, max_marks >= 0
    categories = [item.category.lower().strip() for item in payload]
    if len(categories) != len(set(categories)):
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="Duplicate categories are not allowed in assessment plan."
        )

    required_categories = {"quiz", "assignment", "midterm", "final", "presentation", "attendance"}
    if set(categories) != required_categories:
        missing = required_categories - set(categories)
        extra = set(categories) - required_categories
        msgs = []
        if missing:
            msgs.append(f"Missing categories: {', '.join(sorted(missing))}")
        if extra:
            msgs.append(f"Invalid categories: {', '.join(sorted(extra))}")
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="; ".join(msgs) if msgs else "All 6 categories must be present."
        )

    for item in payload:
        if item.max_marks < 0:
            raise HTTPException(
                status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                detail=f"max_marks for {item.category} cannot be negative."
            )

    # Upsert each category row
    existing = {p.category.lower(): p for p in db.query(m.AssessmentPlan).filter_by(course_id=course_id).all()}
    for item in payload:
        cat = item.category.lower().strip()
        if cat in existing:
            existing[cat].max_marks = item.max_marks
        else:
            new_plan = m.AssessmentPlan(
                course_id=course_id,
                category=cat,
                max_marks=item.max_marks
            )
            db.add(new_plan)

    db.commit()

    plans = db.query(m.AssessmentPlan).filter_by(course_id=course_id).all()
    items = [{"category": p.category, "max_marks": p.max_marks} for p in plans]
    total = round(sum(p.max_marks for p in plans), 2)

    log_audit(
        db,
        action="UPDATE_ASSESSMENT_PLAN",
        entity_type="assessment_plan",
        entity_id=course.id,
        user_id=current_user.id,
        details={"total_max_marks": total, "course_code": course.code}
    )

    return {
        "course_id": course.id,
        "course_code": course.code,
        "items": items,
        "total_max_marks": total
    }

@app.get("/api/courses/{course_id}/danger-zone-rules", response_model=s.DangerZoneRuleOut)
def get_danger_zone_rules(
    course_id: int,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    rule = db.query(m.DangerZoneRule).filter_by(course_id=course_id).first()
    if not rule:
        rule = m.DangerZoneRule(
            course_id=course.id,
            quiz_limit=10.0,
            midterm_limit=15.0,
            class_limit=15.0
        )
        db.add(rule)
        db.commit()
        db.refresh(rule)

    plans = db.query(m.AssessmentPlan).filter_by(course_id=course_id).all()
    plan_map = {p.category.lower(): p.max_marks for p in plans}
    quiz_max = plan_map.get("quiz", 15.0)
    midterm_max = plan_map.get("midterm", 25.0)
    class_max = plan_map.get("attendance", 7.0) + plan_map.get("assignment", 5.0) + plan_map.get("presentation", 8.0)

    return {
        "course_id": course.id,
        "quiz_limit": rule.quiz_limit,
        "midterm_limit": rule.midterm_limit,
        "class_limit": rule.class_limit,
        "max_possible": {
            "quiz": quiz_max,
            "midterm": midterm_max,
            "class": class_max
        }
    }

@app.put("/api/courses/{course_id}/danger-zone-rules", response_model=s.DangerZoneRuleOut)
def update_danger_zone_rules(
    course_id: int,
    payload: s.DangerZoneRuleUpdate,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    plans = db.query(m.AssessmentPlan).filter_by(course_id=course_id).all()
    plan_map = {p.category.lower(): p.max_marks for p in plans}
    quiz_max = plan_map.get("quiz", 15.0)
    midterm_max = plan_map.get("midterm", 25.0)
    class_max = plan_map.get("attendance", 7.0) + plan_map.get("assignment", 5.0) + plan_map.get("presentation", 8.0)

    if payload.quiz_limit < 0 or payload.quiz_limit > quiz_max:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail=f"Quiz limit must be between 0 and {quiz_max} (plan max)."
        )
    if payload.midterm_limit < 0 or payload.midterm_limit > midterm_max:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail=f"Midterm limit must be between 0 and {midterm_max} (plan max)."
        )
    if payload.class_limit < 0 or payload.class_limit > class_max:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail=f"Class performance limit must be between 0 and {class_max} (combined attendance + assignment + presentation plan max)."
        )

    rule = db.query(m.DangerZoneRule).filter_by(course_id=course_id).first()
    if not rule:
        rule = m.DangerZoneRule(
            course_id=course.id,
            quiz_limit=payload.quiz_limit,
            midterm_limit=payload.midterm_limit,
            class_limit=payload.class_limit
        )
        db.add(rule)
    else:
        rule.quiz_limit = payload.quiz_limit
        rule.midterm_limit = payload.midterm_limit
        rule.class_limit = payload.class_limit

    db.commit()
    db.refresh(rule)

    log_audit(
        db,
        action="UPDATE_DANGER_RULES",
        entity_type="danger_zone_rule",
        entity_id=course.id,
        user_id=current_user.id,
        details={
            "quiz_limit": rule.quiz_limit,
            "midterm_limit": rule.midterm_limit,
            "class_limit": rule.class_limit,
            "course_code": course.code
        }
    )

    return {
        "course_id": course.id,
        "quiz_limit": rule.quiz_limit,
        "midterm_limit": rule.midterm_limit,
        "class_limit": rule.class_limit,
        "max_possible": {
            "quiz": quiz_max,
            "midterm": midterm_max,
            "class": class_max
        }
    }

@app.get("/api/courses/{course_id}/marks/grid")
def get_course_marks_grid(
    course_id: int,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    plans = db.query(m.AssessmentPlan).filter_by(course_id=course_id).all()
    default_plan = {
        "quiz": 15.0,
        "assignment": 5.0,
        "midterm": 25.0,
        "final": 40.0,
        "presentation": 8.0,
        "attendance": 7.0,
    }
    plan_map = {p.category.lower(): p.max_marks for p in plans}
    for k, v in default_plan.items():
        if k not in plan_map:
            plan_map[k] = v

    quiz_max = plan_map["quiz"]
    assignment_max = plan_map["assignment"]
    presentation_max = plan_map["presentation"]
    midterm_max = plan_map["midterm"]
    attendance_max = plan_map["attendance"]
    final_max = plan_map["final"]

    columns = [
        {"key": "quiz_1", "label": "Quiz 1", "category": "quiz", "assessment": "Quiz 1", "max_marks": quiz_max, "disabled": False},
        {"key": "quiz_2", "label": "Quiz 2", "category": "quiz", "assessment": "Quiz 2", "max_marks": quiz_max, "disabled": False},
        {"key": "assignment", "label": "Assignment", "category": "assignment", "assessment": "Assignment", "max_marks": assignment_max, "disabled": False},
        {"key": "presentation", "label": "Presentation", "category": "presentation", "assessment": "Presentation", "max_marks": presentation_max, "disabled": False},
        {"key": "midterm", "label": "Midterm", "category": "midterm", "assessment": "Midterm", "max_marks": midterm_max, "disabled": False},
        {"key": "attendance", "label": "Attendance", "category": "attendance", "assessment": "Attendance", "max_marks": attendance_max, "disabled": False},
        {"key": "final", "label": "Final-Term", "category": "final", "assessment": "Final", "max_marks": final_max, "disabled": True, "pending": True},
    ]

    enrollments = db.query(m.Enrollment).filter_by(course_id=course.id).all()
    enrollments.sort(key=lambda e: e.student.student_code)

    students_data = []
    for e in enrollments:
        st = e.student
        marks = db.query(m.Mark).filter_by(student_id=st.id, course_id=course.id).all()
        att = db.query(m.Attendance).filter_by(student_id=st.id, course_id=course.id).all()

        marks_dict = {}
        for mk in marks:
            cat = (mk.category or "").lower()
            if cat == "quiz":
                col_max = quiz_max
            elif cat == "assignment":
                col_max = assignment_max
            elif cat == "presentation":
                col_max = presentation_max
            elif cat == "midterm":
                col_max = midterm_max
            elif cat == "attendance":
                col_max = attendance_max
            else:
                col_max = mk.total

            if mk.total == col_max:
                val = mk.obtained
            elif mk.total and mk.total > 0:
                val = round((mk.obtained / mk.total) * col_max, 1)
            else:
                val = mk.obtained
            marks_dict[mk.assessment] = val

        # If direct attendance mark wasn't recorded, prefill with attendance calculated from daily records
        if "Attendance" not in marks_dict and att:
            att_pct = sum(a.present for a in att) / len(att)
            marks_dict["Attendance"] = round(att_pct * attendance_max, 1)

        students_data.append({
            "student_id": st.id,
            "student_code": st.student_code,
            "name": st.name,
            "marks": marks_dict
        })

    return {
        "course_id": course.id,
        "course_code": course.code,
        "course_name": course.name,
        "columns": columns,
        "students": students_data
    }

@app.post("/api/courses/{course_id}/marks/bulk")
def save_bulk_marks(
    course_id: int,
    payload: list[s.BulkMarkItem],
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    if course.is_marks_locked:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Course marks are locked. Direct edits are disabled. Please submit a mark change request for Department Head review."
        )

    if not payload:
        return {
            "course_id": course.id,
            "course_code": course.code,
            "saved_count": 0,
            "message": "No mark changes were provided."
        }

    enrollments = db.query(m.Enrollment).filter_by(course_id=course.id).all()
    enrolled_students = {e.student.student_code: e.student for e in enrollments}

    # Step 1: Pre-validate all items before database modification
    for idx, item in enumerate(payload):
        student = enrolled_students.get(item.student_code)
        if not student:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Student '{item.student_code}' is not enrolled in course '{course.code}'."
            )
        if item.total <= 0:
            raise HTTPException(
                status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                detail=f"Row {idx+1}: Total marks must be greater than 0."
            )
        if item.obtained < 0 or item.obtained > item.total:
            raise HTTPException(
                status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                detail=f"Row {idx+1}: Obtained marks ({item.obtained}) must be between 0 and total ({item.total})."
            )
        if item.category.lower() not in s.ALLOWED_PLAN_CATEGORIES:
            raise HTTPException(
                status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                detail=f"Row {idx+1}: Category '{item.category}' is not allowed."
            )

    # Step 2: Atomic Upsert in one transaction with MarksHistory tracking
    try:
        saved_count = 0
        for item in payload:
            student = enrolled_students[item.student_code]
            category_clean = item.category.lower().strip()
            assessment_clean = item.assessment.strip()

            existing_mark = db.query(m.Mark).filter(
                m.Mark.student_id == student.id,
                m.Mark.course_id == course.id,
                m.Mark.category == category_clean,
                m.Mark.assessment == assessment_clean
            ).first()

            old_val = existing_mark.obtained if existing_mark else None
            new_val = float(item.obtained)

            if existing_mark:
                existing_mark.obtained = new_val
                existing_mark.total = float(item.total)
            else:
                new_mark = m.Mark(
                    student_id=student.id,
                    course_id=course.id,
                    category=category_clean,
                    assessment=assessment_clean,
                    obtained=new_val,
                    total=float(item.total)
                )
                db.add(new_mark)

            if old_val != new_val:
                hist = m.MarksHistory(
                    course_id=course.id,
                    student_id=student.id,
                    assessment=assessment_clean,
                    category=category_clean,
                    old_value=old_val,
                    new_value=new_val,
                    source="grid",
                    user_id=current_user.id
                )
                db.add(hist)

            saved_count += 1

        db.commit()
        log_audit(
            db,
            action="UPDATE_MARKS",
            entity_type="mark",
            entity_id=course.id,
            user_id=current_user.id,
            details={"saved_count": saved_count, "course_code": course.code}
        )
    except Exception as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail=f"Failed to save marks: {str(exc)}"
        )

    return {
        "course_id": course.id,
        "course_code": course.code,
        "saved_count": saved_count,
        "message": f"Successfully updated {saved_count} mark{'s' if saved_count != 1 else ''}."
    }

# ============================================================================
# FR-04: Assessment Items CRUD Endpoints
# ============================================================================

@app.get("/api/courses/{course_id}/assessment-items", response_model=s.AssessmentItemsListResponse)
def get_assessment_items(
    course_id: int,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and current_user.role != "dept_head"):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    items = db.query(m.AssessmentItem).filter_by(course_id=course.id).order_by(m.AssessmentItem.id).all()
    if not items:
        # Default seeds if none exist yet for this course
        default_items = [
            ("Quiz 1", "quiz", 10.0),
            ("Quiz 2", "quiz", 5.0),
            ("Assignment", "assignment", 5.0),
            ("Presentation", "presentation", 8.0),
            ("Midterm", "midterm", 25.0),
            ("Attendance", "attendance", 7.0),
            ("Final", "final", 40.0),
        ]
        created_items = []
        for name, cat, mm in default_items:
            it = m.AssessmentItem(course_id=course.id, name=name, category=cat, max_marks=mm)
            db.add(it)
            created_items.append(it)
        db.commit()
        for it in created_items:
            db.refresh(it)
        items = created_items

    total = round(sum(it.max_marks for it in items), 2)
    is_plan_100 = (total == 100.0)
    warning_note = None if is_plan_100 else f"Total assessment plan marks ({total}) do not sum to 100. Standard DIU grading recommends a 100-mark distribution."

    return {
        "course_id": course.id,
        "course_code": course.code,
        "items": items,
        "total_max_marks": total,
        "is_plan_100": is_plan_100,
        "warning_note": warning_note
    }

@app.post("/api/courses/{course_id}/assessment-items", response_model=s.AssessmentItemOut, status_code=status.HTTP_201_CREATED)
def create_assessment_item(
    course_id: int,
    payload: s.AssessmentItemCreate,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    if course.is_marks_locked:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Cannot add assessment items to a locked course.")

    clean_name = payload.name.strip()
    existing = db.query(m.AssessmentItem).filter(
        m.AssessmentItem.course_id == course.id,
        m.AssessmentItem.name.ilike(clean_name)
    ).first()
    if existing:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=f"Assessment item '{clean_name}' already exists.")

    item = m.AssessmentItem(
        course_id=course.id,
        name=clean_name,
        category=payload.category.lower().strip(),
        max_marks=payload.max_marks,
        due_date=payload.due_date
    )
    db.add(item)
    db.commit()
    db.refresh(item)

    log_audit(db, "CREATE_ASSESSMENT_ITEM", "assessment_item", item.id, current_user.id, {"name": item.name, "max_marks": item.max_marks})
    return item

@app.put("/api/courses/{course_id}/assessment-items/{item_id}", response_model=s.AssessmentItemOut)
def update_assessment_item(
    course_id: int,
    item_id: int,
    payload: s.AssessmentItemUpdate,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    if course.is_marks_locked:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Cannot modify assessment items in a locked course.")

    item = db.query(m.AssessmentItem).filter_by(id=item_id, course_id=course.id).first()
    if not item:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Assessment item not found")

    if payload.name is not None:
        clean_name = payload.name.strip()
        if not clean_name:
            raise HTTPException(status_code=status.HTTP_422_UNPROCESSABLE_ENTITY, detail="Item name cannot be empty")
        item.name = clean_name
    if payload.category is not None:
        item.category = payload.category.lower().strip()
    if payload.max_marks is not None:
        item.max_marks = payload.max_marks
    if payload.due_date is not None:
        item.due_date = payload.due_date

    db.commit()
    db.refresh(item)
    log_audit(db, "UPDATE_ASSESSMENT_ITEM", "assessment_item", item.id, current_user.id, {"name": item.name, "max_marks": item.max_marks})
    return item

@app.delete("/api/courses/{course_id}/assessment-items/{item_id}")
def delete_assessment_item(
    course_id: int,
    item_id: int,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    if course.is_marks_locked:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Cannot delete assessment items in a locked course.")

    item = db.query(m.AssessmentItem).filter_by(id=item_id, course_id=course.id).first()
    if not item:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Assessment item not found")

    item_name = item.name
    db.delete(item)
    db.commit()
    log_audit(db, "DELETE_ASSESSMENT_ITEM", "assessment_item", item_id, current_user.id, {"name": item_name})
    return {"message": f"Assessment item '{item_name}' deleted successfully."}

# ============================================================================
# FR-04: Excel/CSV Upload Preview Endpoint
# ============================================================================

@app.post("/api/courses/{course_id}/marks/upload-preview", response_model=s.UploadPreviewResponse)
def preview_marks_upload(
    course_id: int,
    file: UploadFile = File(...),
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and current_user.role != "dept_head"):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    filename = file.filename or ""
    parts = filename.split(".")
    ext = parts[-1].lower() if len(parts) > 1 else ""
    if ext not in ["csv", "xlsx"]:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Invalid file format. Only .xlsx and .csv files are supported."
        )

    # 2 MB limit check
    raw_bytes = file.file.read(2 * 1024 * 1024 + 1)
    if len(raw_bytes) > 2 * 1024 * 1024:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail="File size exceeds the 2 MB limit."
        )

    enrollments = db.query(m.Enrollment).filter_by(course_id=course.id).all()
    enrolled_map = {e.student.student_code.strip(): e.student for e in enrollments}

    items = db.query(m.AssessmentItem).filter_by(course_id=course.id).all()
    item_max_map = {it.name.lower().strip(): it.max_marks for it in items}

    parsed_rows_data = []
    detected_headers = []

    if ext == "csv":
        try:
            text = raw_bytes.decode("utf-8-sig")
        except UnicodeDecodeError:
            text = raw_bytes.decode("latin-1")
        reader = csv.DictReader(io.StringIO(text))
        detected_headers = list(reader.fieldnames or [])
        for row in reader:
            parsed_rows_data.append(row)
    else:  # xlsx
        wb = openpyxl.load_workbook(io.BytesIO(raw_bytes), data_only=True)
        sheet = wb.active
        all_rows = list(sheet.iter_rows(values_only=True))
        if all_rows:
            header_row = [str(c or "").strip() for c in all_rows[0]]
            detected_headers = [h for h in header_row if h]
            for row in all_rows[1:]:
                row_dict = {}
                for idx, cell in enumerate(row):
                    if idx < len(detected_headers):
                        row_dict[detected_headers[idx]] = cell
                parsed_rows_data.append(row_dict)

    # Find the student identifier column
    student_col = None
    for h in detected_headers:
        if h.lower().strip() in ["student_code", "student_id", "student id", "student", "id", "code"]:
            student_col = h
            break
    if not student_col and detected_headers:
        student_col = detected_headers[0]

    mark_cols = [h for h in detected_headers if h != student_col]

    preview_rows = []
    matched_count = 0
    unmatched_count = 0
    valid_count = 0
    error_count = 0

    for idx, row in enumerate(parsed_rows_data, start=1):
        raw_code = str(row.get(student_col, "") or "").strip()
        student = enrolled_map.get(raw_code)
        errors = []
        marks_dict = {}

        if not raw_code:
            errors.append("Missing student ID")
        elif not student:
            errors.append(f"Student code '{raw_code}' is not enrolled in this course.")
            unmatched_count += 1
        else:
            matched_count += 1

        for col in mark_cols:
            val_raw = row.get(col)
            if val_raw is not None and str(val_raw).strip() != "":
                try:
                    num_val = float(str(val_raw).strip())
                    if num_val < 0:
                        errors.append(f"{col}: Mark cannot be negative ({num_val}).")
                    col_lower = col.lower().strip()
                    if col_lower in item_max_map and num_val > item_max_map[col_lower]:
                        errors.append(f"{col}: Mark {num_val} exceeds max {item_max_map[col_lower]}.")
                    marks_dict[col] = num_val
                except ValueError:
                    errors.append(f"{col}: Invalid numeric value '{val_raw}'.")
            else:
                marks_dict[col] = None

        is_valid = (len(errors) == 0 and bool(student))
        if is_valid:
            valid_count += 1
        else:
            error_count += 1

        preview_rows.append(s.UploadPreviewRow(
            row_index=idx,
            student_code=raw_code,
            student_name=student.name if student else None,
            is_enrolled=bool(student),
            marks=marks_dict,
            errors=errors,
            is_valid=is_valid
        ))

    log_audit(db, "UPLOAD_PREVIEW_MARKS", "course", course.id, current_user.id, {"filename": filename, "total_rows": len(preview_rows), "valid_rows": valid_count})

    return s.UploadPreviewResponse(
        filename=filename,
        total_rows=len(preview_rows),
        valid_rows=valid_count,
        error_rows=error_count,
        detected_columns=detected_headers,
        matched_students=matched_count,
        unmatched_students=unmatched_count,
        rows=preview_rows
    )

# ============================================================================
# FR-04: Marks History Endpoint
# ============================================================================

@app.get("/api/courses/{course_id}/marks/history", response_model=List[s.MarksHistoryOut])
def get_marks_history(
    course_id: int,
    student_code: Optional[str] = None,
    assessment: Optional[str] = None,
    limit: int = Query(100, ge=1, le=500),
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and current_user.role != "dept_head"):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    query = db.query(m.MarksHistory).filter(m.MarksHistory.course_id == course.id)
    if student_code:
        student = db.query(m.Student).filter_by(student_code=student_code.strip()).first()
        if student:
            query = query.filter(m.MarksHistory.student_id == student.id)
        else:
            return []
    if assessment:
        query = query.filter(m.MarksHistory.assessment.ilike(assessment.strip()))

    histories = query.order_by(m.MarksHistory.created_at.desc()).limit(limit).all()
    results = []
    for h in histories:
        results.append(s.MarksHistoryOut(
            id=h.id,
            course_id=h.course_id,
            student_id=h.student_id,
            student_code=h.student.student_code if h.student else None,
            student_name=h.student.name if h.student else None,
            assessment=h.assessment,
            category=h.category,
            old_value=h.old_value,
            new_value=h.new_value,
            source=h.source,
            user_id=h.user_id,
            created_at=h.created_at
        ))
    return results

# ============================================================================
# FR-04: Lock & Unlock Endpoints
# ============================================================================

@app.post("/api/courses/{course_id}/marks/lock", response_model=s.CourseLockStatusOut)
def lock_course_marks(
    course_id: int,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and current_user.role != "dept_head"):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    course.is_marks_locked = True
    db.commit()

    log_audit(db, "LOCK_MARKS", "course", course.id, current_user.id, {"course_code": course.code})
    db.add(m.Notification(
        user_id=course.faculty_id,
        title="Marks Locked",
        message=f"Assessment marks for course {course.code} are now locked.",
        link="#marks"
    ))
    db.commit()
    return {
        "course_id": course.id,
        "course_code": course.code,
        "is_marks_locked": True,
        "message": f"Marks for {course.code} are now locked. Direct edits require Department Head approval."
    }

@app.post("/api/courses/{course_id}/marks/unlock", response_model=s.CourseLockStatusOut)
def unlock_course_marks(
    course_id: int,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and current_user.role != "dept_head"):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    course.is_marks_locked = False
    db.commit()

    log_audit(db, "UNLOCK_MARKS", "course", course.id, current_user.id, {"course_code": course.code})
    db.add(m.Notification(
        user_id=course.faculty_id,
        title="Marks Unlocked",
        message=f"Assessment marks for course {course.code} have been unlocked.",
        link="#marks"
    ))
    db.commit()
    return {
        "course_id": course.id,
        "course_code": course.code,
        "is_marks_locked": False,
        "message": f"Marks for {course.code} have been unlocked."
    }

# ============================================================================
# FR-04: Mark Change Requests & Approval Workflow
# ============================================================================

@app.post("/api/courses/{course_id}/marks/change-requests", response_model=s.MarkChangeRequestOut, status_code=status.HTTP_201_CREATED)
def submit_mark_change_request(
    course_id: int,
    payload: s.MarkChangeRequestCreate,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    clean_code = payload.student_code.strip()
    student = db.query(m.Student).filter_by(student_code=clean_code).first()
    if not student:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=f"Student '{clean_code}' not found.")

    enrollment = db.query(m.Enrollment).filter_by(course_id=course.id, student_id=student.id).first()
    if not enrollment:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=f"Student '{clean_code}' is not enrolled in {course.code}.")

    category_clean = payload.category.lower().strip()
    assessment_clean = payload.assessment.strip()

    existing_mark = db.query(m.Mark).filter_by(
        student_id=student.id,
        course_id=course.id,
        category=category_clean,
        assessment=assessment_clean
    ).first()
    old_val = existing_mark.obtained if existing_mark else None

    req = m.MarkChangeRequest(
        course_id=course.id,
        faculty_id=current_user.id,
        student_id=student.id,
        category=category_clean,
        assessment=assessment_clean,
        old_value=old_val,
        new_value=payload.new_value,
        reason=payload.reason.strip(),
        status="pending"
    )
    db.add(req)
    db.commit()
    db.refresh(req)

    # Notify all Department Heads
    dept_heads = db.query(m.User).filter_by(role="dept_head").all()
    for head in dept_heads:
        db.add(m.Notification(
            user_id=head.id,
            title="Mark Change Request",
            message=f"{current_user.name} submitted mark change for {student.student_code} ({assessment_clean}: {payload.new_value}). Reason: {req.reason}",
            link="#requests"
        ))
    db.commit()

    log_audit(db, "SUBMIT_MARK_CHANGE_REQUEST", "mark_change_request", req.id, current_user.id, {"course_code": course.code, "student_code": student.student_code, "reason": req.reason})
    return s.MarkChangeRequestOut(
        id=req.id,
        course_id=req.course_id,
        faculty_id=req.faculty_id,
        faculty_name=current_user.name,
        student_id=req.student_id,
        student_code=student.student_code,
        student_name=student.name,
        category=req.category,
        assessment=req.assessment,
        old_value=req.old_value,
        new_value=req.new_value,
        reason=req.reason,
        status=req.status,
        reviewer_id=None,
        review_reason=None,
        reviewed_at=None,
        created_at=req.created_at
    )

@app.get("/api/courses/{course_id}/marks/change-requests", response_model=List[s.MarkChangeRequestOut])
def list_mark_change_requests(
    course_id: int,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and current_user.role != "dept_head"):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    query = db.query(m.MarkChangeRequest).filter_by(course_id=course.id)
    if current_user.role == "faculty":
        query = query.filter_by(faculty_id=current_user.id)

    requests = query.order_by(m.MarkChangeRequest.created_at.desc()).all()
    results = []
    for r in requests:
        results.append(s.MarkChangeRequestOut(
            id=r.id,
            course_id=r.course_id,
            faculty_id=r.faculty_id,
            faculty_name=r.faculty.name if r.faculty else None,
            student_id=r.student_id,
            student_code=r.student.student_code if r.student else None,
            student_name=r.student.name if r.student else None,
            category=r.category,
            assessment=r.assessment,
            old_value=r.old_value,
            new_value=r.new_value,
            reason=r.reason,
            status=r.status,
            reviewer_id=r.reviewer_id,
            review_reason=r.review_reason,
            reviewed_at=r.reviewed_at,
            created_at=r.created_at
        ))
    return results

@app.patch("/api/marks/change-requests/{request_id}/approve", response_model=s.MarkChangeRequestOut)
def approve_mark_change_request(
    request_id: int,
    payload: Optional[s.MarkChangeRequestReview] = None,
    current_user: m.User = Depends(require_role("dept_head", "admin")),
    db: Session = Depends(get_db)
):
    req = db.get(m.MarkChangeRequest, request_id)
    if not req:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Change request not found")

    if req.status != "pending":
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=f"Request is already {req.status}.")

    req.status = "approved"
    req.reviewer_id = current_user.id
    req.review_reason = payload.review_reason.strip() if payload and payload.review_reason else "Approved by Department Head"
    req.reviewed_at = datetime.datetime.utcnow()

    # Apply mark update to database
    mark = db.query(m.Mark).filter_by(
        student_id=req.student_id,
        course_id=req.course_id,
        category=req.category,
        assessment=req.assessment
    ).first()

    if mark:
        mark.obtained = req.new_value
    else:
        mark = m.Mark(
            student_id=req.student_id,
            course_id=req.course_id,
            category=req.category,
            assessment=req.assessment,
            obtained=req.new_value,
            total=req.new_value or 10.0
        )
        db.add(mark)

    # Record in MarksHistory
    hist = m.MarksHistory(
        course_id=req.course_id,
        student_id=req.student_id,
        assessment=req.assessment,
        category=req.category,
        old_value=req.old_value,
        new_value=req.new_value,
        source="approval",
        user_id=current_user.id
    )
    db.add(hist)

    # Notify faculty
    db.add(m.Notification(
        user_id=req.faculty_id,
        title="Mark Change Approved",
        message=f"Department Head approved mark change for student {req.student.student_code} ({req.assessment}: {req.new_value}).",
        link="#marks"
    ))

    db.commit()
    db.refresh(req)
    log_audit(db, "APPROVE_MARK_CHANGE", "mark_change_request", req.id, current_user.id, {"new_value": req.new_value})

    return s.MarkChangeRequestOut(
        id=req.id,
        course_id=req.course_id,
        faculty_id=req.faculty_id,
        faculty_name=req.faculty.name if req.faculty else None,
        student_id=req.student_id,
        student_code=req.student.student_code if req.student else None,
        student_name=req.student.name if req.student else None,
        category=req.category,
        assessment=req.assessment,
        old_value=req.old_value,
        new_value=req.new_value,
        reason=req.reason,
        status=req.status,
        reviewer_id=req.reviewer_id,
        review_reason=req.review_reason,
        reviewed_at=req.reviewed_at,
        created_at=req.created_at
    )

@app.patch("/api/marks/change-requests/{request_id}/reject", response_model=s.MarkChangeRequestOut)
def reject_mark_change_request(
    request_id: int,
    payload: s.MarkChangeRequestReview,
    current_user: m.User = Depends(require_role("dept_head", "admin")),
    db: Session = Depends(get_db)
):
    req = db.get(m.MarkChangeRequest, request_id)
    if not req:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Change request not found")

    if req.status != "pending":
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=f"Request is already {req.status}.")

    clean_reason = payload.review_reason.strip()
    if not clean_reason:
        raise HTTPException(status_code=status.HTTP_422_UNPROCESSABLE_ENTITY, detail="Reason required to reject a mark change request.")

    req.status = "rejected"
    req.reviewer_id = current_user.id
    req.review_reason = clean_reason
    req.reviewed_at = datetime.datetime.utcnow()

    # Notify faculty
    db.add(m.Notification(
        user_id=req.faculty_id,
        title="Mark Change Rejected",
        message=f"Department Head rejected mark change request for {req.student.student_code} ({req.assessment}). Reason: {clean_reason}",
        link="#marks"
    ))

    db.commit()
    db.refresh(req)
    log_audit(db, "REJECT_MARK_CHANGE", "mark_change_request", req.id, current_user.id, {"reason": clean_reason})

    return s.MarkChangeRequestOut(
        id=req.id,
        course_id=req.course_id,
        faculty_id=req.faculty_id,
        faculty_name=req.faculty.name if req.faculty else None,
        student_id=req.student_id,
        student_code=req.student.student_code if req.student else None,
        student_name=req.student.name if req.student else None,
        category=req.category,
        assessment=req.assessment,
        old_value=req.old_value,
        new_value=req.new_value,
        reason=req.reason,
        status=req.status,
        reviewer_id=req.reviewer_id,
        review_reason=req.review_reason,
        reviewed_at=req.reviewed_at,
        created_at=req.created_at
    )

# ============================================================================
# FR-04: Marks Export Endpoint
# ============================================================================

@app.get("/api/courses/{course_id}/marks/export")
def export_course_marks(
    course_id: int,
    format: str = Query("xlsx", regex="^(xlsx|csv)$"),
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and current_user.role != "dept_head"):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    enrollments = db.query(m.Enrollment).filter_by(course_id=course.id).all()
    enrollments.sort(key=lambda e: e.student.student_code)

    items = db.query(m.AssessmentItem).filter_by(course_id=course.id).order_by(m.AssessmentItem.id).all()
    if items:
        col_names = [it.name for it in items]
    else:
        col_names = ["Quiz 1", "Quiz 2", "Assignment", "Presentation", "Midterm", "Attendance"]

    headers = ["Student ID", "Student Name"] + col_names + ["Total Score"]

    data_rows = []
    for e in enrollments:
        st = e.student
        marks = db.query(m.Mark).filter_by(student_id=st.id, course_id=course.id).all()
        att = db.query(m.Attendance).filter_by(student_id=st.id, course_id=course.id).all()

        marks_dict = {m.assessment: m.obtained for m in marks}
        if "Attendance" not in marks_dict and att:
            att_pct = sum(a.present for a in att) / len(att)
            marks_dict["Attendance"] = round(att_pct * 7.0, 1)

        row = [st.student_code, st.name]
        total_score = 0.0
        for c in col_names:
            val = marks_dict.get(c, 0.0)
            row.append(val)
            if val:
                total_score += val
        row.append(round(total_score, 1))
        data_rows.append(row)

    safe_code = course.code.replace(" ", "_")
    log_audit(db, "EXPORT_MARKS", "course", course.id, current_user.id, {"format": format, "rows": len(data_rows)})

    if format == "csv":
        output = io.StringIO()
        writer = csv.writer(output)
        writer.writerow(headers)
        writer.writerows(data_rows)
        csv_bytes = output.getvalue().encode("utf-8")
        return StreamingResponse(
            io.BytesIO(csv_bytes),
            media_type="text/csv",
            headers={"Content-Disposition": f'attachment; filename="{safe_code}_marks.csv"'}
        )
    else:  # xlsx
        wb = openpyxl.Workbook()
        ws = wb.active
        ws.title = f"{course.code} Marks"
        ws.append(headers)

        header_fill = openpyxl.styles.PatternFill(start_color="1D3A8A", end_color="1D3A8A", fill_type="solid")
        header_font = openpyxl.styles.Font(color="FFFFFF", bold=True)
        for cell in ws[1]:
            cell.fill = header_fill
            cell.font = header_font
            cell.alignment = openpyxl.styles.Alignment(horizontal="center")

        for r in data_rows:
            ws.append(r)

        for col in ws.columns:
            max_len = max(len(str(cell.value or "")) for cell in col)
            col_letter = openpyxl.utils.get_column_letter(col[0].column)
            ws.column_dimensions[col_letter].width = max(max_len + 4, 12)

        excel_buf = io.BytesIO()
        wb.save(excel_buf)
        excel_buf.seek(0)
        return StreamingResponse(
            excel_buf,
            media_type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            headers={"Content-Disposition": f'attachment; filename="{safe_code}_marks.xlsx"'}
        )


# ============================================================================
# Notification Endpoints (FR-04 Shared Foundation)
# ============================================================================
@app.get("/api/notifications", response_model=List[s.NotificationOut])
def get_notifications(
    unread_only: bool = Query(False, description="Filter for unread notifications only"),
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    query = db.query(m.Notification).filter(m.Notification.user_id == current_user.id)
    if unread_only:
        query = query.filter(m.Notification.is_read == False)
    notifications = query.order_by(m.Notification.created_at.desc()).all()
    return notifications

@app.patch("/api/notifications/{notification_id}/read", response_model=s.NotificationOut)
def mark_notification_as_read(
    notification_id: int,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    notif = db.query(m.Notification).filter(
        m.Notification.id == notification_id,
        m.Notification.user_id == current_user.id
    ).first()
    if not notif:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Notification not found"
        )
    notif.is_read = True
    db.commit()
    db.refresh(notif)
    return notif

@app.patch("/api/notifications/mark-all-read")
def mark_all_notifications_read(
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    db.query(m.Notification).filter(
        m.Notification.user_id == current_user.id,
        m.Notification.is_read == False
    ).update({"is_read": True})
    db.commit()
    return {"message": "All notifications marked as read"}

# ============================================================================
# Audit Log Endpoints (FR-04 Shared Foundation)
# ============================================================================
@app.get("/api/audit-logs", response_model=List[s.AuditLogOut])
def get_audit_logs(
    limit: int = Query(50, ge=1, le=200),
    action: Optional[str] = None,
    entity_type: Optional[str] = None,
    current_user: m.User = Depends(require_role("dept_head", "faculty", "admin")),
    db: Session = Depends(get_db)
):
    query = db.query(m.AuditLog)
    if action:
        query = query.filter(m.AuditLog.action == action.strip().upper())
    if entity_type:
        query = query.filter(m.AuditLog.entity_type == entity_type.strip().lower())

    # Faculty members see their own audit trail; department head sees department-wide audit logs
    if current_user.role != "dept_head":
        query = query.filter(m.AuditLog.user_id == current_user.id)

    logs = query.order_by(m.AuditLog.created_at.desc()).limit(limit).all()
    return logs


# ============================================================================
# FR-05: Academic Requests, Counselling Slots & Appointments
# ============================================================================

def format_academic_request(req: m.AcademicRequest) -> dict:
    return {
        "id": req.id,
        "student_id": req.student_id,
        "student_name": req.student.name if req.student else None,
        "student_email": req.student.email if req.student else None,
        "course_id": req.course_id,
        "course_code": req.course.code if req.course else None,
        "course_name": req.course.name if req.course else None,
        "faculty_id": req.faculty_id,
        "faculty_name": req.faculty.name if req.faculty else None,
        "faculty_email": req.faculty.email if req.faculty else None,
        "category": req.category,
        "subject": req.subject,
        "description": req.description,
        "status": req.status,
        "faculty_remark": req.faculty_remark,
        "created_at": req.created_at,
        "updated_at": req.updated_at,
    }

def format_counselling_slot(slot: m.CounsellingSlot) -> dict:
    return {
        "id": slot.id,
        "faculty_id": slot.faculty_id,
        "faculty_name": slot.faculty.name if slot.faculty else None,
        "day_of_week": slot.day_of_week,
        "start_time": slot.start_time,
        "end_time": slot.end_time,
        "room_or_link": slot.room_or_link,
        "is_active": slot.is_active,
        "created_at": slot.created_at,
    }

def format_counselling_appointment(appt: m.CounsellingAppointment) -> dict:
    return {
        "id": appt.id,
        "slot_id": appt.slot_id,
        "student_id": appt.student_id,
        "student_name": appt.student.name if appt.student else None,
        "student_email": appt.student.email if appt.student else None,
        "faculty_id": appt.faculty_id,
        "faculty_name": appt.faculty.name if appt.faculty else None,
        "faculty_email": appt.faculty.email if appt.faculty else None,
        "appointment_date": appt.appointment_date,
        "day_of_week": appt.slot.day_of_week if appt.slot else None,
        "start_time": appt.slot.start_time if appt.slot else None,
        "end_time": appt.slot.end_time if appt.slot else None,
        "room_or_link": appt.slot.room_or_link if appt.slot else None,
        "topic": appt.topic,
        "status": appt.status,
        "meeting_notes": appt.meeting_notes,
        "created_at": appt.created_at,
    }

@app.get("/api/requests", response_model=List[s.AcademicRequestOut])
def list_academic_requests(
    status: Optional[str] = None,
    category: Optional[str] = None,
    course_id: Optional[int] = None,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    query = db.query(m.AcademicRequest)

    if current_user.role == "student":
        query = query.filter(m.AcademicRequest.student_id == current_user.id)
    elif current_user.role == "faculty":
        query = query.filter(m.AcademicRequest.faculty_id == current_user.id)
    # dept_head sees all requests

    if status:
        query = query.filter(m.AcademicRequest.status == status.strip().lower())
    if category:
        query = query.filter(m.AcademicRequest.category == category.strip().lower())
    if course_id:
        query = query.filter(m.AcademicRequest.course_id == course_id)

    requests = query.order_by(m.AcademicRequest.created_at.desc()).all()
    return [format_academic_request(r) for r in requests]

@app.post("/api/requests", response_model=s.AcademicRequestOut, status_code=status.HTTP_201_CREATED)
def create_academic_request(
    payload: s.AcademicRequestCreate,
    current_user: m.User = Depends(require_role("student")),
    db: Session = Depends(get_db)
):
    faculty = db.query(m.User).filter(m.User.id == payload.faculty_id).first()
    if not faculty or faculty.role != "faculty":
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Designated faculty member not found."
        )

    if payload.course_id:
        course = db.query(m.Course).filter(m.Course.id == payload.course_id).first()
        if not course:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Course not found."
            )

    req = m.AcademicRequest(
        student_id=current_user.id,
        course_id=payload.course_id,
        faculty_id=payload.faculty_id,
        category=payload.category,
        subject=payload.subject,
        description=payload.description,
        status="pending"
    )
    db.add(req)
    db.commit()
    db.refresh(req)

    # Trigger notification to faculty
    notif = m.Notification(
        user_id=faculty.id,
        title="New Academic Request",
        message=f"New {req.category.replace('_', ' ')} ticket from {current_user.name}: {req.subject}",
        link="#requests",
        is_read=False
    )
    db.add(notif)

    # Log audit
    log_audit(
        db,
        user_id=current_user.id,
        action="CREATE_ACADEMIC_REQUEST",
        entity_type="academic_request",
        entity_id=str(req.id),
        details=f'{{"subject": "{req.subject}", "category": "{req.category}", "faculty_id": {req.faculty_id}}}'
    )
    db.commit()
    db.refresh(req)
    return format_academic_request(req)

@app.patch("/api/requests/{id}", response_model=s.AcademicRequestOut)
def update_academic_request(
    id: int,
    payload: s.AcademicRequestUpdate,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    req = db.query(m.AcademicRequest).filter(m.AcademicRequest.id == id).first()
    if not req:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Academic request not found."
        )

    # Faculty can only update their own requests
    if current_user.role == "faculty" and req.faculty_id != current_user.id:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Access forbidden: You can only update requests assigned to you."
        )

    if payload.status is not None:
        req.status = payload.status
    if payload.faculty_remark is not None:
        req.faculty_remark = payload.faculty_remark
    req.updated_at = datetime.datetime.utcnow()

    # Trigger notification to student
    status_label = req.status.replace("_", " ").title()
    remark_info = f" Faculty remark: {req.faculty_remark}" if req.faculty_remark else ""
    notif = m.Notification(
        user_id=req.student_id,
        title=f"Academic Request {status_label}",
        message=f"Your ticket '{req.subject}' status was updated to '{req.status}'.{remark_info}",
        link="#requests",
        is_read=False
    )
    db.add(notif)

    # Log audit
    log_audit(
        db,
        user_id=current_user.id,
        action="UPDATE_ACADEMIC_REQUEST",
        entity_type="academic_request",
        entity_id=str(req.id),
        details=f'{{"status": "{req.status}", "has_remark": {str(bool(req.faculty_remark)).lower()}}}'
    )
    db.commit()
    db.refresh(req)
    return format_academic_request(req)

# --- Counselling Slots Endpoints ---

@app.get("/api/counselling/slots", response_model=List[s.CounsellingSlotOut])
def get_counselling_slots(
    faculty_id: Optional[int] = None,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    query = db.query(m.CounsellingSlot)
    if faculty_id is not None:
        query = query.filter(m.CounsellingSlot.faculty_id == faculty_id)
    elif current_user.role == "faculty":
        query = query.filter(m.CounsellingSlot.faculty_id == current_user.id)

    slots = query.order_by(m.CounsellingSlot.day_of_week, m.CounsellingSlot.start_time).all()
    return [format_counselling_slot(slot) for slot in slots]

@app.post("/api/counselling/slots", response_model=s.CounsellingSlotOut, status_code=status.HTTP_201_CREATED)
def create_counselling_slot(
    payload: s.CounsellingSlotCreate,
    current_user: m.User = Depends(require_role("faculty")),
    db: Session = Depends(get_db)
):
    slot = m.CounsellingSlot(
        faculty_id=current_user.id,
        day_of_week=payload.day_of_week,
        start_time=payload.start_time.strip(),
        end_time=payload.end_time.strip(),
        room_or_link=payload.room_or_link.strip(),
        is_active=payload.is_active
    )
    db.add(slot)
    db.commit()
    db.refresh(slot)

    log_audit(
        db,
        user_id=current_user.id,
        action="CREATE_COUNSELLING_SLOT",
        entity_type="counselling_slot",
        entity_id=str(slot.id),
        details=f'{{"day_of_week": "{slot.day_of_week}", "start_time": "{slot.start_time}", "end_time": "{slot.end_time}"}}'
    )
    db.commit()
    db.refresh(slot)
    return format_counselling_slot(slot)

@app.delete("/api/counselling/slots/{id}")
def delete_counselling_slot(
    id: int,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    slot = db.query(m.CounsellingSlot).filter(m.CounsellingSlot.id == id).first()
    if not slot:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Counselling slot not found."
        )

    if current_user.role == "faculty" and slot.faculty_id != current_user.id:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Access forbidden: You cannot delete another faculty's counselling slot."
        )

    db.delete(slot)
    log_audit(
        db,
        user_id=current_user.id,
        action="DELETE_COUNSELLING_SLOT",
        entity_type="counselling_slot",
        entity_id=str(id),
        details=f'{{"slot_id": {id}}}'
    )
    db.commit()
    return {"message": "Counselling slot deleted successfully"}

@app.get("/api/counselling/available-slots", response_model=List[s.AvailableSlotOut])
def get_available_counselling_slots(
    faculty_id: Optional[int] = None,
    date: Optional[datetime.date] = None,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    query = db.query(m.CounsellingSlot).filter(m.CounsellingSlot.is_active == True)
    if faculty_id is not None:
        query = query.filter(m.CounsellingSlot.faculty_id == faculty_id)

    if date is not None:
        day_name = date.strftime("%A")
        query = query.filter(m.CounsellingSlot.day_of_week.ilike(day_name))

    slots = query.order_by(m.CounsellingSlot.day_of_week, m.CounsellingSlot.start_time).all()

    results = []
    for slot in slots:
        is_booked = False
        if date is not None:
            existing = db.query(m.CounsellingAppointment).filter(
                m.CounsellingAppointment.slot_id == slot.id,
                m.CounsellingAppointment.appointment_date == date,
                m.CounsellingAppointment.status == "booked"
            ).first()
            is_booked = existing is not None

        results.append({
            "slot": format_counselling_slot(slot),
            "date": date,
            "is_available": not is_booked
        })
    return results

# --- Counselling Appointments Endpoints ---

@app.post("/api/counselling/book", response_model=s.CounsellingAppointmentOut, status_code=status.HTTP_201_CREATED)
def book_counselling_appointment(
    payload: s.CounsellingBookRequest,
    current_user: m.User = Depends(require_role("student")),
    db: Session = Depends(get_db)
):
    slot = db.query(m.CounsellingSlot).filter(m.CounsellingSlot.id == payload.slot_id).first()
    if not slot:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Counselling slot not found."
        )
    if not slot.is_active:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="This counselling slot is inactive."
        )

    # Check date matches slot's day of week
    expected_day = payload.appointment_date.strftime("%A")
    if expected_day.lower() != slot.day_of_week.lower():
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Selected date {payload.appointment_date} is a {expected_day}, but slot is scheduled for {slot.day_of_week}."
        )

    # Double-booking conflict check: slot already booked for that date
    existing_booking = db.query(m.CounsellingAppointment).filter(
        m.CounsellingAppointment.slot_id == slot.id,
        m.CounsellingAppointment.appointment_date == payload.appointment_date,
        m.CounsellingAppointment.status.in_(["booked", "approved"])
    ).first()
    if existing_booking:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="This counselling slot is already booked for the selected date."
        )

    # Conflict check: student already has an active booking for this slot and date
    student_booking = db.query(m.CounsellingAppointment).filter(
        m.CounsellingAppointment.student_id == current_user.id,
        m.CounsellingAppointment.slot_id == slot.id,
        m.CounsellingAppointment.appointment_date == payload.appointment_date,
        m.CounsellingAppointment.status.in_(["booked", "approved"])
    ).first()
    if student_booking:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="You already have an appointment booked for this slot and date."
        )

    appt = m.CounsellingAppointment(
        slot_id=slot.id,
        student_id=current_user.id,
        faculty_id=slot.faculty_id,
        appointment_date=payload.appointment_date,
        topic=payload.topic,
        status="booked"
    )
    db.add(appt)
    db.commit()
    db.refresh(appt)

    # Notification to faculty
    notif = m.Notification(
        user_id=slot.faculty_id,
        title="New Counselling Appointment",
        message=f"{current_user.name} booked a counselling session on {payload.appointment_date} ({slot.start_time} - {slot.end_time}): '{payload.topic}'.",
        link="#counselling",
        is_read=False
    )
    db.add(notif)

    # Log audit
    log_audit(
        db,
        user_id=current_user.id,
        action="BOOK_COUNSELLING_APPOINTMENT",
        entity_type="counselling_appointment",
        entity_id=str(appt.id),
        details=f'{{"slot_id": {slot.id}, "date": "{payload.appointment_date}", "faculty_id": {slot.faculty_id}}}'
    )
    db.commit()
    db.refresh(appt)
    return format_counselling_appointment(appt)

@app.get("/api/counselling/appointments", response_model=List[s.CounsellingAppointmentOut])
def list_counselling_appointments(
    status: Optional[str] = None,
    date: Optional[datetime.date] = None,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    query = db.query(m.CounsellingAppointment)

    if current_user.role == "faculty":
        query = query.filter(m.CounsellingAppointment.faculty_id == current_user.id)
    elif current_user.role == "student":
        query = query.filter(m.CounsellingAppointment.student_id == current_user.id)
    # dept_head sees all appointments

    if status:
        query = query.filter(m.CounsellingAppointment.status == status.strip().lower())
    if date:
        query = query.filter(m.CounsellingAppointment.appointment_date == date)

    appts = query.order_by(m.CounsellingAppointment.appointment_date.desc(), m.CounsellingAppointment.created_at.desc()).all()
    return [format_counselling_appointment(a) for a in appts]

@app.patch("/api/counselling/appointments/{id}", response_model=s.CounsellingAppointmentOut)
def update_counselling_appointment(
    id: int,
    payload: s.CounsellingAppointmentUpdate,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    appt = db.query(m.CounsellingAppointment).filter(m.CounsellingAppointment.id == id).first()
    if not appt:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Counselling appointment not found."
        )

    # RBAC and permissions check:
    # Student can only cancel their own appointment
    if current_user.role == "student":
        if appt.student_id != current_user.id:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Access forbidden: You cannot modify appointments for other students."
            )
        if payload.status is not None and payload.status != "cancelled":
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Students can only cancel their booked appointments."
            )
        if payload.meeting_notes is not None:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Students cannot modify meeting notes."
            )
    elif current_user.role == "faculty":
        if appt.faculty_id != current_user.id:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Access forbidden: You cannot modify appointments assigned to other faculty."
            )

    old_status = appt.status
    if payload.status is not None:
        appt.status = payload.status
    if payload.meeting_notes is not None:
        appt.meeting_notes = payload.meeting_notes

    # Notification dispatch
    if current_user.role == "student" and appt.status == "cancelled":
        notif = m.Notification(
            user_id=appt.faculty_id,
            title="Counselling Appointment Cancelled",
            message=f"Student {current_user.name} cancelled the counselling appointment on {appt.appointment_date}.",
            link="#counselling",
            is_read=False
        )
        db.add(notif)
    elif current_user.role in ("faculty", "dept_head", "admin") and appt.status != old_status:
        status_disp = appt.status.capitalize()
        notes_disp = f" Notes: {appt.meeting_notes}" if appt.meeting_notes else ""
        notif = m.Notification(
            user_id=appt.student_id,
            title=f"Counselling Appointment {status_disp}",
            message=f"Your counselling appointment on {appt.appointment_date} was marked as {appt.status}.{notes_disp}",
            link="#counselling",
            is_read=False
        )
        db.add(notif)

    log_audit(
        db,
        user_id=current_user.id,
        action="UPDATE_COUNSELLING_APPOINTMENT",
        entity_type="counselling_appointment",
        entity_id=str(appt.id),
        details=f'{{"status": "{appt.status}", "updated_by_role": "{current_user.role}"}}'
    )
    db.commit()
    db.refresh(appt)
    return format_counselling_appointment(appt)

# ============================================================================
# FR-06: Integrated Faculty Task & Schedule Management
# ============================================================================

def format_faculty_task(t: m.FacultyTask) -> dict:
    return {
        "id": t.id,
        "faculty_id": t.faculty_id,
        "course_id": t.course_id,
        "course_code": t.course.code if t.course else None,
        "course_name": t.course.name if t.course else None,
        "title": t.title,
        "description": t.description,
        "priority": t.priority,
        "due_date": t.due_date,
        "status": t.status,
        "is_auto_generated": t.is_auto_generated,
        "created_at": t.created_at,
        "updated_at": t.updated_at,
    }

def format_class_schedule(cs: m.ClassSchedule) -> dict:
    return {
        "id": cs.id,
        "faculty_id": cs.faculty_id,
        "faculty_name": cs.faculty.name if cs.faculty else None,
        "course_id": cs.course_id,
        "course_code": cs.course.code if cs.course else None,
        "course_name": cs.course.name if cs.course else None,
        "day_of_week": cs.day_of_week,
        "start_time": cs.start_time,
        "end_time": cs.end_time,
        "room": cs.room,
        "class_type": cs.class_type,
        "created_at": cs.created_at,
    }

def parse_time_to_minutes(time_str: str) -> int:
    """Parse time strings like '08:30 AM', '8:30 AM', '10:00', '14:30', '10:00AM' into minutes from midnight (0..1439)."""
    ts = time_str.strip().upper()
    formats = ["%I:%M %p", "%I:%M%p", "%H:%M", "%I %p", "%I%p"]
    for fmt in formats:
        try:
            t = datetime.datetime.strptime(ts, fmt)
            return t.hour * 60 + t.minute
        except ValueError:
            pass
    match = re.match(r"^(\d{1,2}):(\d{2})\s*(AM|PM)?$", ts, re.IGNORECASE)
    if match:
        h, mn, am_pm = int(match.group(1)), int(match.group(2)), match.group(3)
        if am_pm:
            am_pm = am_pm.upper()
            if am_pm == "PM" and h < 12:
                h += 12
            elif am_pm == "AM" and h == 12:
                h = 0
        return h * 60 + mn
    raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=f"Invalid time format: '{time_str}'. Expected format like '08:30 AM' or '14:30'.")

# --- Faculty Tasks Endpoints ---

@app.get("/api/tasks", response_model=List[s.FacultyTaskOut])
def get_faculty_tasks(
    status: Optional[str] = None,
    priority: Optional[str] = None,
    course_id: Optional[int] = None,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    query = db.query(m.FacultyTask)
    if not _is_admin_or_head(current_user):
        query = query.filter(m.FacultyTask.faculty_id == current_user.id)
    if status:
        query = query.filter(m.FacultyTask.status == status.strip().lower())
    if priority:
        query = query.filter(m.FacultyTask.priority == priority.strip().lower())
    if course_id:
        query = query.filter(m.FacultyTask.course_id == course_id)

    tasks = query.order_by(m.FacultyTask.created_at.desc()).all()
    return [format_faculty_task(t) for t in tasks]

@app.post("/api/tasks", response_model=s.FacultyTaskOut, status_code=status.HTTP_201_CREATED)
def create_faculty_task(
    payload: s.FacultyTaskCreate,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    if payload.course_id is not None:
        course = db.get(m.Course, payload.course_id)
        if not course:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found.")
        if course.faculty_id != current_user.id and current_user.role != "dept_head":
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You do not own this course.")

    task = m.FacultyTask(
        faculty_id=current_user.id,
        course_id=payload.course_id,
        title=payload.title.strip(),
        description=payload.description.strip() if payload.description else None,
        priority=payload.priority,
        due_date=payload.due_date,
        status=payload.status,
        is_auto_generated=False
    )
    db.add(task)
    db.commit()
    db.refresh(task)

    log_audit(
        db,
        user_id=current_user.id,
        action="CREATE_FACULTY_TASK",
        entity_type="faculty_task",
        entity_id=str(task.id),
        details=f'{{"title": "{task.title}", "priority": "{task.priority}", "status": "{task.status}"}}'
    )
    db.commit()
    db.refresh(task)
    return format_faculty_task(task)

@app.patch("/api/tasks/{id}", response_model=s.FacultyTaskOut)
def update_faculty_task(
    id: int,
    payload: s.FacultyTaskUpdate,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    task = db.get(m.FacultyTask, id)
    if not task:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Task not found.")
    if task.faculty_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot modify other faculty's tasks.")

    if payload.course_id is not None:
        if payload.course_id == 0:
            task.course_id = None
        else:
            course = db.get(m.Course, payload.course_id)
            if not course:
                raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found.")
            if course.faculty_id != current_user.id and current_user.role != "dept_head":
                raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You do not own this course.")
            task.course_id = payload.course_id

    if payload.title is not None:
        task.title = payload.title.strip()
    if payload.description is not None:
        task.description = payload.description.strip() if payload.description else None
    if payload.priority is not None:
        task.priority = payload.priority
    if payload.due_date is not None:
        task.due_date = payload.due_date
    if payload.status is not None:
        task.status = payload.status

    task.updated_at = datetime.datetime.utcnow()
    db.commit()
    db.refresh(task)

    log_audit(
        db,
        user_id=current_user.id,
        action="UPDATE_FACULTY_TASK",
        entity_type="faculty_task",
        entity_id=str(task.id),
        details=f'{{"status": "{task.status}", "priority": "{task.priority}"}}'
    )
    db.commit()
    db.refresh(task)
    return format_faculty_task(task)

@app.delete("/api/tasks/{id}")
def delete_faculty_task(
    id: int,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    task = db.get(m.FacultyTask, id)
    if not task:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Task not found.")
    if task.faculty_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot delete other faculty's tasks.")

    task_title = task.title
    db.delete(task)
    db.commit()

    log_audit(
        db,
        user_id=current_user.id,
        action="DELETE_FACULTY_TASK",
        entity_type="faculty_task",
        entity_id=str(id),
        details=f'{{"title": "{task_title}"}}'
    )
    db.commit()
    return {"message": "Task deleted successfully.", "id": id}

@app.post("/api/tasks/auto-suggest", response_model=s.AutoSuggestResponse)
def auto_suggest_tasks(
    current_user: m.User = Depends(require_role("faculty")),
    db: Session = Depends(get_db)
):
    # Retrieve active tasks for current faculty to deduplicate
    active_tasks = db.query(m.FacultyTask).filter(
        m.FacultyTask.faculty_id == current_user.id,
        m.FacultyTask.status.in_(["todo", "in_progress"])
    ).all()
    existing_titles = {t.title.strip().lower() for t in active_tasks}

    # Retrieve all courses owned by current faculty
    courses = db.query(m.Course).filter(m.Course.faculty_id == current_user.id).all()

    new_tasks = []
    today = datetime.date.today()

    for course in courses:
        # (a) Critical danger-zone students
        warnings = compute_warnings(db, course.id)
        critical_students = [w for w in warnings if w.get("level") == "critical"]
        if critical_students:
            title = f"Intervene: {len(critical_students)} Critical Student(s) in {course.code}"
            if title.lower() not in existing_titles:
                names = ", ".join([f"{cs['name']} ({cs['student_code']})" for cs in critical_students[:3]])
                if len(critical_students) > 3:
                    names += f" and {len(critical_students) - 3} more"
                task = m.FacultyTask(
                    faculty_id=current_user.id,
                    course_id=course.id,
                    title=title,
                    description=f"{len(critical_students)} student(s) in {course.code} ({course.name}) are in Critical danger zone ({names}). Schedule counselling and initiate remedial intervention.",
                    priority="urgent",
                    due_date=today + datetime.timedelta(days=3),
                    status="todo",
                    is_auto_generated=True
                )
                db.add(task)
                existing_titles.add(title.lower())
                new_tasks.append(task)

        # (b) Pending academic requests
        pending_requests = db.query(m.AcademicRequest).filter(
            m.AcademicRequest.course_id == course.id,
            m.AcademicRequest.status == "pending"
        ).all()
        if pending_requests:
            title = f"Review {len(pending_requests)} Pending Request(s) for {course.code}"
            if title.lower() not in existing_titles:
                task = m.FacultyTask(
                    faculty_id=current_user.id,
                    course_id=course.id,
                    title=title,
                    description=f"{len(pending_requests)} student academic request(s) awaiting review for {course.code} ({course.name}). Provide faculty remark and resolve tickets.",
                    priority="high",
                    due_date=today + datetime.timedelta(days=2),
                    status="todo",
                    is_auto_generated=True
                )
                db.add(task)
                existing_titles.add(title.lower())
                new_tasks.append(task)

        # (c) Assessment items with unrecorded/missing student marks
        enrolled_count = db.query(m.Enrollment).filter_by(course_id=course.id).count()
        if enrolled_count > 0:
            assessment_items = db.query(m.AssessmentItem).filter_by(course_id=course.id).all()
            for item in assessment_items:
                recorded_marks = db.query(m.Mark).filter(
                    m.Mark.course_id == course.id,
                    m.Mark.assessment == item.name
                ).count()
                if recorded_marks < enrolled_count:
                    missing_count = enrolled_count - recorded_marks
                    title = f"Record Marks: {item.name} for {course.code}"
                    if title.lower() not in existing_titles:
                        due_date = item.due_date if item.due_date else (today + datetime.timedelta(days=5))
                        task = m.FacultyTask(
                            faculty_id=current_user.id,
                            course_id=course.id,
                            title=title,
                            description=f"{missing_count} student(s) have unrecorded marks for '{item.name}' ({item.category.capitalize()}) in {course.code}. Update assessment sheet.",
                            priority="medium",
                            due_date=due_date,
                            status="todo",
                            is_auto_generated=True
                        )
                        db.add(task)
                        existing_titles.add(title.lower())
                        new_tasks.append(task)

    if new_tasks:
        db.commit()
        for t in new_tasks:
            db.refresh(t)

    log_audit(
        db,
        user_id=current_user.id,
        action="AUTO_GENERATE_TASKS",
        entity_type="faculty_task",
        entity_id=str(current_user.id),
        details=f'{{"tasks_created": {len(new_tasks)}}}'
    )
    db.commit()

    return s.AutoSuggestResponse(
        tasks_created=len(new_tasks),
        tasks=[format_faculty_task(t) for t in new_tasks],
        summary=f"Successfully generated {len(new_tasks)} actionable task(s)."
    )


def _deterministic_extract_tasks_from_notice(
    text: str,
    courses: List[m.Course],
) -> List[Dict[str, Any]]:
    """Deterministic keyword, course, and date extractor fallback for notices/emails."""
    today = datetime.date.today()
    cleaned_text = (text or "").strip()
    lines = [re.sub(r"^[\s•\-*\d.)]+", "", ln).strip() for ln in cleaned_text.splitlines() if ln.strip()]
    if not lines:
        lines = [cleaned_text]

    def _detect_course(snippet: str) -> Optional[m.Course]:
        sn_norm = re.sub(r"\s+", "", snippet.lower())
        for c in courses:
            code_norm = re.sub(r"\s+", "", c.code.lower())
            if code_norm and code_norm in sn_norm:
                return c
            if c.name and c.name.lower() in snippet.lower():
                return c
        return None

    def _detect_priority(snippet: str) -> str:
        low = snippet.lower()
        if any(w in low for w in ("urgent", "asap", "immediately", "critical", "emergency", "today")):
            return "urgent"
        if any(w in low for w in ("important", "deadline", "due", "exam", "midterm", "final", "submit", "submission", "tomorrow")):
            return "high"
        if any(w in low for w in ("optional", "fyi", "whenever")):
            return "low"
        return "medium"

    def _detect_due_date(snippet: str) -> Optional[str]:
        # ISO YYYY-MM-DD
        m_iso = re.search(r"\b(20\d{2}-\d{2}-\d{2})\b", snippet)
        if m_iso:
            return m_iso.group(1)
        # DD/MM/YYYY or MM/DD/YYYY -> parse carefully
        m_slash = re.search(r"\b(\d{1,2})/(\d{1,2})/(20\d{2})\b", snippet)
        if m_slash:
            a, b, yr = int(m_slash.group(1)), int(m_slash.group(2)), int(m_slash.group(3))
            month, day = (b, a) if a > 12 else (a, b)
            try:
                return datetime.date(yr, month, day).isoformat()
            except ValueError:
                pass
        # Month name + day (e.g. Dec 15, December 15, 2026)
        months = {
            "jan": 1, "january": 1, "feb": 2, "february": 2, "mar": 3, "march": 3,
            "apr": 4, "april": 4, "may": 5, "jun": 6, "june": 6, "jul": 7, "july": 7,
            "aug": 8, "august": 8, "sep": 9, "sept": 9, "september": 9, "oct": 10, "october": 10,
            "nov": 11, "november": 11, "dec": 12, "december": 12,
        }
        m_mon = re.search(r"\b([a-zA-Z]{3,9})\s+(\d{1,2})(?:,?\s*(20\d{2}))?\b", snippet)
        if m_mon and m_mon.group(1).lower() in months:
            mon = months[m_mon.group(1).lower()]
            day = int(m_mon.group(2))
            yr = int(m_mon.group(3)) if m_mon.group(3) else today.year
            try:
                return datetime.date(yr, mon, day).isoformat()
            except ValueError:
                pass
        low = snippet.lower()
        if "today" in low:
            return today.isoformat()
        if "tomorrow" in low:
            return (today + datetime.timedelta(days=1)).isoformat()
        m_days = re.search(r"\bin\s+(\d+)\s+days?\b", low)
        if m_days:
            return (today + datetime.timedelta(days=int(m_days.group(1)))).isoformat()
        return (today + datetime.timedelta(days=3)).isoformat()

    global_course = _detect_course(cleaned_text)
    global_due = _detect_due_date(cleaned_text)
    global_prio = _detect_priority(cleaned_text)

    # Filter out pure greeting/signature lines when multi-line
    action_lines = [
        ln for ln in lines
        if len(ln) >= 6 and not re.match(r"^(dear|hi|hello|regards|thanks|thank you|sincerely|subject:?\s*$)", ln, re.I)
    ]
    if not action_lines:
        action_lines = [lines[0]]

    # Produce a single clean task when short notice, or up to 3 when bulleted action items exist
    candidates = action_lines[:3] if len(action_lines) > 1 and any(w in cleaned_text for w in ("\n-", "\n*", "\n1.", "\n2.")) else [action_lines[0]]

    extracted: List[Dict[str, Any]] = []
    for cand in candidates:
        title = re.sub(r"^subject:\s*", "", cand, flags=re.I).strip()
        if len(title) > 120:
            title = title[:117].rstrip() + "..."
        c_obj = _detect_course(cand) or global_course
        prio = _detect_priority(cand)
        if prio == "medium":
            prio = global_prio
        due = _detect_due_date(cand) or global_due
        extracted.append({
            "title": title,
            "course_id": c_obj.id if c_obj else None,
            "course_code": c_obj.code if c_obj else None,
            "priority": prio,
            "due_date": due,
            "description": cleaned_text[:400],
        })
    return extracted


@app.post("/api/tasks/extract-from-notice", response_model=s.NoticeExtractResponse)
def extract_tasks_from_notice(
    payload: s.NoticeExtractRequest,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db),
):
    courses = (
        db.query(m.Course).all()
        if _is_admin_or_head(current_user)
        else db.query(m.Course).filter(m.Course.faculty_id == current_user.id).all()
    )
    course_codes = [c.code for c in courses]
    course_by_code = {re.sub(r"\s+", "", c.code.lower()): c for c in courses}

    # Try live LLM first if API key is configured, otherwise fall back deterministically
    llm_tasks: Optional[List[Dict[str, Any]]] = None
    gemini_key = os.getenv("GEMINI_API_KEY", "").strip()
    openai_key = os.getenv("OPENAI_API_KEY", "").strip()
    if gemini_key or openai_key:
        sys_prompt = (
            "Extract actionable faculty tasks from the given notice/email. "
            f"Available course codes: {', '.join(course_codes) or 'None'}. "
            f"Today's date is {datetime.date.today().isoformat()}. "
            "Return ONLY valid JSON: "
            '{"tasks": [{"title": "...", "course_code": "SE 331 or null", "priority": "low|medium|high|urgent", "due_date": "YYYY-MM-DD or null", "description": "..."}]}'
        )
        raw = ai_service._try_llm_call(sys_prompt, [{"role": "user", "content": payload.text}])
        if raw:
            try:
                clean_raw = re.sub(r"^```(?:json)?\s*|\s*```$", "", raw.strip(), flags=re.IGNORECASE)
                parsed = json.loads(clean_raw)
                items = parsed.get("tasks") if isinstance(parsed, dict) else parsed
                if isinstance(items, list) and items:
                    llm_tasks = []
                    for it in items[:5]:
                        cc_raw = str(it.get("course_code") or "").strip()
                        c_obj = course_by_code.get(re.sub(r"\s+", "", cc_raw.lower())) if cc_raw else None
                        prio = str(it.get("priority") or "medium").lower()
                        if prio not in {"low", "medium", "high", "urgent"}:
                            prio = "medium"
                        llm_tasks.append({
                            "title": str(it.get("title") or "Follow up notice")[:140],
                            "course_id": c_obj.id if c_obj else None,
                            "course_code": c_obj.code if c_obj else None,
                            "priority": prio,
                            "due_date": it.get("due_date"),
                            "description": str(it.get("description") or payload.text[:300]),
                        })
            except Exception:
                llm_tasks = None

    if llm_tasks:
        return {"source": "llm", "tasks": llm_tasks}

    return {
        "source": "deterministic",
        "tasks": _deterministic_extract_tasks_from_notice(payload.text, courses),
    }


@app.get("/api/tasks/auto-suggest/preview", response_model=s.SmartSuggestPreviewResponse)
def preview_auto_suggest_tasks(
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db),
):
    """Return interactive live suggestions from Critical/Warning students, pending tickets, booked counselling, and missing marks."""
    task_q = db.query(m.FacultyTask).filter(m.FacultyTask.status.in_(["todo", "in_progress"]))
    if not _is_admin_or_head(current_user):
        task_q = task_q.filter(m.FacultyTask.faculty_id == current_user.id)
    existing_titles = {t.title.strip().lower() for t in task_q.all()}

    courses = (
        db.query(m.Course).all()
        if _is_admin_or_head(current_user)
        else db.query(m.Course).filter(m.Course.faculty_id == current_user.id).all()
    )
    today = datetime.date.today()
    suggestions: List[Dict[str, Any]] = []

    for course in courses:
        warnings = compute_warnings(db, course.id)
        crit = [w for w in warnings if w.get("level") == "critical"]
        warn = [w for w in warnings if w.get("level") == "warning"]

        if crit:
            title = f"Intervene: {len(crit)} Critical Student(s) in {course.code}"
            if title.lower() not in existing_titles:
                names = ", ".join(f"{cs['name']} ({cs['student_code']})" for cs in crit[:3])
                suggestions.append({
                    "suggestion_key": f"crit_{course.id}",
                    "category": "CRITICAL STUDENTS",
                    "title": title,
                    "course_id": course.id,
                    "course_code": course.code,
                    "priority": "urgent",
                    "due_date": (today + datetime.timedelta(days=2)).isoformat(),
                    "description": f"{len(crit)} critical student(s) in {course.code}: {names}. Schedule counselling and remediation.",
                })

        if warn:
            title = f"Check-in: {len(warn)} Warning Student(s) in {course.code}"
            if title.lower() not in existing_titles:
                names = ", ".join(f"{ws['name']} ({ws['student_code']})" for ws in warn[:3])
                suggestions.append({
                    "suggestion_key": f"warn_{course.id}",
                    "category": "WARNING STUDENTS",
                    "title": title,
                    "course_id": course.id,
                    "course_code": course.code,
                    "priority": "high",
                    "due_date": (today + datetime.timedelta(days=4)).isoformat(),
                    "description": f"{len(warn)} warning student(s) in {course.code}: {names}. Send early warning follow-up.",
                })

        pending_reqs = db.query(m.AcademicRequest).filter(
            m.AcademicRequest.course_id == course.id,
            m.AcademicRequest.status == "pending",
        ).all()
        if pending_reqs:
            title = f"Review {len(pending_reqs)} Pending Ticket(s) for {course.code}"
            if title.lower() not in existing_titles:
                suggestions.append({
                    "suggestion_key": f"req_{course.id}",
                    "category": "PENDING TICKETS",
                    "title": title,
                    "course_id": course.id,
                    "course_code": course.code,
                    "priority": "high",
                    "due_date": (today + datetime.timedelta(days=2)).isoformat(),
                    "description": f"{len(pending_reqs)} pending support ticket(s) in {course.code} awaiting faculty response.",
                })

    # Booked counselling appointments awaiting confirmation/prep
    appt_q = db.query(m.CounsellingAppointment).filter(m.CounsellingAppointment.status == "booked")
    if not _is_admin_or_head(current_user):
        appt_q = appt_q.filter(m.CounsellingAppointment.faculty_id == current_user.id)
    booked_appts = appt_q.all()
    if booked_appts:
        title = f"Confirm & Prepare {len(booked_appts)} Booked Counselling Session(s)"
        if title.lower() not in existing_titles:
            first_cid = courses[0].id if courses else None
            first_code = courses[0].code if courses else None
            suggestions.append({
                "suggestion_key": f"appt_{current_user.id}",
                "category": "BOOKED COUNSELLING",
                "title": title,
                "course_id": first_cid,
                "course_code": first_code,
                "priority": "medium",
                "due_date": str(booked_appts[0].appointment_date),
                "description": f"{len(booked_appts)} booked student counselling session(s) awaiting approval/review.",
            })

    return {"suggestions": suggestions}

# --- Class Schedules Endpoints ---

@app.get("/api/schedules", response_model=List[s.ClassScheduleOut])
def get_class_schedules(
    day_of_week: Optional[str] = None,
    course_id: Optional[int] = None,
    faculty_id: Optional[int] = None,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    query = db.query(m.ClassSchedule)
    if faculty_id is not None:
        query = query.filter(m.ClassSchedule.faculty_id == faculty_id)
    elif (current_user.role or "").lower() == "faculty":
        query = query.filter(m.ClassSchedule.faculty_id == current_user.id)

    if day_of_week:
        query = query.filter(m.ClassSchedule.day_of_week.ilike(day_of_week.strip()))
    if course_id:
        query = query.filter(m.ClassSchedule.course_id == course_id)

    schedules = query.order_by(m.ClassSchedule.day_of_week, m.ClassSchedule.start_time).all()
    results = [format_class_schedule(cs) for cs in schedules]

    # Auto-sync active weekly counselling slots & approved counselling appointments (when not filtering by a specific course_id)
    if course_id is None:
        slot_q = db.query(m.CounsellingSlot).filter(m.CounsellingSlot.is_active == True)
        appt_q = db.query(m.CounsellingAppointment).filter(m.CounsellingAppointment.status == "approved")

        if faculty_id is not None:
            slot_q = slot_q.filter(m.CounsellingSlot.faculty_id == faculty_id)
            appt_q = appt_q.filter(m.CounsellingAppointment.faculty_id == faculty_id)
        elif (current_user.role or "").lower() == "faculty":
            slot_q = slot_q.filter(m.CounsellingSlot.faculty_id == current_user.id)
            appt_q = appt_q.filter(m.CounsellingAppointment.faculty_id == current_user.id)

        if day_of_week:
            slot_q = slot_q.filter(m.CounsellingSlot.day_of_week.ilike(day_of_week.strip()))

        for cs_slot in slot_q.all():
            results.append({
                "id": -cs_slot.id,
                "faculty_id": cs_slot.faculty_id,
                "faculty_name": cs_slot.faculty.name if cs_slot.faculty else None,
                "course_id": 0,
                "course_code": "COUNSELLING",
                "course_name": "Weekly Counselling Slot",
                "day_of_week": cs_slot.day_of_week,
                "start_time": cs_slot.start_time,
                "end_time": cs_slot.end_time,
                "room": cs_slot.room_or_link,
                "class_type": "counselling",
                "created_at": cs_slot.created_at,
                "is_synced_counselling": True,
                "sync_source": "counselling_slot",
                "student_name": None,
                "appointment_date": None,
            })

        for appt in appt_q.all():
            appt_day = appt.slot.day_of_week if appt.slot else appt.appointment_date.strftime("%A")
            if day_of_week and appt_day.lower() != day_of_week.strip().lower():
                continue
            stu_name = appt.student.name if appt.student else "Student"
            results.append({
                "id": -(100000 + appt.id),
                "faculty_id": appt.faculty_id,
                "faculty_name": appt.faculty.name if appt.faculty else None,
                "course_id": 0,
                "course_code": "COUNSELLING",
                "course_name": f"{stu_name} — {appt.topic}",
                "day_of_week": appt_day,
                "start_time": appt.slot.start_time if appt.slot else "",
                "end_time": appt.slot.end_time if appt.slot else "",
                "room": appt.slot.room_or_link if appt.slot else "Office",
                "class_type": "counselling",
                "created_at": appt.created_at,
                "is_synced_counselling": True,
                "sync_source": "counselling_appointment",
                "student_name": stu_name,
                "appointment_date": str(appt.appointment_date),
            })

    return results

@app.post("/api/schedules", response_model=s.ClassScheduleOut, status_code=status.HTTP_201_CREATED)
def create_class_schedule(
    payload: s.ClassScheduleCreate,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    course = db.get(m.Course, payload.course_id)
    if not course:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found.")
    if course.faculty_id != current_user.id and current_user.role != "dept_head":
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You do not own this course.")

    # Time validation
    new_start = parse_time_to_minutes(payload.start_time)
    new_end = parse_time_to_minutes(payload.end_time)
    if new_start >= new_end:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Invalid schedule times: Start time ({payload.start_time}) must be earlier than end time ({payload.end_time})."
        )

    # Conflict detection: check overlapping schedule for same faculty on same day_of_week
    existing_schedules = db.query(m.ClassSchedule).filter(
        m.ClassSchedule.faculty_id == current_user.id,
        m.ClassSchedule.day_of_week == payload.day_of_week
    ).all()

    for ex in existing_schedules:
        try:
            ex_start = parse_time_to_minutes(ex.start_time)
            ex_end = parse_time_to_minutes(ex.end_time)
            if max(new_start, ex_start) < min(new_end, ex_end):
                course_code = ex.course.code if ex.course else "another course"
                raise HTTPException(
                    status_code=status.HTTP_409_CONFLICT,
                    detail=f"Time slot conflict: {payload.start_time} - {payload.end_time} overlaps with existing schedule for {course_code} ({ex.start_time} - {ex.end_time}) in {ex.room} on {payload.day_of_week}."
                )
        except ValueError:
            pass

    schedule = m.ClassSchedule(
        faculty_id=current_user.id,
        course_id=payload.course_id,
        day_of_week=payload.day_of_week,
        start_time=payload.start_time.strip(),
        end_time=payload.end_time.strip(),
        room=payload.room.strip(),
        class_type=payload.class_type
    )
    db.add(schedule)
    db.commit()
    db.refresh(schedule)

    log_audit(
        db,
        user_id=current_user.id,
        action="CREATE_CLASS_SCHEDULE",
        entity_type="class_schedule",
        entity_id=str(schedule.id),
        details=f'{{"course_id": {schedule.course_id}, "day": "{schedule.day_of_week}", "time": "{schedule.start_time} - {schedule.end_time}"}}'
    )
    db.commit()
    db.refresh(schedule)
    return format_class_schedule(schedule)

@app.delete("/api/schedules/{id}")
def delete_class_schedule(
    id: int,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    schedule = db.get(m.ClassSchedule, id)
    if not schedule:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Class schedule not found.")
    if schedule.faculty_id != current_user.id and current_user.role != "dept_head":
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot delete another faculty's routine.")

    sched_id = schedule.id
    db.delete(schedule)
    db.commit()

    log_audit(
        db,
        user_id=current_user.id,
        action="DELETE_CLASS_SCHEDULE",
        entity_type="class_schedule",
        entity_id=str(sched_id),
        details=f'{{"schedule_id": {sched_id}}}'
    )
    db.commit()
    return {"message": "Class schedule deleted successfully.", "id": sched_id}


# ============================================================================
# FR-07: AI ASSISTANT & ACADEMIC TEMPLATES GENERATOR
# ============================================================================

def _build_course_ai_context(course: m.Course, faculty: m.User, db: Session) -> dict:
    enrolled = db.query(m.Enrollment).filter_by(course_id=course.id).all()
    warnings = compute_warnings(db, course.id)
    critical_students = [w for w in warnings if w.get("level") == "critical"]
    warning_students = [w for w in warnings if w.get("level") == "warning"]
    safe_students = [w for w in warnings if w.get("level") in ("safe", "ok")]

    marks_list = [w["average_marks_pct"] for w in warnings if w.get("average_marks_pct") is not None]
    avg_marks = round(sum(marks_list) / len(marks_list), 1) if marks_list else 0.0

    pending_tasks = db.query(m.FacultyTask).filter(
        m.FacultyTask.course_id == course.id,
        m.FacultyTask.status.in_(["todo", "in_progress"])
    ).all()

    return {
        "course_id": course.id,
        "code": course.code,
        "name": course.name,
        "faculty_name": faculty.name,
        "total_enrolled": len(enrolled),
        "critical_count": len(critical_students),
        "warning_count": len(warning_students),
        "safe_count": len(safe_students),
        "avg_marks": avg_marks,
        "critical_students": [{"name": s["name"], "code": s["student_code"]} for s in critical_students],
        "warning_students": [{"name": s["name"], "code": s["student_code"]} for s in warning_students],
        "pending_tasks": [{"title": t.title, "priority": t.priority, "status": t.status} for t in pending_tasks]
    }


def format_ai_session(sess: m.AIChatSession) -> dict:
    return {
        "id": sess.id,
        "faculty_id": sess.faculty_id,
        "course_id": sess.course_id,
        "course_code": sess.course.code if sess.course else None,
        "course_name": sess.course.name if sess.course else None,
        "title": sess.title,
        "created_at": sess.created_at,
        "message_count": len(sess.messages) if sess.messages else 0
    }


def format_generated_template(tpl: m.GeneratedTemplate) -> dict:
    return {
        "id": tpl.id,
        "faculty_id": tpl.faculty_id,
        "course_id": tpl.course_id,
        "course_code": tpl.course.code if tpl.course else None,
        "course_name": tpl.course.name if tpl.course else None,
        "template_type": tpl.template_type,
        "title": tpl.title,
        "content": tpl.content,
        "created_at": tpl.created_at
    }


@app.get("/api/ai/sessions", response_model=List[s.AIChatSessionOut])
def get_ai_sessions(
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    sessions = (
        db.query(m.AIChatSession)
        .filter(m.AIChatSession.faculty_id == current_user.id)
        .order_by(m.AIChatSession.created_at.desc())
        .all()
    )
    return [format_ai_session(sess) for sess in sessions]


@app.get("/api/ai/sessions/{id}/messages", response_model=List[s.AIChatMessageOut])
def get_ai_session_messages(
    id: int,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    sess = db.get(m.AIChatSession, id)
    if not sess:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="AI chat session not found.")
    if sess.faculty_id != current_user.id and current_user.role != "dept_head":
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot view another faculty member's chat session.")
    return sess.messages


@app.delete("/api/ai/sessions/{id}")
def delete_ai_session(
    id: int,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    sess = db.get(m.AIChatSession, id)
    if not sess:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="AI chat session not found.")
    if sess.faculty_id != current_user.id and current_user.role != "dept_head":
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot delete another faculty member's chat session.")

    sess_id = sess.id
    db.delete(sess)
    db.commit()

    log_audit(
        db,
        user_id=current_user.id,
        action="DELETE_AI_SESSION",
        entity_type="ai_chat_session",
        entity_id=str(sess_id),
        details=f'{{"session_id": {sess_id}}}'
    )
    db.commit()
    return {"message": "Chat session deleted successfully.", "id": sess_id}


@app.post("/api/ai/chat", response_model=s.AIChatResponse)
def post_ai_chat(
    payload: s.AIChatRequest,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    # 1. Resolve or create chat session
    if payload.session_id:
        sess = db.get(m.AIChatSession, payload.session_id)
        if not sess:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="AI chat session not found.")
        if sess.faculty_id != current_user.id and current_user.role != "dept_head":
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot access another faculty's chat session.")
        if payload.course_id and not sess.course_id:
            sess.course_id = payload.course_id
            db.commit()
    else:
        title_snippet = payload.message.strip().split("\n")[0][:45]
        if len(payload.message.strip().split("\n")[0]) > 45:
            title_snippet += "..."
        sess = m.AIChatSession(
            faculty_id=current_user.id,
            course_id=payload.course_id,
            title=title_snippet or "New Conversation"
        )
        db.add(sess)
        db.commit()
        db.refresh(sess)

    # 2. Build live course context if course is associated
    course_context = None
    target_course_id = payload.course_id or sess.course_id
    if target_course_id:
        course = db.get(m.Course, target_course_id)
        if not course:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found.")
        if course.faculty_id != current_user.id and current_user.role != "dept_head":
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You are not assigned to this course.")
        course_context = _build_course_ai_context(course, current_user, db)

    # 3. Assemble message history
    history = [{"role": msg.role, "content": msg.content} for msg in sess.messages]
    history.append({"role": "user", "content": payload.message})

    # 4. Generate AI response
    assistant_reply = ai_service.generate_chat_response(history, course_context=course_context)

    # 5. Persist user and assistant messages
    user_msg = m.AIChatMessage(session_id=sess.id, role="user", content=payload.message)
    asst_msg = m.AIChatMessage(session_id=sess.id, role="assistant", content=assistant_reply)
    db.add(user_msg)
    db.add(asst_msg)
    db.commit()
    db.refresh(user_msg)
    db.refresh(asst_msg)

    # 6. Audit logging
    log_audit(
        db,
        user_id=current_user.id,
        action="AI_CHAT_MESSAGE",
        entity_type="ai_chat_session",
        entity_id=str(sess.id),
        details=f'{{"session_id": {sess.id}, "course_id": {target_course_id}}}'
    )
    db.commit()

    return {
        "session_id": sess.id,
        "user_message": user_msg,
        "assistant_message": asst_msg
    }


@app.post("/api/ai/templates/generate", response_model=s.GeneratedTemplateOut, status_code=status.HTTP_201_CREATED)
def generate_academic_template(
    payload: s.TemplateGenerateRequest,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    course_context = None
    if payload.course_id:
        course = db.get(m.Course, payload.course_id)
        if not course:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found.")
        if course.faculty_id != current_user.id and current_user.role != "dept_head":
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You are not assigned to this course.")
        course_context = _build_course_ai_context(course, current_user, db)

    generated = ai_service.generate_template(
        template_type=payload.template_type,
        topic_or_context=payload.topic_or_context,
        tone=payload.tone,
        course_context=course_context
    )

    tpl = m.GeneratedTemplate(
        faculty_id=current_user.id,
        course_id=payload.course_id,
        template_type=payload.template_type,
        title=generated["title"],
        content=generated["content"]
    )
    db.add(tpl)
    db.commit()
    db.refresh(tpl)

    log_audit(
        db,
        user_id=current_user.id,
        action="GENERATE_TEMPLATE",
        entity_type="generated_template",
        entity_id=str(tpl.id),
        details=f'{{"type": "{payload.template_type}", "course_id": {payload.course_id}}}'
    )
    db.commit()

    return format_generated_template(tpl)


@app.get("/api/ai/templates", response_model=List[s.GeneratedTemplateOut])
def get_generated_templates(
    course_id: Optional[int] = Query(None),
    template_type: Optional[str] = Query(None),
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    query = db.query(m.GeneratedTemplate).filter(m.GeneratedTemplate.faculty_id == current_user.id)
    if course_id is not None:
        query = query.filter(m.GeneratedTemplate.course_id == course_id)
    if template_type:
        query = query.filter(m.GeneratedTemplate.template_type == template_type.strip().lower())

    templates = query.order_by(m.GeneratedTemplate.created_at.desc()).all()
    return [format_generated_template(t) for t in templates]


@app.delete("/api/ai/templates/{id}")
def delete_generated_template(
    id: int,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    tpl = db.get(m.GeneratedTemplate, id)
    if not tpl:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Template not found.")
    if tpl.faculty_id != current_user.id and current_user.role != "dept_head":
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot delete another faculty's template.")

    tpl_id = tpl.id
    db.delete(tpl)
    db.commit()

    log_audit(
        db,
        user_id=current_user.id,
        action="DELETE_TEMPLATE",
        entity_type="generated_template",
        entity_id=str(tpl_id),
        details=f'{{"template_id": {tpl_id}}}'
    )
    db.commit()

    return {"message": "Template deleted successfully.", "id": tpl_id}


# ============================================================================
# FR-08: AUTOMATED RECOMMENDATION LETTER GENERATOR & VERIFICATION PORTAL
# ============================================================================

def format_recommendation(rec: m.RecommendationLetter, db: Session) -> dict:
    student = db.get(m.User, rec.student_id)
    faculty = db.get(m.User, rec.faculty_id)
    course = db.get(m.Course, rec.course_id) if rec.course_id else None
    
    st_code = None
    if student:
        st_record = db.query(m.Student).filter(
            (m.Student.email == student.email) | (m.Student.name == student.name)
        ).first()
        if st_record:
            st_code = st_record.student_code

    return {
        "id": rec.id,
        "verification_code": rec.verification_code,
        "student_id": rec.student_id,
        "student_name": student.name if student else "Student",
        "student_email": student.email if student else None,
        "student_code": st_code,
        "faculty_id": rec.faculty_id,
        "faculty_name": faculty.name if faculty else "Faculty Member",
        "faculty_email": faculty.email if faculty else None,
        "course_id": rec.course_id,
        "course_code": course.code if course else None,
        "course_name": course.name if course else None,
        "purpose": rec.purpose,
        "target_institution": rec.target_institution,
        "student_achievements": rec.student_achievements,
        "status": rec.status,
        "letter_content": rec.letter_content,
        "faculty_remarks": rec.faculty_remarks,
        "created_at": rec.created_at,
        "finalized_at": rec.finalized_at,
    }


def generate_unique_verification_code(db: Session) -> str:
    for _ in range(10):
        code = f"REC-DIU-{uuid.uuid4().hex[:8].upper()}"
        exists = db.query(m.RecommendationLetter).filter_by(verification_code=code).first()
        if not exists:
            return code
    return f"REC-DIU-{uuid.uuid4().hex[:10].upper()}"


def get_student_academic_records(db: Session, student_user: m.User, faculty_id: int, course_id: Optional[int] = None):
    st_record = db.query(m.Student).filter(
        (m.Student.email == student_user.email) | (m.Student.name == student_user.name)
    ).first()

    courses_info = []
    
    course_query = db.query(m.Course).filter(m.Course.faculty_id == faculty_id)
    if course_id:
        course_query = course_query.filter(m.Course.id == course_id)
    faculty_courses = course_query.all()

    if st_record:
        for c in faculty_courses:
            enrolled = db.query(m.Enrollment).filter_by(student_id=st_record.id, course_id=c.id).first()
            if enrolled:
                detail = compute_student_detail(db, c.id, st_record)
                pct = detail.get("percentage_so_far")
                danger = detail.get("danger_zone_status", "Safe")
                courses_info.append({
                    "code": c.code,
                    "name": c.name,
                    "percentage": pct if pct is not None else 85.0,
                    "status": "Safe / High Standing" if danger == "Safe" else f"Danger Zone: {danger}"
                })

    if not courses_info and faculty_courses:
        for c in faculty_courses[:2]:
            courses_info.append({
                "code": c.code,
                "name": c.name,
                "percentage": 85.0,
                "status": "High Standing"
            })

    return st_record, courses_info


def build_recommendation_pdf(rec: m.RecommendationLetter, db: Session) -> io.BytesIO:
    student = db.get(m.User, rec.student_id)
    faculty = db.get(m.User, rec.faculty_id)

    st_record = db.query(m.Student).filter(
        (m.Student.email == student.email) | (m.Student.name == student.name)
    ).first() if student else None
    student_code = st_record.student_code if st_record else "N/A"

    buffer = io.BytesIO()
    doc = SimpleDocTemplate(
        buffer,
        pagesize=letter,
        rightMargin=45,
        leftMargin=45,
        topMargin=45,
        bottomMargin=45
    )
    styles = getSampleStyleSheet()

    inst_title_style = ParagraphStyle(
        'InstTitle',
        parent=styles['Normal'],
        fontName='Helvetica-Bold',
        fontSize=15,
        leading=18,
        textColor=colors.HexColor('#0d3b66'),
        alignment=1
    )
    inst_sub_style = ParagraphStyle(
        'InstSub',
        parent=styles['Normal'],
        fontName='Helvetica',
        fontSize=9,
        leading=12,
        textColor=colors.HexColor('#4a5568'),
        alignment=1
    )
    doc_type_style = ParagraphStyle(
        'DocType',
        parent=styles['Normal'],
        fontName='Helvetica-Bold',
        fontSize=13,
        leading=16,
        textColor=colors.HexColor('#1a202c'),
        alignment=1,
        spaceAfter=6
    )
    badge_style = ParagraphStyle(
        'Badge',
        parent=styles['Normal'],
        fontName='Courier-Bold',
        fontSize=10,
        leading=12,
        textColor=colors.HexColor('#2b6cb0'),
        alignment=1
    )
    body_style = ParagraphStyle(
        'LetterBody',
        parent=styles['Normal'],
        fontName='Times-Roman',
        fontSize=10.5,
        leading=15,
        textColor=colors.HexColor('#2d3748'),
        spaceAfter=8
    )
    h3_style = ParagraphStyle(
        'LetterH3',
        parent=styles['Normal'],
        fontName='Helvetica-Bold',
        fontSize=11,
        leading=14,
        textColor=colors.HexColor('#0d3b66'),
        spaceBefore=6,
        spaceAfter=4
    )
    footer_style = ParagraphStyle(
        'FooterNotice',
        parent=styles['Normal'],
        fontName='Helvetica-Oblique',
        fontSize=8,
        leading=11,
        textColor=colors.HexColor('#718096')
    )

    story = []

    # DIU Header
    story.append(Paragraph("DAFFODIL INTERNATIONAL UNIVERSITY", inst_title_style))
    story.append(Spacer(1, 2))
    story.append(Paragraph("Faculty of Science & Information Technology | Department of Computer Science & Engineering", inst_sub_style))
    story.append(Paragraph("Daffodil Smart City, Birulia, Savar, Dhaka-1216 | Web: www.daffodilvarsity.edu.bd", inst_sub_style))
    story.append(Spacer(1, 8))
    story.append(HRFlowable(width="100%", thickness=1.5, color=colors.HexColor('#0d3b66'), spaceAfter=10))

    story.append(Paragraph("OFFICIAL INSTITUTIONAL LETTER OF RECOMMENDATION", doc_type_style))
    story.append(Paragraph(f"Official Verification Code: <b>{rec.verification_code or 'UNVERIFIED'}</b>", badge_style))
    story.append(Spacer(1, 10))

    date_str = rec.finalized_at.strftime("%B %d, %Y") if rec.finalized_at else datetime.date.today().strftime("%B %d, %Y")
    purpose_clean = rec.purpose.replace("_", " ").title()
    meta_data = [
        [
            Paragraph(f"<b>Student:</b> {html.escape(student.name if student else 'N/A')}", styles['Normal']),
            Paragraph(f"<b>Date:</b> {date_str}", styles['Normal'])
        ],
        [
            Paragraph(f"<b>Student ID:</b> {html.escape(student_code)}", styles['Normal']),
            Paragraph(f"<b>Purpose:</b> {html.escape(purpose_clean)}", styles['Normal'])
        ],
        [
            Paragraph(f"<b>Faculty Sponsor:</b> {html.escape(faculty.name if faculty else 'N/A')}", styles['Normal']),
            Paragraph(f"<b>Target:</b> {html.escape(rec.target_institution)}", styles['Normal'])
        ]
    ]
    meta_table = Table(meta_data, colWidths=[260, 260])
    meta_table.setStyle(TableStyle([
        ('BACKGROUND', (0, 0), (-1, -1), colors.HexColor('#f7fafc')),
        ('BOX', (0, 0), (-1, -1), 0.5, colors.HexColor('#e2e8f0')),
        ('INNERGRID', (0, 0), (-1, -1), 0.5, colors.HexColor('#edf2f7')),
        ('TOPPADDING', (0, 0), (-1, -1), 4),
        ('BOTTOMPADDING', (0, 0), (-1, -1), 4),
        ('LEFTPADDING', (0, 0), (-1, -1), 8),
        ('RIGHTPADDING', (0, 0), (-1, -1), 8),
    ]))
    story.append(meta_table)
    story.append(Spacer(1, 14))

    # Letter Body
    content = rec.letter_content or ""
    lines = content.split('\n')
    for raw_line in lines:
        line = raw_line.strip()
        if not line:
            continue
        if line.startswith("# ") or "DAFFODIL INTERNATIONAL UNIVERSITY" in line or line.startswith("---"):
            continue
        if line.startswith("### "):
            header_text = html.escape(line[4:].strip())
            header_text = re.sub(r'\*\*(.+?)\*\*', r'<b>\1</b>', header_text)
            story.append(Paragraph(header_text, h3_style))
        elif line.startswith("- "):
            bullet_text = html.escape(line[2:].strip())
            bullet_text = re.sub(r'\*\*(.+?)\*\*', r'<b>\1</b>', bullet_text)
            bullet_text = re.sub(r'\*(.+?)\*', r'<i>\1</i>', bullet_text)
            bullet_text = re.sub(r'`(.+?)`', r'<font name="Courier">\1</font>', bullet_text)
            story.append(Paragraph(f"• {bullet_text}", body_style))
        elif line.startswith("> "):
            quote_text = html.escape(line[2:].strip())
            quote_text = re.sub(r'\*\*(.+?)\*\*', r'<b>\1</b>', quote_text)
            story.append(Paragraph(f"<i>&ldquo;{quote_text}&rdquo;</i>", body_style))
        else:
            p_text = html.escape(line)
            p_text = re.sub(r'\*\*(.+?)\*\*', r'<b>\1</b>', p_text)
            p_text = re.sub(r'\*(.+?)\*', r'<i>\1</i>', p_text)
            p_text = re.sub(r'`(.+?)`', r'<font name="Courier">\1</font>', p_text)
            story.append(Paragraph(p_text, body_style))

    story.append(Spacer(1, 12))
    story.append(HRFlowable(width="100%", thickness=0.5, color=colors.HexColor('#cbd5e0'), spaceAfter=6))
    notice_text = (
        f"Official DIU Acadex Verification: This document can be verified for authenticity at the "
        f"Acadex Public Verification Portal using Verification Code: <b>{rec.verification_code}</b>."
    )
    story.append(Paragraph(notice_text, footer_style))

    doc.build(story)
    buffer.seek(0)
    return buffer


@app.post("/api/recommendations/request", response_model=s.RecommendationOut, status_code=status.HTTP_201_CREATED)
def request_recommendation_letter(
    payload: s.RecommendationRequestCreate,
    current_user: m.User = Depends(require_role("student")),
    db: Session = Depends(get_db)
):
    faculty = db.query(m.User).filter(m.User.id == payload.faculty_id).first()
    if not faculty or faculty.role != "faculty":
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Designated faculty member not found."
        )

    if payload.course_id:
        course = db.query(m.Course).filter(m.Course.id == payload.course_id).first()
        if not course:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Course not found."
            )

    code = generate_unique_verification_code(db)
    rec = m.RecommendationLetter(
        verification_code=code,
        student_id=current_user.id,
        faculty_id=payload.faculty_id,
        course_id=payload.course_id,
        purpose=payload.purpose,
        target_institution=payload.target_institution,
        student_achievements=payload.student_achievements,
        status="requested"
    )
    db.add(rec)
    db.commit()
    db.refresh(rec)

    # Trigger notification to faculty
    notif = m.Notification(
        user_id=faculty.id,
        title="New Recommendation Letter Request",
        message=f"{current_user.name} requested a recommendation letter for {payload.target_institution} ({payload.purpose.replace('_', ' ').title()}).",
        link="#recommendations",
        is_read=False
    )
    db.add(notif)

    # Log audit
    log_audit(
        db,
        user_id=current_user.id,
        action="CREATE_RECOMMENDATION_REQUEST",
        entity_type="recommendation_letter",
        entity_id=str(rec.id),
        details=f'{{"purpose": "{rec.purpose}", "target": "{rec.target_institution}", "faculty_id": {rec.faculty_id}}}'
    )
    db.commit()
    db.refresh(rec)

    return format_recommendation(rec, db)


@app.post("/api/recommendations/direct", response_model=s.RecommendationOut, status_code=status.HTTP_201_CREATED)
def direct_create_recommendation(
    payload: s.RecommendationDirectCreate,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    student = db.query(m.User).filter(m.User.id == payload.student_id).first()
    if not student or student.role != "student":
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Designated student not found."
        )

    code = generate_unique_verification_code(db)
    content = payload.letter_content

    if not content:
        st_record, courses_info = get_student_academic_records(db, student, current_user.id, payload.course_id)
        content = ai_service.generate_recommendation_letter(
            student_name=student.name,
            student_code=st_record.student_code if st_record else None,
            faculty_name=current_user.name,
            faculty_email=current_user.email,
            purpose=payload.purpose,
            target_institution=payload.target_institution,
            courses_info=courses_info,
            student_achievements=payload.student_achievements,
            verification_code=code
        )

    rec = m.RecommendationLetter(
        verification_code=code,
        student_id=student.id,
        faculty_id=current_user.id,
        course_id=payload.course_id,
        purpose=payload.purpose,
        target_institution=payload.target_institution,
        student_achievements=payload.student_achievements,
        status="draft",
        letter_content=content,
        faculty_remarks=payload.faculty_remarks
    )
    db.add(rec)
    db.commit()
    db.refresh(rec)

    log_audit(
        db,
        user_id=current_user.id,
        action="CREATE_RECOMMENDATION_DIRECT",
        entity_type="recommendation_letter",
        entity_id=str(rec.id),
        details=f'{{"student_id": {student.id}, "purpose": "{rec.purpose}"}}'
    )
    db.commit()
    db.refresh(rec)

    return format_recommendation(rec, db)


@app.get("/api/recommendations", response_model=List[s.RecommendationOut])
def list_recommendation_letters(
    status: Optional[str] = None,
    student_id: Optional[int] = None,
    faculty_id: Optional[int] = None,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    query = db.query(m.RecommendationLetter)

    if current_user.role == "student":
        query = query.filter(m.RecommendationLetter.student_id == current_user.id)
    elif current_user.role == "faculty":
        query = query.filter(m.RecommendationLetter.faculty_id == current_user.id)
    else:  # dept_head
        if student_id:
            query = query.filter(m.RecommendationLetter.student_id == student_id)
        if faculty_id:
            query = query.filter(m.RecommendationLetter.faculty_id == faculty_id)

    if status:
        query = query.filter(m.RecommendationLetter.status == status.strip().lower())

    recs = query.order_by(m.RecommendationLetter.created_at.desc()).all()
    return [format_recommendation(r, db) for r in recs]


@app.get("/api/recommendations/{id}", response_model=s.RecommendationOut)
def get_recommendation_letter(
    id: int,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    rec = db.get(m.RecommendationLetter, id)
    if not rec:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Recommendation letter not found.")

    if current_user.role == "student" and rec.student_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot view recommendation letters for other students.")
    if current_user.role == "faculty" and rec.faculty_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot view recommendation letters assigned to other faculty.")

    return format_recommendation(rec, db)


@app.post("/api/recommendations/{id}/draft", response_model=s.RecommendationOut)
def draft_recommendation_letter(
    id: int,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    rec = db.get(m.RecommendationLetter, id)
    if not rec:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Recommendation letter not found.")
    if current_user.role == "faculty" and rec.faculty_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot draft recommendations for other faculty.")

    student = db.get(m.User, rec.student_id)
    if not rec.verification_code:
        rec.verification_code = generate_unique_verification_code(db)

    st_record, courses_info = get_student_academic_records(db, student, rec.faculty_id, rec.course_id)
    content = ai_service.generate_recommendation_letter(
        student_name=student.name if student else "Student",
        student_code=st_record.student_code if st_record else None,
        faculty_name=current_user.name,
        faculty_email=current_user.email,
        purpose=rec.purpose,
        target_institution=rec.target_institution,
        courses_info=courses_info,
        student_achievements=rec.student_achievements,
        verification_code=rec.verification_code
    )

    rec.letter_content = content
    rec.status = "draft"
    db.commit()
    db.refresh(rec)

    log_audit(
        db,
        user_id=current_user.id,
        action="GENERATE_RECOMMENDATION_DRAFT",
        entity_type="recommendation_letter",
        entity_id=str(rec.id),
        details=f'{{"verification_code": "{rec.verification_code}"}}'
    )
    db.commit()
    db.refresh(rec)

    return format_recommendation(rec, db)


@app.post("/api/recommendations/generate", response_model=s.RecommendationOut)
def generate_recommendation_endpoint(
    payload: Optional[Dict[str, Any]] = None,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    if payload and "recommendation_id" in payload:
        rec_id = int(payload["recommendation_id"])
        return draft_recommendation_letter(rec_id, current_user, db)
    elif payload and "student_id" in payload:
        direct_payload = s.RecommendationDirectCreate(
            student_id=payload["student_id"],
            course_id=payload.get("course_id"),
            purpose=payload.get("purpose", "graduate_admission"),
            target_institution=payload.get("target_institution", "Academic Institution"),
            student_achievements=payload.get("student_achievements"),
            letter_content=payload.get("letter_content"),
            faculty_remarks=payload.get("faculty_remarks")
        )
        return direct_create_recommendation(direct_payload, current_user, db)
    else:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Provide recommendation_id or student_id.")


@app.patch("/api/recommendations/{id}", response_model=s.RecommendationOut)
def update_recommendation_letter(
    id: int,
    payload: s.RecommendationUpdate,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    rec = db.get(m.RecommendationLetter, id)
    if not rec:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Recommendation letter not found.")
    if current_user.role == "faculty" and rec.faculty_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot modify recommendations assigned to other faculty.")

    prev_status = rec.status
    if payload.letter_content is not None:
        rec.letter_content = payload.letter_content
    if payload.faculty_remarks is not None:
        rec.faculty_remarks = payload.faculty_remarks
    if payload.status is not None:
        rec.status = payload.status

    db.commit()
    db.refresh(rec)

    if rec.status == "rejected" and prev_status != "rejected":
        notif = m.Notification(
            user_id=rec.student_id,
            title="Recommendation Request Declined",
            message=f"{current_user.name} was unable to fulfill your recommendation request for {rec.target_institution}.",
            link="#recommendations",
            is_read=False
        )
        db.add(notif)

    log_audit(
        db,
        user_id=current_user.id,
        action="UPDATE_RECOMMENDATION",
        entity_type="recommendation_letter",
        entity_id=str(rec.id),
        details=f'{{"status": "{rec.status}"}}'
    )
    db.commit()
    db.refresh(rec)

    return format_recommendation(rec, db)


@app.post("/api/recommendations/{id}/finalize", response_model=s.RecommendationOut)
def finalize_recommendation_letter(
    id: int,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db)
):
    rec = db.get(m.RecommendationLetter, id)
    if not rec:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Recommendation letter not found.")
    if current_user.role == "faculty" and rec.faculty_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot finalize recommendations assigned to other faculty.")

    if not rec.letter_content or not rec.letter_content.strip():
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Cannot finalize a recommendation letter with empty content.")

    if not rec.verification_code:
        rec.verification_code = generate_unique_verification_code(db)

    rec.status = "finalized"
    rec.finalized_at = datetime.datetime.utcnow()
    db.commit()
    db.refresh(rec)

    notif = m.Notification(
        user_id=rec.student_id,
        title="Recommendation Letter Finalized",
        message=f"Your recommendation letter for {rec.target_institution} has been finalized by {current_user.name}. Verification code: {rec.verification_code}.",
        link="#recommendations",
        is_read=False
    )
    db.add(notif)

    log_audit(
        db,
        user_id=current_user.id,
        action="FINALIZE_RECOMMENDATION",
        entity_type="recommendation_letter",
        entity_id=str(rec.id),
        details=f'{{"verification_code": "{rec.verification_code}"}}'
    )
    db.commit()
    db.refresh(rec)

    return format_recommendation(rec, db)


@app.get("/api/recommendations/{id}/export")
def export_recommendation_letter(
    id: int,
    format: str = Query("pdf", description="Export format: pdf or txt"),
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db)
):
    rec = db.get(m.RecommendationLetter, id)
    if not rec:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Recommendation letter not found.")

    if current_user.role == "student" and rec.student_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot export recommendation letters of other students.")
    if current_user.role == "faculty" and rec.faculty_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: You cannot export recommendation letters of other faculty.")

    if rec.status != "finalized":
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Only finalized recommendation letters can be exported.")

    fmt = (format or "pdf").strip().lower()
    safe_code = rec.verification_code or f"REC-{rec.id}"

    if fmt == "txt":
        txt_bytes = (rec.letter_content or "").encode("utf-8")
        return StreamingResponse(
            io.BytesIO(txt_bytes),
            media_type="text/plain; charset=utf-8",
            headers={"Content-Disposition": f'attachment; filename="recommendation_{safe_code}.txt"'}
        )
    elif fmt == "pdf":
        pdf_buf = build_recommendation_pdf(rec, db)
        return StreamingResponse(
            pdf_buf,
            media_type="application/pdf",
            headers={"Content-Disposition": f'attachment; filename="recommendation_{safe_code}.pdf"'}
        )
    else:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="Invalid export format. Supported formats: pdf, txt")


@app.get("/api/recommendations/verify/{verification_code}", response_model=s.RecommendationVerifyOut)
def verify_recommendation_letter(
    verification_code: str,
    db: Session = Depends(get_db)
):
    clean_code = verification_code.strip()
    rec = db.query(m.RecommendationLetter).filter_by(verification_code=clean_code).first()
    if not rec or rec.status != "finalized":
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Invalid or unverified recommendation letter code."
        )

    student = db.get(m.User, rec.student_id)
    faculty = db.get(m.User, rec.faculty_id)
    course = db.get(m.Course, rec.course_id) if rec.course_id else None

    return {
        "valid": True,
        "verification_code": rec.verification_code,
        "student_name": student.name if student else "N/A",
        "faculty_name": faculty.name if faculty else "N/A",
        "course_name": course.name if course else None,
        "purpose": rec.purpose,
        "target_institution": rec.target_institution,
        "finalized_at": rec.finalized_at,
        "status": "finalized"
    }





# ============================================================================
# FR-02: Course Prerequisites & Intelligent Self-Registration
# ============================================================================

def _resolve_student_for_user(
    db: Session,
    user: m.User,
    create_if_missing: bool = False
) -> Optional[m.Student]:
    email_clean = (user.email or "").strip().lower()
    student = db.query(m.Student).filter(m.Student.email.ilike(email_clean)).first()
    if student or not create_if_missing:
        return student

    # Generate a unique student_code matching 241-35-XXX format
    suffix = 900 + user.id
    candidate_code = f"241-35-{suffix}"
    while db.query(m.Student).filter(m.Student.student_code == candidate_code).first():
        suffix += 1
        candidate_code = f"241-35-{suffix}"

    student = m.Student(
        student_code=candidate_code,
        name=user.name,
        email=email_clean
    )
    db.add(student)
    db.flush()
    return student


def _get_missing_prerequisites(
    db: Session,
    course: m.Course,
    student: Optional[m.Student]
) -> List[str]:
    missing: List[str] = []
    prereq_rows = (
        db.query(m.CoursePrerequisite)
        .filter(m.CoursePrerequisite.course_id == course.id)
        .all()
    )
    for link in prereq_rows:
        prereq_course = db.get(m.Course, link.prerequisite_course_id)
        if not prereq_course:
            continue
        if student is None:
            missing.append(prereq_course.code)
            continue

        enrolled = (
            db.query(m.Enrollment)
            .filter_by(student_id=student.id, course_id=prereq_course.id)
            .first()
        )
        if not enrolled:
            missing.append(prereq_course.code)
            continue

        has_marks = (
            db.query(m.Mark)
            .filter_by(student_id=student.id, course_id=prereq_course.id)
            .first()
        )
        if not has_marks:
            missing.append(prereq_course.code)
            continue

        detail = compute_student_detail(db, prereq_course.id, student)
        if (detail.get("percentage_so_far") or 0.0) < 40.0:
            missing.append(prereq_course.code)

    return missing


@app.post(
    "/api/courses/{course_id}/prerequisites",
    response_model=s.CoursePrerequisiteOut,
    status_code=status.HTTP_201_CREATED,
)
def add_course_prerequisite(
    course_id: int,
    payload: s.CoursePrerequisiteCreate,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db),
):
    course = db.get(m.Course, course_id)
    if not course:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    if current_user.role == "faculty" and course.faculty_id != current_user.id:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Access forbidden: you can only manage prerequisites for your own courses.",
        )

    if payload.prerequisite_course_id == course_id:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="A course cannot be a prerequisite of itself.",
        )

    prereq_course = db.get(m.Course, payload.prerequisite_course_id)
    if not prereq_course:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Prerequisite course not found",
        )

    existing = (
        db.query(m.CoursePrerequisite)
        .filter_by(course_id=course_id, prerequisite_course_id=prereq_course.id)
        .first()
    )
    if existing:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"{prereq_course.code} is already a prerequisite for {course.code}.",
        )

    link = m.CoursePrerequisite(
        course_id=course_id,
        prerequisite_course_id=prereq_course.id,
    )
    db.add(link)
    db.commit()
    db.refresh(link)

    log_audit(
        db,
        action="ADD_PREREQUISITE",
        entity_type="course",
        entity_id=course.id,
        user_id=current_user.id,
        details={
            "course_code": course.code,
            "prerequisite_course_id": prereq_course.id,
            "prerequisite_code": prereq_course.code,
        },
    )

    return {
        "id": link.id,
        "course_id": link.course_id,
        "prerequisite_course_id": prereq_course.id,
        "prerequisite_code": prereq_course.code,
        "prerequisite_name": prereq_course.name,
        "prerequisite_credits": prereq_course.credits,
    }


@app.delete("/api/courses/{course_id}/prerequisites/{prereq_id}")
def delete_course_prerequisite(
    course_id: int,
    prereq_id: int,
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db),
):
    course = db.get(m.Course, course_id)
    if not course:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    if current_user.role == "faculty" and course.faculty_id != current_user.id:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Access forbidden: you can only manage prerequisites for your own courses.",
        )

    link = (
        db.query(m.CoursePrerequisite)
        .filter_by(id=prereq_id, course_id=course_id)
        .first()
    )
    if not link:
        link = (
            db.query(m.CoursePrerequisite)
            .filter_by(course_id=course_id, prerequisite_course_id=prereq_id)
            .first()
        )
    if not link:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Course prerequisite not found",
        )

    prereq_course = db.get(m.Course, link.prerequisite_course_id)
    prereq_code = prereq_course.code if prereq_course else str(link.prerequisite_course_id)
    deleted_id = link.id

    db.delete(link)
    db.commit()

    log_audit(
        db,
        action="REMOVE_PREREQUISITE",
        entity_type="course",
        entity_id=course.id,
        user_id=current_user.id,
        details={
            "course_code": course.code,
            "prerequisite_id": deleted_id,
            "prerequisite_code": prereq_code,
        },
    )

    return {"message": f"Removed prerequisite {prereq_code} from {course.code}.", "deleted_id": deleted_id}


@app.get("/api/courses/catalog", response_model=List[s.CourseCatalogItemOut])
def get_course_catalog(
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    courses = db.query(m.Course).order_by(m.Course.code.asc()).all()
    student = _resolve_student_for_user(db, current_user) if current_user.role == "student" else None

    enrolled_course_ids = set()
    if student:
        enrolled_rows = db.query(m.Enrollment.course_id).filter_by(student_id=student.id).all()
        enrolled_course_ids = {r[0] for r in enrolled_rows}

    catalog = []
    for c in courses:
        faculty = db.get(m.User, c.faculty_id)
        prereq_links = (
            db.query(m.CoursePrerequisite)
            .filter(m.CoursePrerequisite.course_id == c.id)
            .all()
        )
        prereqs_out = []
        for link in prereq_links:
            pc = db.get(m.Course, link.prerequisite_course_id)
            if pc:
                prereqs_out.append({
                    "id": link.id,
                    "prerequisite_course_id": pc.id,
                    "code": pc.code,
                    "name": pc.name,
                    "credits": pc.credits,
                })

        if current_user.role == "student":
            is_enrolled = c.id in enrolled_course_ids
            missing = _get_missing_prerequisites(db, c, student)
            is_eligible = len(missing) == 0
        else:
            is_enrolled = False
            missing = []
            is_eligible = True

        catalog.append({
            "id": c.id,
            "code": c.code,
            "name": c.name,
            "credits": c.credits,
            "faculty_id": c.faculty_id,
            "faculty_name": faculty.name if faculty else "Faculty",
            "prerequisites": prereqs_out,
            "is_enrolled": is_enrolled,
            "is_eligible": is_eligible,
            "missing_prerequisites": missing,
        })

    return catalog


@app.post(
    "/api/courses/{course_id}/register",
    response_model=s.CourseRegistrationOut,
    status_code=status.HTTP_201_CREATED,
)
def register_student_in_course(
    course_id: int,
    current_user: m.User = Depends(require_role("student")),
    db: Session = Depends(get_db),
):
    course = db.get(m.Course, course_id)
    if not course:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    student = _resolve_student_for_user(db, current_user, create_if_missing=True)

    existing_enrollment = (
        db.query(m.Enrollment)
        .filter_by(student_id=student.id, course_id=course.id)
        .first()
    )
    if existing_enrollment:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail=f"You are already enrolled in {course.code}.",
        )

    missing_prereqs = _get_missing_prerequisites(db, course, student)
    if missing_prereqs:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Unmet prerequisite(s) for {course.code}: {', '.join(missing_prereqs)}. Minimum 40% standing required.",
        )

    enrollment = m.Enrollment(student_id=student.id, course_id=course.id)
    db.add(enrollment)

    notif = m.Notification(
        user_id=current_user.id,
        title=f"Course Registration Confirmed: {course.code}",
        message=f"You have successfully registered for {course.code} - {course.name} ({course.credits} credits).",
        link="#registration",
        is_read=False,
    )
    db.add(notif)
    db.commit()

    log_audit(
        db,
        action="STUDENT_SELF_REGISTER",
        entity_type="enrollment",
        entity_id=enrollment.id,
        user_id=current_user.id,
        details={
            "course_id": course.id,
            "course_code": course.code,
            "student_id": student.id,
            "student_code": student.student_code,
        },
    )

    return {
        "course_id": course.id,
        "course_code": course.code,
        "course_name": course.name,
        "credits": course.credits,
        "student_id": student.id,
        "student_code": student.student_code,
        "message": f"Successfully registered for {course.code} - {course.name}.",
    }


# ============================================================================
# PHASE 2: Automated Mark Sheet & Image-to-Student-Document Endpoints
# ============================================================================

@app.post("/api/courses/{course_id}/auto-upload-marks")
def auto_upload_marks(
    course_id: int,
    file: UploadFile = File(...),
    ocr_text: Optional[str] = Form(None),
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db),
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    if course.is_marks_locked:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Course marks are locked. Unlock marks before auto-uploading."
        )

    filename = file.filename or ""
    ext = filename.rsplit(".", 1)[-1].lower() if "." in filename else ""
    allowed_sheets = {"xlsx", "xls", "csv"}
    allowed_images = {"jpg", "jpeg", "png", "webp"}

    if ext not in allowed_sheets and ext not in allowed_images:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Unsupported file format. Upload .xlsx, .xls, .csv, .jpg, .jpeg, .png, or .webp."
        )

    raw_bytes = file.file.read(5 * 1024 * 1024 + 1)
    if len(raw_bytes) > 5 * 1024 * 1024:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail="File size exceeds the 5 MB limit."
        )

    if ext in allowed_sheets:
        source_type = "csv" if ext == "csv" else "excel"
        extracted_rows = parse_spreadsheet_bytes(raw_bytes, ext)
    else:
        source_type = "image_ai_ocr"
        mime_map = {
            "jpg": "image/jpeg",
            "jpeg": "image/jpeg",
            "png": "image/png",
            "webp": "image/webp",
        }
        try:
            extracted_rows = extract_marks_from_image_gemini(raw_bytes, mime_map[ext])
        except RuntimeError:
            if ocr_text and ocr_text.strip():
                extracted_rows = parse_ocr_text_fallback(ocr_text)
            else:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail="GEMINI_API_KEY is not configured for image OCR extraction. Set GEMINI_API_KEY in environment variables, provide structured OCR text fallback, or upload a .xlsx/.csv file."
                )

    if not extracted_rows:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="No student mark rows could be extracted from the uploaded file."
        )

    return process_auto_marks_upload(db, course, extracted_rows, source_type, current_user)


@app.get("/api/courses/{course_id}/marks/auto-upload-template")
def download_auto_upload_template(
    course_id: int,
    format: str = Query("xlsx", pattern="^(xlsx|csv)$"),
    current_user: m.User = Depends(require_role("faculty", "dept_head", "admin")),
    db: Session = Depends(get_db),
):
    course = db.get(m.Course, course_id)
    if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Course not found")

    enrollments = db.query(m.Enrollment).filter_by(course_id=course.id).all()
    headers = ["Student ID", "Student Name", "Email", "Mid", "Final", "Assignment", "Presentation", "Quiz", "Attendance"]
    rows = []
    for enr in enrollments:
        st = enr.student
        rows.append([st.student_code, st.name, st.email or "", 24, 34, 4.5, 7, 13, 6.5])
    if not rows:
        rows.append(["241-35-301", "Tanvir Rahman", "student@diu.edu.bd", 24, 34, 4.5, 7, 13, 6.5])

    safe_code = re.sub(r"[^a-zA-Z0-9_-]", "_", course.code)
    if format == "csv":
        buf = io.StringIO()
        writer = csv.writer(buf)
        writer.writerow(headers)
        writer.writerows(rows)
        return StreamingResponse(
            io.BytesIO(buf.getvalue().encode("utf-8")),
            media_type="text/csv",
            headers={"Content-Disposition": f'attachment; filename="{safe_code}_marks_template.csv"'},
        )

    wb = openpyxl.Workbook()
    ws = wb.active
    ws.title = "Marks Template"
    ws.append(headers)
    for r in rows:
        ws.append(r)
    out = io.BytesIO()
    wb.save(out)
    out.seek(0)
    return StreamingResponse(
        out,
        media_type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        headers={"Content-Disposition": f'attachment; filename="{safe_code}_marks_template.xlsx"'},
    )


def _resolve_and_authorize_student(
    db: Session,
    student_id: str,
    current_user: m.User,
) -> m.Student:
    role = (current_user.role or "").lower()
    student: Optional[m.Student] = None

    if student_id.strip().lower() == "me":
        student = _resolve_student_for_user(db, current_user, create_if_missing=(role == "student"))
    elif student_id.isdigit():
        student = db.get(m.Student, int(student_id))
        if not student:
            usr = db.get(m.User, int(student_id))
            if usr and (usr.role or "").lower() == "student":
                student = _resolve_student_for_user(db, usr, create_if_missing=False)
    else:
        student = db.query(m.Student).filter(m.Student.student_code == student_id.strip()).first()

    if not student:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Student not found")

    if role == "student":
        own_student = _resolve_student_for_user(db, current_user, create_if_missing=False)
        if not own_student or own_student.id != student.id:
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Students can only view their own academic document.")
    elif role == "faculty":
        faculty_course_ids = {c.id for c in db.query(m.Course).filter_by(faculty_id=current_user.id).all()}
        enrolled_cids = {e.course_id for e in db.query(m.Enrollment).filter_by(student_id=student.id).all()}
        if not (faculty_course_ids & enrolled_cids):
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden: student is not enrolled in any of your courses.")
    elif role not in ("dept_head", "admin"):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access forbidden.")

    return student


@app.get("/api/students/{student_id}/academic-document")
def get_student_academic_document(
    student_id: str,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    student = _resolve_and_authorize_student(db, student_id, current_user)
    return build_student_academic_document(db, student)


@app.get("/api/students/{student_id}/academic-document/pdf")
def download_student_academic_document_pdf(
    student_id: str,
    current_user: m.User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    student = _resolve_and_authorize_student(db, student_id, current_user)
    doc = build_student_academic_document(db, student)
    pdf_bytes = generate_academic_document_pdf(doc)
    safe_code = re.sub(r"[^a-zA-Z0-9_-]", "_", student.student_code)
    return StreamingResponse(
        io.BytesIO(pdf_bytes),
        media_type="application/pdf",
        headers={"Content-Disposition": f'attachment; filename="Acadex_Transcript_{safe_code}.pdf"'},
    )


@app.post("/api/admin/students", status_code=status.HTTP_201_CREATED)
def admin_create_student_with_auth(
    payload: s.AdminStudentCreate,
    current_user: m.User = Depends(require_role("dept_head", "admin", "faculty")),
    db: Session = Depends(get_db),
):
    """Atomic transaction: create student login User + Student profile + Course Enrollment."""
    email_clean = payload.email.lower().strip()
    code_clean = payload.student_code.strip()
    name_clean = payload.name.strip()

    if db.query(m.User).filter(m.User.email == email_clean).first():
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Email '{email_clean}' is already registered."
        )

    if db.query(m.Student).filter(m.Student.student_code == code_clean).first():
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Student ID '{code_clean}' already exists."
        )

    course = None
    if payload.course_id is not None:
        course = db.get(m.Course, payload.course_id)
        if not course or (course.faculty_id != current_user.id and not _is_admin_or_head(current_user)):
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Target course not found.")

    try:
        user = m.User(
            name=name_clean,
            email=email_clean,
            hashed_password=hash_password(payload.password),
            role="student",
        )
        db.add(user)
        db.flush()

        student = m.Student(
            student_code=code_clean,
            name=name_clean,
            email=email_clean,
        )
        db.add(student)
        db.flush()

        if course is not None:
            db.add(m.Enrollment(student_id=student.id, course_id=course.id))

        db.commit()
        db.refresh(user)
        db.refresh(student)
    except HTTPException:
        db.rollback()
        raise
    except Exception as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail=f"Failed to create student account: {str(exc)}"
        )

    log_audit(
        db,
        action="ADMIN_CREATE_STUDENT",
        entity_type="student",
        entity_id=student.id,
        user_id=current_user.id,
        details={
            "student_code": student.student_code,
            "email": email_clean,
            "course_id": course.id if course else None,
        },
    )

    return {
        "user_id": user.id,
        "student_id": student.id,
        "student_code": student.student_code,
        "name": student.name,
        "email": email_clean,
        "role": "student",
        "enrolled_course_id": course.id if course else None,
        "enrolled_course_code": course.code if course else None,
        "message": f"Created student login & profile for {student.name} ({student.student_code})"
        + (f" and enrolled in {course.code}." if course else "."),
    }


@app.get("/api/student/dashboard")
def get_student_dashboard(
    current_user: m.User = Depends(require_role("student")),
    db: Session = Depends(get_db),
):
    """Return enrolled courses, 6 mark categories (0/pending if missing), and risk status for logged-in student."""
    student = _resolve_student_for_user(db, current_user, create_if_missing=True)
    db.commit()
    return build_student_academic_document(db, student)


app.mount("/static", StaticFiles(directory=str(STATIC_DIR)), name="static")

@app.get("/")
def index():
    return FileResponse(str(STATIC_DIR / "index.html"))

@app.get("/login")
def login_page():
    return FileResponse(str(STATIC_DIR / "login.html"))

@app.get("/login.html")
def login_html():
    return FileResponse(str(STATIC_DIR / "login.html"))

@app.get("/register")
def register_page():
    return FileResponse(str(STATIC_DIR / "register.html"))
