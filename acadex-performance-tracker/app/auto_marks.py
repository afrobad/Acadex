"""Automated Mark Sheet & Image-to-Student-Document Engine (app/auto_marks.py).

Supports:
- .xlsx, .xls, .csv spreadsheet parsing
- .jpg, .jpeg, .png, .webp mark sheet image extraction via Gemini Vision API (with structured text fallback)
- Flexible header/column mapping for all 6 mandatory assessment categories:
  mid, final, assignment, presentation, quiz, attendance
- Auto-creation of missing AssessmentItem columns
- Transactional upsert of marks + MarksHistory audit trail
- Deterministic recalculation of Total, Weighted Percentage, Letter Grade, GPA, and Danger Zone status
- Live StudentDocument persistence + ReportLab official PDF transcript generation
"""

import io
import os
import re
import csv
import json
import base64
import datetime
from typing import Any, Dict, List, Optional, Tuple

import httpx
import openpyxl
from fastapi import HTTPException, status
from sqlalchemy.orm import Session
from reportlab.lib.pagesizes import letter
from reportlab.platypus import SimpleDocTemplate, Paragraph, Spacer, HRFlowable, Table, TableStyle
from reportlab.lib.styles import getSampleStyleSheet, ParagraphStyle
from reportlab.lib import colors

from . import models as m
from .tracker import compute_student_detail
from .audit import log_audit

# 6 mandatory assessment categories: external key -> (internal category, display name, default max_marks)
MANDATORY_CATEGORIES: Dict[str, Tuple[str, str, float]] = {
    "mid": ("midterm", "Midterm", 25.0),
    "final": ("final", "Final", 40.0),
    "assignment": ("assignment", "Assignment", 5.0),
    "presentation": ("presentation", "Presentation", 8.0),
    "quiz": ("quiz", "Quiz", 15.0),
    "attendance": ("attendance", "Attendance", 7.0),
}

INTERNAL_TO_EXTERNAL = {
    "midterm": "mid",
    "final": "final",
    "assignment": "assignment",
    "presentation": "presentation",
    "quiz": "quiz",
    "attendance": "attendance",
}

HEADER_ALIASES = {
    "student_id": {
        "id", "student id", "student_id", "studentid", "student code", "student_code",
        "studentcode", "code", "roll", "roll no", "roll_no", "matric", "reg no", "reg_no"
    },
    "student_name": {
        "name", "student name", "student_name", "studentname", "full name", "full_name", "fullname"
    },
    "email": {
        "email", "student email", "student_email", "e-mail", "mail"
    },
    "mid": {
        "mid", "midterm", "mid-term", "mid term", "mid_term", "mid marks", "midterm marks", "mid exam"
    },
    "final": {
        "final", "final exam", "final_exam", "final-exam", "final marks", "final term", "final-term"
    },
    "assignment": {
        "assignment", "assignments", "assign", "assgn", "hw", "homework", "assignment marks"
    },
    "presentation": {
        "presentation", "presentations", "pres", "pres.", "oral", "presentation marks"
    },
    "quiz": {
        "quiz", "quizzes", "qz", "quiz avg", "quiz_avg", "quiz marks", "class test", "ct"
    },
    "attendance": {
        "attendance", "att", "att.", "attend", "attendance marks"
    },
}


def _normalize_header(h: str) -> str:
    cleaned = re.sub(r"[^a-z0-9\s_.-]", "", (h or "").strip().lower())
    cleaned = re.sub(r"\s+", " ", cleaned).strip()
    return cleaned


def _map_header(raw_header: str) -> Optional[str]:
    norm = _normalize_header(raw_header)
    if not norm:
        return None
    for canonical, aliases in HEADER_ALIASES.items():
        if norm in aliases or norm.replace("_", " ") in aliases:
            return canonical
    # Substring fallback for headers like "Midterm (30)" or "Quiz / 15"
    norm_alpha = re.sub(r"[^a-z ]", " ", norm).strip()
    for canonical, aliases in HEADER_ALIASES.items():
        for alias in aliases:
            if len(alias) >= 3 and (norm_alpha == alias or norm_alpha.startswith(alias + " ")):
                return canonical
    return None


def _to_float_or_none(val: Any) -> Optional[float]:
    if val is None:
        return None
    if isinstance(val, (int, float)):
        return float(val)
    s = str(val).strip()
    if not s or s.lower() in {"-", "n/a", "na", "null", "none", "absent", "ab"}:
        return None
    # Handle "24/30" -> 24.0
    if "/" in s:
        s = s.split("/")[0].strip()
    return float(s)


def calculate_grade_and_gpa(percentage: float) -> Tuple[str, float]:
    """Standard DIU / 4.0 grading scale."""
    if percentage >= 80.0:
        return "A+", 4.00
    if percentage >= 75.0:
        return "A", 3.75
    if percentage >= 70.0:
        return "A-", 3.50
    if percentage >= 65.0:
        return "B+", 3.25
    if percentage >= 60.0:
        return "B", 3.00
    if percentage >= 55.0:
        return "B-", 2.75
    if percentage >= 50.0:
        return "C+", 2.50
    if percentage >= 45.0:
        return "C", 2.25
    if percentage >= 40.0:
        return "D", 2.00
    return "F", 0.00


def parse_spreadsheet_bytes(raw_bytes: bytes, ext: str) -> List[Dict[str, Any]]:
    """Parse .csv, .xlsx, or .xls bytes into normalized row dicts."""
    raw_rows: List[Dict[str, Any]] = []

    if ext == "csv":
        try:
            text = raw_bytes.decode("utf-8-sig")
        except UnicodeDecodeError:
            text = raw_bytes.decode("latin-1")
        reader = csv.DictReader(io.StringIO(text))
        for row in reader:
            if any(str(v or "").strip() for v in row.values()):
                raw_rows.append(dict(row))
    elif ext == "xlsx":
        wb = openpyxl.load_workbook(io.BytesIO(raw_bytes), data_only=True)
        sheet = wb.active
        all_rows = list(sheet.iter_rows(values_only=True))
        if not all_rows:
            return []
        headers = [str(c or "").strip() for c in all_rows[0]]
        for row in all_rows[1:]:
            if not any(c is not None and str(c).strip() != "" for c in row):
                continue
            row_dict = {}
            for idx, cell in enumerate(row):
                if idx < len(headers) and headers[idx]:
                    row_dict[headers[idx]] = cell
            raw_rows.append(row_dict)
    elif ext == "xls":
        try:
            import xlrd
            wb = xlrd.open_workbook(file_contents=raw_bytes)
            sheet = wb.sheet_by_index(0)
            if sheet.nrows == 0:
                return []
            headers = [str(sheet.cell_value(0, c) or "").strip() for c in range(sheet.ncols)]
            for r in range(1, sheet.nrows):
                row_vals = [sheet.cell_value(r, c) for c in range(sheet.ncols)]
                if not any(str(v or "").strip() != "" for v in row_vals):
                    continue
                row_dict = {headers[c]: row_vals[c] for c in range(sheet.ncols) if headers[c]}
                raw_rows.append(row_dict)
        except ImportError:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Legacy .xls support requires xlrd. Please install xlrd or save as .xlsx/.csv."
            )
    else:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Unsupported spreadsheet extension '.{ext}'."
        )

    normalized: List[Dict[str, Any]] = []
    for row in raw_rows:
        item: Dict[str, Any] = {
            "student_id": "",
            "student_name": "",
            "email": "",
            "mid": None,
            "final": None,
            "assignment": None,
            "presentation": None,
            "quiz": None,
            "attendance": None,
        }
        for k, v in row.items():
            canonical = _map_header(str(k))
            if not canonical:
                continue
            if canonical in ("student_id", "student_name", "email"):
                item[canonical] = str(v or "").strip()
            else:
                try:
                    item[canonical] = _to_float_or_none(v)
                except ValueError:
                    raise HTTPException(
                        status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                        detail=f"Invalid numeric value '{v}' in column '{k}'."
                    )
        if item["student_id"] or item["student_name"] or item["email"]:
            normalized.append(item)

    return normalized


def parse_ocr_text_fallback(ocr_text: str) -> List[Dict[str, Any]]:
    """Structured text/CSV fallback parser when GEMINI_API_KEY is not configured."""
    lines = [ln.strip() for ln in (ocr_text or "").splitlines() if ln.strip()]
    if not lines:
        return []
    # If comma or tab separated with header
    if "," in lines[0] or "\t" in lines[0]:
        sep = "\t" if "\t" in lines[0] and "," not in lines[0] else ","
        csv_text = "\n".join(line.replace("\t", ",") for line in lines) if sep == "\t" else "\n".join(lines)
        return parse_spreadsheet_bytes(csv_text.encode("utf-8"), "csv")
    return []


def extract_marks_from_image_gemini(raw_bytes: bytes, mime_type: str) -> List[Dict[str, Any]]:
    """Extract structured mark sheet rows from an image using Gemini Vision API."""
    api_key = os.getenv("GEMINI_API_KEY", "").strip()
    if not api_key:
        raise RuntimeError("GEMINI_API_KEY is not configured")

    b64_data = base64.b64encode(raw_bytes).decode("utf-8")
    prompt = (
        "You are an academic mark-sheet extraction engine. "
        "Extract every student row from this mark sheet image and return ONLY a valid JSON array "
        "of objects with these exact keys:\n"
        '[{"student_id": "string", "student_name": "string", "email": "string or null", '
        '"mid": number_or_null, "final": number_or_null, "assignment": number_or_null, '
        '"presentation": number_or_null, "quiz": number_or_null, "attendance": number_or_null}]\n'
        "Rules: Map Midterm/Mid-Term -> mid, Final Exam -> final, Assignment -> assignment, "
        "Presentation/Pres -> presentation, Quiz -> quiz, Attendance/Att -> attendance. "
        "If a cell is blank or missing, use null. Return ONLY raw JSON without markdown fences."
    )

    url = f"https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key={api_key}"
    payload = {
        "contents": [
            {
                "role": "user",
                "parts": [
                    {"text": prompt},
                    {"inline_data": {"mime_type": mime_type, "data": b64_data}},
                ],
            }
        ],
        "generationConfig": {
            "temperature": 0.1,
            "responseMimeType": "application/json",
        },
    }

    with httpx.Client(timeout=30.0) as client:
        resp = client.post(url, json=payload)
        if resp.status_code != 200:
            raise HTTPException(
                status_code=status.HTTP_502_BAD_GATEWAY,
                detail=f"Gemini Vision API error ({resp.status_code}): {resp.text[:200]}"
            )
        data = resp.json()

    candidates = data.get("candidates", [])
    if not candidates:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="Gemini Vision could not extract any content from the uploaded image."
        )
    parts = candidates[0].get("content", {}).get("parts", [])
    raw_text = parts[0].get("text", "") if parts else ""
    raw_text = re.sub(r"^```(?:json)?\s*|\s*```$", "", raw_text.strip(), flags=re.IGNORECASE)

    try:
        parsed = json.loads(raw_text)
    except json.JSONDecodeError as exc:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail=f"Gemini Vision returned invalid JSON: {exc}"
        )

    if isinstance(parsed, dict):
        parsed = parsed.get("rows") or parsed.get("students") or parsed.get("data") or []
    if not isinstance(parsed, list):
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="Gemini Vision response was not a JSON array of student rows."
        )

    normalized: List[Dict[str, Any]] = []
    for row in parsed:
        if not isinstance(row, dict):
            continue
        item = {
            "student_id": str(row.get("student_id") or row.get("id") or row.get("student_code") or "").strip(),
            "student_name": str(row.get("student_name") or row.get("name") or "").strip(),
            "email": str(row.get("email") or "").strip(),
        }
        for ext_key in MANDATORY_CATEGORIES:
            item[ext_key] = _to_float_or_none(row.get(ext_key))
        if item["student_id"] or item["student_name"] or item["email"]:
            normalized.append(item)
    return normalized


def _ensure_course_assessment_columns(db: Session, course_id: int) -> Tuple[Dict[str, float], List[str]]:
    """Ensure all 6 mandatory AssessmentPlan & AssessmentItem entries exist for the course."""
    plans = db.query(m.AssessmentPlan).filter_by(course_id=course_id).all()
    plan_map = {p.category.lower(): p.max_marks for p in plans}

    items = db.query(m.AssessmentItem).filter_by(course_id=course_id).all()
    existing_item_cats = {it.category.lower() for it in items}

    auto_created: List[str] = []
    for ext_key, (internal_cat, default_name, default_max) in MANDATORY_CATEGORIES.items():
        max_m = plan_map.get(internal_cat, default_max)
        if internal_cat not in plan_map:
            db.add(m.AssessmentPlan(course_id=course_id, category=internal_cat, max_marks=max_m))
            plan_map[internal_cat] = max_m
        if internal_cat not in existing_item_cats:
            db.add(m.AssessmentItem(
                course_id=course_id,
                name=default_name,
                category=internal_cat,
                max_marks=max_m,
            ))
            auto_created.append(default_name)

    db.flush()
    return plan_map, auto_created


def build_student_academic_document(db: Session, student: m.Student) -> Dict[str, Any]:
    """Compute live Academic Document / Transcript across all registered courses for a student."""
    enrollments = db.query(m.Enrollment).filter_by(student_id=student.id).all()
    courses_data: List[Dict[str, Any]] = []

    total_pct_sum = 0.0
    assessed_course_count = 0
    worst_danger = "safe"
    danger_rank = {"safe": 0, "ok": 0, "warning": 1, "critical": 2}

    for enr in enrollments:
        course = db.get(m.Course, enr.course_id)
        if not course:
            continue
        detail = compute_student_detail(db, course.id, student)
        comps = detail["components"]

        def _comp_summary(internal_cat: str) -> Dict[str, Any]:
            c = comps.get(internal_cat, {})
            return {
                "obtained": c.get("obtained_marks", 0.0),
                "max": c.get("max_marks", 0.0),
                "percentage": c.get("percentage"),
                "status": c.get("status", "pending"),
            }

        pct = detail.get("percentage_so_far", 0.0)
        grade, gpa = calculate_grade_and_gpa(pct) if detail.get("total_assessed_max", 0) > 0 else ("N/A", 0.0)
        if detail.get("total_assessed_max", 0) > 0:
            total_pct_sum += pct
            assessed_course_count += 1

        level = detail.get("level", "safe")
        if danger_rank.get(level, 0) > danger_rank.get(worst_danger, 0):
            worst_danger = level

        courses_data.append({
            "course_id": course.id,
            "course_code": course.code,
            "course_name": course.name,
            "credits": course.credits,
            "marks": {
                "mid": _comp_summary("midterm"),
                "final": _comp_summary("final"),
                "assignment": _comp_summary("assignment"),
                "presentation": _comp_summary("presentation"),
                "quiz": _comp_summary("quiz"),
                "attendance": _comp_summary("attendance"),
            },
            "total_obtained": detail.get("total_obtained", 0.0),
            "total_assessed_max": detail.get("total_assessed_max", 0.0),
            "total_plan_max": detail.get("total_plan_max", 100.0),
            "percentage": pct,
            "letter_grade": grade,
            "gpa": gpa,
            "danger_status": level,
            "danger_reasons": detail.get("reasons", []),
        })

    overall_pct = round(total_pct_sum / assessed_course_count, 2) if assessed_course_count > 0 else 0.0
    overall_grade, overall_gpa = calculate_grade_and_gpa(overall_pct) if assessed_course_count > 0 else ("N/A", 0.0)

    doc_record = db.query(m.StudentDocument).filter_by(student_id=student.id).first()
    last_updated = doc_record.updated_at.isoformat() if doc_record and doc_record.updated_at else datetime.datetime.utcnow().isoformat()

    return {
        "student_id": student.id,
        "student_code": student.student_code,
        "student_name": student.name,
        "student_email": student.email,
        "overall_percentage": overall_pct,
        "overall_gpa": overall_gpa,
        "overall_letter_grade": overall_grade,
        "overall_danger_status": worst_danger,
        "last_updated": last_updated,
        "last_source": doc_record.last_source if doc_record else "live",
        "courses": courses_data,
    }


def upsert_student_document(
    db: Session,
    student: m.Student,
    source_type: str,
    updated_by_user_id: Optional[int],
) -> Dict[str, Any]:
    """Recalculate and persist the student's StudentDocument record in SQLite."""
    doc_payload = build_student_academic_document(db, student)
    now = datetime.datetime.utcnow()
    doc_payload["last_updated"] = now.isoformat()
    doc_payload["last_source"] = source_type

    existing = db.query(m.StudentDocument).filter_by(student_id=student.id).first()
    if existing:
        existing.overall_percentage = doc_payload["overall_percentage"]
        existing.gpa = doc_payload["overall_gpa"]
        existing.letter_grade = doc_payload["overall_letter_grade"]
        existing.danger_status = doc_payload["overall_danger_status"]
        existing.document_json = json.dumps(doc_payload)
        existing.last_source = source_type
        existing.updated_by_user_id = updated_by_user_id
        existing.updated_at = now
    else:
        db.add(m.StudentDocument(
            student_id=student.id,
            overall_percentage=doc_payload["overall_percentage"],
            gpa=doc_payload["overall_gpa"],
            letter_grade=doc_payload["overall_letter_grade"],
            danger_status=doc_payload["overall_danger_status"],
            document_json=json.dumps(doc_payload),
            last_source=source_type,
            updated_by_user_id=updated_by_user_id,
            updated_at=now,
        ))
    db.flush()
    return doc_payload


def process_auto_marks_upload(
    db: Session,
    course: m.Course,
    extracted_rows: List[Dict[str, Any]],
    source_type: str,
    current_user: m.User,
) -> Dict[str, Any]:
    """Match registered students, auto-create missing assessment columns, upsert marks, and update StudentDocument."""
    enrollments = db.query(m.Enrollment).filter_by(course_id=course.id).all()
    by_code: Dict[str, m.Student] = {}
    by_email: Dict[str, m.Student] = {}
    by_name: Dict[str, m.Student] = {}

    for enr in enrollments:
        st = enr.student
        if st.student_code:
            by_code[st.student_code.strip().lower()] = st
        if st.email:
            by_email[st.email.strip().lower()] = st
        if st.name:
            by_name[re.sub(r"\s+", " ", st.name.strip().lower())] = st

    plan_map, auto_created = _ensure_course_assessment_columns(db, course.id)

    updated_students: List[Dict[str, Any]] = []
    unmatched_rows: List[Dict[str, Any]] = []

    try:
        for idx, row in enumerate(extracted_rows, start=1):
            raw_id = str(row.get("student_id") or "").strip()
            raw_email = str(row.get("email") or "").strip()
            raw_name = str(row.get("student_name") or "").strip()

            student: Optional[m.Student] = None
            if raw_id and raw_id.lower() in by_code:
                student = by_code[raw_id.lower()]
            elif raw_email and raw_email.lower() in by_email:
                student = by_email[raw_email.lower()]
            elif raw_name and re.sub(r"\s+", " ", raw_name.lower()) in by_name:
                student = by_name[re.sub(r"\s+", " ", raw_name.lower())]

            if not student:
                unmatched_rows.append({
                    "row_index": idx,
                    "student_id": raw_id,
                    "student_name": raw_name,
                    "email": raw_email,
                    "reason": "Student is not registered/enrolled in this course.",
                })
                continue

            # Capture old marks snapshot across the 6 categories
            old_detail = compute_student_detail(db, course.id, student)
            old_marks_snapshot = {
                ext_key: old_detail["components"][internal_cat]["obtained_marks"]
                if old_detail["components"][internal_cat]["status"] != "pending" else None
                for ext_key, (internal_cat, _, _) in MANDATORY_CATEGORIES.items()
            }

            # Upsert each provided mark category
            for ext_key, (internal_cat, default_name, default_max) in MANDATORY_CATEGORIES.items():
                val = row.get(ext_key)
                if val is None:
                    continue
                val_float = float(val)
                if val_float < 0:
                    raise HTTPException(
                        status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                        detail=f"Row {idx} ({student.student_code}): {default_name} mark ({val_float}) cannot be negative."
                    )

                cat_max = float(plan_map.get(internal_cat, default_max))
                if val_float > cat_max:
                    raise HTTPException(
                        status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                        detail=f"Row {idx} ({student.student_code}): {default_name} mark ({val_float}) exceeds course max ({cat_max})."
                    )

                existing_marks = (
                    db.query(m.Mark)
                    .filter(
                        m.Mark.student_id == student.id,
                        m.Mark.course_id == course.id,
                        m.Mark.category == internal_cat,
                    )
                    .all()
                )

                old_val = existing_marks[0].obtained if existing_marks else None
                if existing_marks:
                    # Keep a single consolidated mark for the category so compute_student_detail matches 1:1
                    primary = existing_marks[0]
                    primary.obtained = val_float
                    primary.total = cat_max
                    for extra in existing_marks[1:]:
                        db.delete(extra)
                else:
                    db.add(m.Mark(
                        student_id=student.id,
                        course_id=course.id,
                        category=internal_cat,
                        assessment=default_name,
                        obtained=val_float,
                        total=cat_max,
                    ))

                if old_val != val_float:
                    db.add(m.MarksHistory(
                        course_id=course.id,
                        student_id=student.id,
                        assessment=default_name,
                        category=internal_cat,
                        old_value=old_val,
                        new_value=val_float,
                        source=source_type,
                        user_id=current_user.id,
                    ))

            db.flush()

            # Recalculate student standing & update official StudentDocument
            new_detail = compute_student_detail(db, course.id, student)
            new_marks_snapshot = {
                ext_key: new_detail["components"][internal_cat]["obtained_marks"]
                if new_detail["components"][internal_cat]["status"] != "pending" else None
                for ext_key, (internal_cat, _, _) in MANDATORY_CATEGORIES.items()
            }
            pct = new_detail.get("percentage_so_far", 0.0)
            grade, gpa = calculate_grade_and_gpa(pct) if new_detail.get("total_assessed_max", 0) > 0 else ("N/A", 0.0)

            upsert_student_document(db, student, source_type, current_user.id)

            # Notify student user if linked
            if student.email:
                student_user = db.query(m.User).filter(m.User.email == student.email.lower().strip()).first()
                if student_user:
                    db.add(m.Notification(
                        user_id=student_user.id,
                        title=f"Marks & Academic Document Updated: {course.code}",
                        message=f"Your marks for {course.code} were auto-updated ({pct}% · Grade {grade}). View your Academic Document.",
                        link="#academic-document",
                        is_read=False,
                    ))

            updated_students.append({
                "student_id": student.id,
                "student_code": student.student_code,
                "student_name": student.name,
                "old_marks": old_marks_snapshot,
                "new_marks": new_marks_snapshot,
                "total_obtained": new_detail.get("total_obtained", 0.0),
                "total_assessed_max": new_detail.get("total_assessed_max", 0.0),
                "total_max": new_detail.get("total_plan_max", 100.0),
                "percentage": pct,
                "letter_grade": grade,
                "gpa": gpa,
                "danger_status": new_detail.get("level", "safe"),
            })

        db.commit()
    except HTTPException:
        db.rollback()
        raise
    except Exception as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
            detail=f"Auto-upload failed: {str(exc)}"
        )

    log_audit(
        db,
        action="AUTO_UPLOAD_MARKS",
        entity_type="course",
        entity_id=course.id,
        user_id=current_user.id,
        details={
            "course_code": course.code,
            "source_type": source_type,
            "updated_count": len(updated_students),
            "unmatched_count": len(unmatched_rows),
        },
    )

    return {
        "course_id": course.id,
        "course_code": course.code,
        "source_type": source_type,
        "auto_created_assessments": auto_created,
        "updated_count": len(updated_students),
        "updated_students": updated_students,
        "unmatched_count": len(unmatched_rows),
        "unmatched_rows": unmatched_rows,
        "message": f"Auto-updated {len(updated_students)} registered student(s) from {source_type}.",
    }


def generate_academic_document_pdf(doc: Dict[str, Any]) -> bytes:
    """Generate a clean official PDF transcript from a student's academic document dict."""
    buf = io.BytesIO()
    pdf = SimpleDocTemplate(buf, pagesize=letter, topMargin=42, bottomMargin=42, leftMargin=42, rightMargin=42)
    styles = getSampleStyleSheet()

    title_style = ParagraphStyle(
        "AcadexDocTitle", parent=styles["Heading1"],
        fontSize=16, textColor=colors.HexColor("#1e1b4b"), spaceAfter=4
    )
    sub_style = ParagraphStyle(
        "AcadexDocSub", parent=styles["Normal"],
        fontSize=9.5, textColor=colors.HexColor("#475569"), spaceAfter=10
    )
    cell_style = ParagraphStyle(
        "AcadexCell", parent=styles["Normal"],
        fontSize=8.5, leading=11
    )

    story = [
        Paragraph("ACADEX · OFFICIAL ACADEMIC PERFORMANCE DOCUMENT", title_style),
        Paragraph(
            f"Student: <b>{doc['student_name']}</b> ({doc['student_code']}) &nbsp;|&nbsp; "
            f"Overall Standing: <b>{doc['overall_percentage']}%</b> &nbsp;|&nbsp; "
            f"Grade: <b>{doc['overall_letter_grade']}</b> (GPA {doc['overall_gpa']:.2f}) &nbsp;|&nbsp; "
            f"Status: <b>{str(doc['overall_danger_status']).upper()}</b>",
            sub_style
        ),
        Paragraph(f"Last Auto-Updated: {doc['last_updated']} (Source: {doc['last_source']})", sub_style),
        HRFlowable(width="100%", thickness=1, color=colors.HexColor("#cbd5e1")),
        Spacer(1, 12),
    ]

    table_data = [[
        "Course", "Mid", "Final", "Assign.", "Pres.", "Quiz", "Att.", "Total", "%", "Grade", "Status"
    ]]

    def _fmt(comp: Dict[str, Any]) -> str:
        if comp.get("status") == "pending":
            return "-"
        return f"{comp.get('obtained', 0)}/{int(comp.get('max', 0))}"

    for c in doc.get("courses", []):
        m_dict = c["marks"]
        table_data.append([
            Paragraph(f"<b>{c['course_code']}</b><br/>{c['course_name'][:26]}", cell_style),
            _fmt(m_dict["mid"]),
            _fmt(m_dict["final"]),
            _fmt(m_dict["assignment"]),
            _fmt(m_dict["presentation"]),
            _fmt(m_dict["quiz"]),
            _fmt(m_dict["attendance"]),
            f"{c['total_obtained']}/{int(c['total_assessed_max'] or c['total_plan_max'])}",
            f"{c['percentage']}%",
            f"{c['letter_grade']} ({c['gpa']:.2f})",
            str(c["danger_status"]).upper(),
        ])

    if len(table_data) == 1:
        story.append(Paragraph("No registered courses found for this student.", styles["Normal"]))
    else:
        col_widths = [110, 42, 42, 42, 40, 40, 40, 54, 38, 46, 44]
        t = Table(table_data, colWidths=col_widths, repeatRows=1)
        t.setStyle(TableStyle([
            ("BACKGROUND", (0, 0), (-1, 0), colors.HexColor("#1e1b4b")),
            ("TEXTCOLOR", (0, 0), (-1, 0), colors.white),
            ("FONTNAME", (0, 0), (-1, 0), "Helvetica-Bold"),
            ("FONTSIZE", (0, 0), (-1, -1), 8),
            ("ALIGN", (1, 0), (-1, -1), "CENTER"),
            ("VALIGN", (0, 0), (-1, -1), "MIDDLE"),
            ("GRID", (0, 0), (-1, -1), 0.5, colors.HexColor("#cbd5e1")),
            ("ROWBACKGROUNDS", (0, 1), (-1, -1), [colors.white, colors.HexColor("#f8fafc")]),
            ("TOPPADDING", (0, 0), (-1, -1), 5),
            ("BOTTOMPADDING", (0, 0), (-1, -1), 5),
        ]))
        story.append(t)

    pdf.build(story)
    buf.seek(0)
    return buf.getvalue()
