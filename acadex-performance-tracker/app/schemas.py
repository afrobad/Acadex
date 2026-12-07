import re
import datetime
from pydantic import BaseModel, EmailStr, Field, field_validator, model_validator, ConfigDict
from typing import Optional

class UserRegister(BaseModel):
    name: str = Field(..., min_length=2, max_length=100, description="Full name of the faculty member")
    email: EmailStr = Field(..., description="Valid institutional or personal email")
    password: str = Field(..., description="Password (min 8 chars, 1 letter, 1 number)")
    role: str = Field(default="faculty", description="Role: faculty, dept_head, student")

    @field_validator("password")
    @classmethod
    def validate_password(cls, v: str) -> str:
        if len(v) < 8:
            raise ValueError("Password must be at least 8 characters long.")
        if not re.search(r"[a-zA-Z]", v):
            raise ValueError("Password must contain at least one letter.")
        if not re.search(r"\d", v):
            raise ValueError("Password must contain at least one number.")
        return v

    @field_validator("name")
    @classmethod
    def validate_name(cls, v: str) -> str:
        cleaned = v.strip()
        if len(cleaned) < 2:
            raise ValueError("Name must be at least 2 characters.")
        return cleaned

    @field_validator("role")
    @classmethod
    def validate_role(cls, v: str) -> str:
        allowed = {"faculty", "dept_head", "admin", "student"}
        cleaned = (v or "faculty").strip().lower()
        if cleaned not in allowed:
            raise ValueError(f"Role must be one of: {', '.join(sorted(allowed))}")
        return cleaned


class AdminStudentCreate(BaseModel):
    name: str = Field(..., min_length=2, max_length=100)
    email: EmailStr
    student_code: str = Field(..., min_length=2, max_length=40)
    password: str = Field(default="Password123", min_length=6, max_length=100)
    course_id: Optional[int] = None

class UserLogin(BaseModel):
    email: EmailStr
    password: str

class UserOut(BaseModel):
    id: int
    name: str
    email: str
    role: str

    model_config = ConfigDict(from_attributes=True)

class Token(BaseModel):
    access_token: str
    token_type: str = "bearer"
    user: UserOut

class AttendanceCreate(BaseModel):
    student_code: str = Field(..., min_length=1, description="Student code / ID")
    date: datetime.date = Field(..., description="Date of attendance")
    present: int = Field(default=1, ge=0, le=1, description="1 for present, 0 for absent")

    @field_validator("student_code")
    @classmethod
    def validate_student_code(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Student ID cannot be empty.")
        return cleaned

    @field_validator("date")
    @classmethod
    def validate_date(cls, v: datetime.date) -> datetime.date:
        if v > datetime.date.today():
            raise ValueError("Date cannot be in the future.")
        return v

class MarkCreate(BaseModel):
    student_code: str = Field(..., min_length=1, description="Student code / ID")
    category: str = Field(..., description="quiz, assignment, presentation, or midterm")
    assessment: str = Field(..., min_length=1, description="Assessment display name")
    obtained: float = Field(..., description="Obtained marks")
    total: float = Field(..., description="Total possible marks")

    @field_validator("student_code")
    @classmethod
    def validate_student_code(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Student ID cannot be empty.")
        return cleaned

    @field_validator("category")
    @classmethod
    def validate_category(cls, v: str) -> str:
        allowed = {"quiz", "assignment", "presentation", "midterm", "final"}
        cleaned = v.strip().lower()
        if cleaned not in allowed:
            raise ValueError(f"Category must be one of: {', '.join(sorted(allowed))}")
        return cleaned

    @field_validator("assessment")
    @classmethod
    def validate_assessment(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Assessment name cannot be empty.")
        return cleaned

    @field_validator("total")
    @classmethod
    def validate_total(cls, v: float) -> float:
        if v <= 0:
            raise ValueError("Total marks must be greater than 0.")
        return v

    @field_validator("obtained")
    @classmethod
    def validate_obtained(cls, v: float) -> float:
        if v < 0:
            raise ValueError("Obtained marks cannot be negative.")
        return v

    @model_validator(mode="after")
    def validate_obtained_vs_total(self):
        if self.obtained > self.total:
            raise ValueError(f"Obtained marks ({self.obtained}) cannot exceed total marks ({self.total}).")
        return self

ALLOWED_PLAN_CATEGORIES = {"quiz", "assignment", "midterm", "final", "presentation", "attendance"}

class BulkMarkItem(BaseModel):
    student_code: str = Field(..., min_length=1, description="Student code / ID")
    category: str = Field(..., description="quiz, assignment, presentation, midterm, attendance, or final")
    assessment: str = Field(..., min_length=1, description="Assessment display name")
    obtained: float = Field(..., description="Obtained marks")
    total: float = Field(..., description="Total possible marks")

    @field_validator("student_code")
    @classmethod
    def validate_student_code(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Student ID cannot be empty.")
        return cleaned

    @field_validator("category")
    @classmethod
    def validate_category(cls, v: str) -> str:
        cleaned = v.strip().lower()
        if cleaned not in ALLOWED_PLAN_CATEGORIES:
            raise ValueError(f"Category must be one of: {', '.join(sorted(ALLOWED_PLAN_CATEGORIES))}")
        return cleaned

    @field_validator("assessment")
    @classmethod
    def validate_assessment(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Assessment name cannot be empty.")
        return cleaned

    @field_validator("total")
    @classmethod
    def validate_total(cls, v: float) -> float:
        if v <= 0:
            raise ValueError("Total marks must be greater than 0.")
        return v

    @field_validator("obtained")
    @classmethod
    def validate_obtained(cls, v: float) -> float:
        if v < 0:
            raise ValueError("Obtained marks cannot be negative.")
        return v

    @model_validator(mode="after")
    def validate_obtained_vs_total(self):
        if self.obtained > self.total:
            raise ValueError(f"Obtained marks ({self.obtained}) cannot exceed total marks ({self.total}).")
        return self

class AssessmentPlanItem(BaseModel):
    category: str = Field(..., description="quiz, assignment, midterm, final, presentation, or attendance")
    max_marks: float = Field(..., ge=0, description="Maximum marks weight (must be >= 0)")

    @field_validator("category")
    @classmethod
    def validate_plan_category(cls, v: str) -> str:
        cleaned = v.strip().lower()
        if cleaned not in ALLOWED_PLAN_CATEGORIES:
            raise ValueError(f"Category must be one of: {', '.join(sorted(ALLOWED_PLAN_CATEGORIES))}")
        return cleaned

class AssessmentPlanResponse(BaseModel):
    course_id: int
    course_code: str
    items: list[AssessmentPlanItem]
    total_max_marks: float

class CourseCreate(BaseModel):
    code: str = Field(..., min_length=1, max_length=100, description="Course code (e.g. CSE 323)")
    name: str = Field(..., min_length=1, max_length=100, description="Course name (e.g. Operating Systems)")
    credits: int = Field(default=3, ge=1, le=6, description="Course credit hours")

    @field_validator("code")
    @classmethod
    def validate_code(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Course code cannot be empty.")
        if len(cleaned) > 100:
            raise ValueError("Course code cannot exceed 100 characters.")
        return cleaned

    @field_validator("name")
    @classmethod
    def validate_name(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Course name cannot be empty.")
        if len(cleaned) > 100:
            raise ValueError("Course name cannot exceed 100 characters.")
        return cleaned

class CourseOut(BaseModel):
    id: int
    code: str
    name: str
    credits: int = 3
    faculty_id: int

    model_config = ConfigDict(from_attributes=True)

class StudentEnroll(BaseModel):
    student_code: str = Field(..., description="Student code format like 241-35-101")
    name: str = Field(..., min_length=1, max_length=100, description="Student full name")
    email: EmailStr = Field(..., description="Student institutional or contact email")

    @field_validator("student_code")
    @classmethod
    def validate_student_code_format(cls, v: str) -> str:
        cleaned = v.strip()
        if not re.match(r"^\d{3}-\d{2}-\d{3}$", cleaned):
            raise ValueError("Student code must match format like 241-35-101 (e.g. 3 digits - 2 digits - 3 digits).")
        return cleaned

    @field_validator("name")
    @classmethod
    def validate_student_name(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Student name cannot be empty.")
        if len(cleaned) > 100:
            raise ValueError("Student name cannot exceed 100 characters.")
        return cleaned

class StudentEnrollOut(BaseModel):
    student_id: int
    student_code: str
    name: str
    email: Optional[str] = None
    course_id: int
    course_code: str
    message: str

class DangerZoneRuleOut(BaseModel):
    course_id: int
    quiz_limit: float
    midterm_limit: float
    class_limit: float
    max_possible: dict[str, float]

class DangerZoneRuleUpdate(BaseModel):
    quiz_limit: float = Field(..., ge=0, description="Quiz danger threshold")
    midterm_limit: float = Field(..., ge=0, description="Midterm danger threshold")
    class_limit: float = Field(..., ge=0, description="Class performance danger threshold")

class NotificationOut(BaseModel):
    id: int
    user_id: int
    title: str
    message: str
    link: Optional[str] = None
    is_read: bool
    created_at: datetime.datetime

    model_config = ConfigDict(from_attributes=True)

class NotificationCreate(BaseModel):
    user_id: int
    title: str
    message: str
    link: Optional[str] = None

class AuditLogOut(BaseModel):
    id: int
    user_id: Optional[int] = None
    action: str
    entity_type: str
    entity_id: Optional[str] = None
    details: Optional[str] = None
    created_at: datetime.datetime

    model_config = ConfigDict(from_attributes=True)

# ============================================================================
# FR-04: Assessment Items, Marks History, Upload Preview & Change Requests
# ============================================================================

class AssessmentItemCreate(BaseModel):
    name: str = Field(..., min_length=1, max_length=100, description="Assessment display name (e.g. Quiz 3)")
    category: str = Field(..., description="quiz, assignment, midterm, final, presentation, attendance")
    max_marks: float = Field(..., gt=0, description="Maximum marks (must be > 0)")
    due_date: Optional[datetime.date] = None

    @field_validator("name")
    @classmethod
    def validate_name(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Item name cannot be empty.")
        return cleaned

    @field_validator("category")
    @classmethod
    def validate_category(cls, v: str) -> str:
        cleaned = v.strip().lower()
        if cleaned not in ALLOWED_PLAN_CATEGORIES:
            raise ValueError(f"Category must be one of: {', '.join(sorted(ALLOWED_PLAN_CATEGORIES))}")
        return cleaned

class AssessmentItemUpdate(BaseModel):
    name: Optional[str] = None
    category: Optional[str] = None
    max_marks: Optional[float] = None
    due_date: Optional[datetime.date] = None

    @field_validator("category")
    @classmethod
    def validate_category(cls, v: Optional[str]) -> Optional[str]:
        if v is not None:
            cleaned = v.strip().lower()
            if cleaned not in ALLOWED_PLAN_CATEGORIES:
                raise ValueError(f"Category must be one of: {', '.join(sorted(ALLOWED_PLAN_CATEGORIES))}")
            return cleaned
        return v

    @field_validator("max_marks")
    @classmethod
    def validate_max_marks(cls, v: Optional[float]) -> Optional[float]:
        if v is not None and v <= 0:
            raise ValueError("Max marks must be greater than 0.")
        return v

class AssessmentItemOut(BaseModel):
    id: int
    course_id: int
    name: str
    category: str
    max_marks: float
    due_date: Optional[datetime.date] = None
    created_at: datetime.datetime

    model_config = ConfigDict(from_attributes=True)

class AssessmentItemsListResponse(BaseModel):
    course_id: int
    course_code: str
    items: list[AssessmentItemOut]
    total_max_marks: float
    is_plan_100: bool
    warning_note: Optional[str] = None

class MarksHistoryOut(BaseModel):
    id: int
    course_id: int
    student_id: int
    student_code: Optional[str] = None
    student_name: Optional[str] = None
    assessment: str
    category: str
    old_value: Optional[float] = None
    new_value: float
    source: str
    user_id: Optional[int] = None
    created_at: datetime.datetime

    model_config = ConfigDict(from_attributes=True)

class MarkChangeRequestCreate(BaseModel):
    student_code: str = Field(..., min_length=1)
    category: str = Field(..., min_length=1)
    assessment: str = Field(..., min_length=1)
    new_value: float = Field(..., ge=0)
    reason: str = Field(..., min_length=3, description="Mandatory explanation for changing locked mark")

class MarkChangeRequestReview(BaseModel):
    review_reason: str = Field(..., min_length=1, description="Mandatory note or reason for decision")

class MarkChangeRequestOut(BaseModel):
    id: int
    course_id: int
    faculty_id: int
    faculty_name: Optional[str] = None
    student_id: int
    student_code: Optional[str] = None
    student_name: Optional[str] = None
    category: str
    assessment: str
    old_value: Optional[float] = None
    new_value: float
    reason: str
    status: str
    reviewer_id: Optional[int] = None
    review_reason: Optional[str] = None
    reviewed_at: Optional[datetime.datetime] = None
    created_at: datetime.datetime

    model_config = ConfigDict(from_attributes=True)

class CourseLockStatusOut(BaseModel):
    course_id: int
    course_code: str
    is_marks_locked: bool
    message: str

class UploadPreviewRow(BaseModel):
    row_index: int
    student_code: str
    student_name: Optional[str] = None
    is_enrolled: bool
    marks: dict[str, Optional[float]]
    errors: list[str]
    is_valid: bool

class UploadPreviewResponse(BaseModel):
    filename: str
    total_rows: int
    valid_rows: int
    error_rows: int
    detected_columns: list[str]
    matched_students: int
    unmatched_students: int
    rows: list[UploadPreviewRow]

# ============================================================================
# FR-05: Academic Requests, Counselling Slots & Appointments Schemas
# ============================================================================

class AcademicRequestCreate(BaseModel):
    faculty_id: int
    course_id: Optional[int] = None
    category: str = Field(..., description="grade_review, makeup_exam, attendance_issue, or general")
    subject: str = Field(..., min_length=2, max_length=200)
    description: str = Field(..., min_length=5)

    @field_validator("category")
    @classmethod
    def validate_category(cls, v: str) -> str:
        allowed = {"grade_review", "makeup_exam", "attendance_issue", "general"}
        cleaned = v.strip().lower()
        if cleaned not in allowed:
            raise ValueError(f"Category must be one of: {', '.join(sorted(allowed))}")
        return cleaned

    @field_validator("subject", "description")
    @classmethod
    def strip_text(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Field cannot be blank.")
        return cleaned

class AcademicRequestUpdate(BaseModel):
    status: Optional[str] = None
    faculty_remark: Optional[str] = None

    @field_validator("status")
    @classmethod
    def validate_status(cls, v: Optional[str]) -> Optional[str]:
        if v is not None:
            allowed = {"pending", "in_review", "approved", "resolved", "rejected"}
            cleaned = v.strip().lower()
            if cleaned not in allowed:
                raise ValueError(f"Status must be one of: {', '.join(sorted(allowed))}")
            return cleaned
        return v

class AcademicRequestOut(BaseModel):
    id: int
    student_id: int
    student_name: Optional[str] = None
    student_email: Optional[str] = None
    course_id: Optional[int] = None
    course_code: Optional[str] = None
    course_name: Optional[str] = None
    faculty_id: int
    faculty_name: Optional[str] = None
    faculty_email: Optional[str] = None
    category: str
    subject: str
    description: str
    status: str
    faculty_remark: Optional[str] = None
    created_at: datetime.datetime
    updated_at: datetime.datetime

    model_config = ConfigDict(from_attributes=True)

class CounsellingSlotCreate(BaseModel):
    day_of_week: str = Field(..., description="e.g. Monday, Tuesday, etc.")
    start_time: str = Field(..., min_length=1, description="e.g. 10:00 AM")
    end_time: str = Field(..., min_length=1, description="e.g. 11:30 AM")
    room_or_link: str = Field(..., min_length=1, description="Room number or meeting link")
    is_active: bool = True

    @field_validator("day_of_week")
    @classmethod
    def validate_day_of_week(cls, v: str) -> str:
        weekdays = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"}
        cleaned = v.strip().title()
        if cleaned not in weekdays:
            raise ValueError(f"Day of week must be a valid day (e.g. Monday, Tuesday). Got: {v}")
        return cleaned

class CounsellingSlotOut(BaseModel):
    id: int
    faculty_id: int
    faculty_name: Optional[str] = None
    day_of_week: str
    start_time: str
    end_time: str
    room_or_link: str
    is_active: bool
    created_at: datetime.datetime

    model_config = ConfigDict(from_attributes=True)

class AvailableSlotOut(BaseModel):
    slot: CounsellingSlotOut
    date: Optional[datetime.date] = None
    is_available: bool = True

class CounsellingBookRequest(BaseModel):
    slot_id: int
    appointment_date: datetime.date
    topic: str = Field(..., min_length=2, max_length=255)

    @field_validator("topic")
    @classmethod
    def validate_topic(cls, v: str) -> str:
        cleaned = v.strip()
        if len(cleaned) < 2:
            raise ValueError("Topic must be at least 2 characters.")
        return cleaned

class CounsellingAppointmentUpdate(BaseModel):
    status: Optional[str] = None
    meeting_notes: Optional[str] = None

    @field_validator("status")
    @classmethod
    def validate_status(cls, v: Optional[str]) -> Optional[str]:
        if v is not None:
            allowed = {"booked", "approved", "completed", "cancelled"}
            cleaned = v.strip().lower()
            if cleaned not in allowed:
                raise ValueError(f"Status must be one of: {', '.join(sorted(allowed))}")
            return cleaned
        return v

class CounsellingAppointmentOut(BaseModel):
    id: int
    slot_id: int
    student_id: int
    student_name: Optional[str] = None
    student_email: Optional[str] = None
    faculty_id: int
    faculty_name: Optional[str] = None
    faculty_email: Optional[str] = None
    appointment_date: datetime.date
    day_of_week: Optional[str] = None
    start_time: Optional[str] = None
    end_time: Optional[str] = None
    room_or_link: Optional[str] = None
    topic: str
    status: str
    meeting_notes: Optional[str] = None
    created_at: datetime.datetime

    model_config = ConfigDict(from_attributes=True)

# --- FR-06: Faculty Tasks & Schedules ---

class FacultyTaskCreate(BaseModel):
    course_id: Optional[int] = None
    title: str = Field(..., min_length=2, max_length=255)
    description: Optional[str] = None
    priority: str = Field(default="medium")
    due_date: Optional[datetime.date] = None
    status: str = Field(default="todo")

    @field_validator("priority")
    @classmethod
    def validate_priority(cls, v: str) -> str:
        allowed = {"low", "medium", "high", "urgent"}
        cleaned = (v or "medium").strip().lower()
        if cleaned not in allowed:
            raise ValueError(f"Priority must be one of: {', '.join(sorted(allowed))}")
        return cleaned

    @field_validator("status")
    @classmethod
    def validate_status(cls, v: str) -> str:
        allowed = {"todo", "in_progress", "done"}
        cleaned = (v or "todo").strip().lower()
        if cleaned not in allowed:
            raise ValueError(f"Status must be one of: {', '.join(sorted(allowed))}")
        return cleaned

class FacultyTaskUpdate(BaseModel):
    course_id: Optional[int] = None
    title: Optional[str] = None
    description: Optional[str] = None
    priority: Optional[str] = None
    due_date: Optional[datetime.date] = None
    status: Optional[str] = None

    @field_validator("priority")
    @classmethod
    def validate_priority(cls, v: Optional[str]) -> Optional[str]:
        if v is not None:
            allowed = {"low", "medium", "high", "urgent"}
            cleaned = v.strip().lower()
            if cleaned not in allowed:
                raise ValueError(f"Priority must be one of: {', '.join(sorted(allowed))}")
            return cleaned
        return v

    @field_validator("status")
    @classmethod
    def validate_status(cls, v: Optional[str]) -> Optional[str]:
        if v is not None:
            allowed = {"todo", "in_progress", "done"}
            cleaned = v.strip().lower()
            if cleaned not in allowed:
                raise ValueError(f"Status must be one of: {', '.join(sorted(allowed))}")
            return cleaned
        return v

class FacultyTaskOut(BaseModel):
    id: int
    faculty_id: int
    course_id: Optional[int] = None
    course_code: Optional[str] = None
    course_name: Optional[str] = None
    title: str
    description: Optional[str] = None
    priority: str
    due_date: Optional[datetime.date] = None
    status: str
    is_auto_generated: bool
    created_at: datetime.datetime
    updated_at: datetime.datetime

    model_config = ConfigDict(from_attributes=True)

class AutoSuggestResponse(BaseModel):
    tasks_created: int
    tasks: list[FacultyTaskOut]
    summary: str


class NoticeExtractRequest(BaseModel):
    text: str = Field(..., min_length=5, max_length=8000)


class ExtractedTaskPreview(BaseModel):
    title: str
    course_id: Optional[int] = None
    course_code: Optional[str] = None
    priority: str = "medium"
    due_date: Optional[str] = None
    description: Optional[str] = None


class NoticeExtractResponse(BaseModel):
    source: str
    tasks: list[ExtractedTaskPreview]


class SmartSuggestionItem(BaseModel):
    suggestion_key: str
    category: str
    title: str
    course_id: Optional[int] = None
    course_code: Optional[str] = None
    priority: str
    due_date: Optional[str] = None
    description: str


class SmartSuggestPreviewResponse(BaseModel):
    suggestions: list[SmartSuggestionItem]

class ClassScheduleCreate(BaseModel):
    course_id: int
    day_of_week: str
    start_time: str = Field(..., min_length=1)
    end_time: str = Field(..., min_length=1)
    room: str = Field(..., min_length=1, max_length=100)
    class_type: str = Field(default="lecture")

    @field_validator("day_of_week")
    @classmethod
    def validate_day_of_week(cls, v: str) -> str:
        weekdays = {"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"}
        cleaned = (v or "").strip().title()
        if cleaned not in weekdays:
            raise ValueError(f"Day of week must be one of: {', '.join(sorted(weekdays))}")
        return cleaned

    @field_validator("class_type")
    @classmethod
    def validate_class_type(cls, v: str) -> str:
        allowed = {"lecture", "lab", "counselling"}
        cleaned = (v or "lecture").strip().lower()
        if cleaned not in allowed:
            raise ValueError(f"Class type must be one of: {', '.join(sorted(allowed))}")
        return cleaned

class ClassScheduleOut(BaseModel):
    id: int
    faculty_id: int
    faculty_name: Optional[str] = None
    course_id: int
    course_code: Optional[str] = None
    course_name: Optional[str] = None
    day_of_week: str
    start_time: str
    end_time: str
    room: str
    class_type: str
    created_at: datetime.datetime
    is_synced_counselling: bool = False
    sync_source: Optional[str] = None
    student_name: Optional[str] = None
    appointment_date: Optional[str] = None

    model_config = ConfigDict(from_attributes=True)


# ============================================================================
# FR-07: AI ASSISTANT & ACADEMIC TEMPLATES SCHEMAS
# ============================================================================

class AIChatMessageOut(BaseModel):
    id: int
    session_id: int
    role: str
    content: str
    created_at: datetime.datetime

    model_config = ConfigDict(from_attributes=True)


class AIChatSessionOut(BaseModel):
    id: int
    faculty_id: int
    course_id: Optional[int] = None
    course_code: Optional[str] = None
    course_name: Optional[str] = None
    title: str
    created_at: datetime.datetime
    message_count: int = 0

    model_config = ConfigDict(from_attributes=True)


class AIChatRequest(BaseModel):
    message: str = Field(..., min_length=1, description="Faculty user prompt")
    session_id: Optional[int] = Field(default=None, description="Existing chat session ID")
    course_id: Optional[int] = Field(default=None, description="Optional target course ID for live context")

    @field_validator("message")
    @classmethod
    def validate_message(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Chat message cannot be empty.")
        return cleaned


class AIChatResponse(BaseModel):
    session_id: int
    user_message: AIChatMessageOut
    assistant_message: AIChatMessageOut


class TemplateGenerateRequest(BaseModel):
    template_type: str = Field(..., description="syllabus, notice, exam_guideline, warning_email, rubric")
    course_id: Optional[int] = Field(default=None, description="Optional linked course ID")
    topic_or_context: Optional[str] = Field(default=None, description="Specific topic, subject, or context")
    tone: Optional[str] = Field(default="formal", description="Tone: formal, supportive, firm")

    @field_validator("template_type")
    @classmethod
    def validate_template_type(cls, v: str) -> str:
        allowed = {"syllabus", "notice", "exam_guideline", "warning_email", "rubric"}
        cleaned = v.strip().lower()
        if cleaned not in allowed:
            raise ValueError(f"Template type must be one of: {', '.join(sorted(allowed))}")
        return cleaned

    @field_validator("tone")
    @classmethod
    def validate_tone(cls, v: Optional[str]) -> str:
        if not v:
            return "formal"
        allowed = {"formal", "supportive", "firm"}
        cleaned = v.strip().lower()
        if cleaned not in allowed:
            return "formal"
        return cleaned


class GeneratedTemplateOut(BaseModel):
    id: int
    faculty_id: int
    course_id: Optional[int] = None
    course_code: Optional[str] = None
    course_name: Optional[str] = None
    template_type: str
    title: str
    content: str
    created_at: datetime.datetime

    model_config = ConfigDict(from_attributes=True)


# ============================================================================
# FR-08: RECOMMENDATION LETTERS & VERIFICATION SCHEMAS
# ============================================================================

class RecommendationRequestCreate(BaseModel):
    faculty_id: int = Field(..., description="Target faculty member ID")
    course_id: Optional[int] = Field(default=None, description="Optional related course ID")
    purpose: str = Field(..., description="graduate_admission, scholarship, internship, job_application")
    target_institution: str = Field(..., min_length=2, description="Target university, firm, or scholarship body")
    student_achievements: Optional[str] = Field(default=None, description="Student awards, papers, or extracurricular highlights")

    @field_validator("purpose")
    @classmethod
    def validate_purpose(cls, v: str) -> str:
        allowed = {"graduate_admission", "scholarship", "internship", "job_application"}
        cleaned = v.strip().lower()
        if cleaned not in allowed:
            raise ValueError(f"Purpose must be one of: {', '.join(sorted(allowed))}")
        return cleaned

    @field_validator("target_institution")
    @classmethod
    def validate_target_institution(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Target institution cannot be empty.")
        return cleaned


class RecommendationDirectCreate(BaseModel):
    student_id: int = Field(..., description="Target student user ID")
    course_id: Optional[int] = Field(default=None, description="Optional related course ID")
    purpose: str = Field(..., description="graduate_admission, scholarship, internship, job_application")
    target_institution: str = Field(..., min_length=2, description="Target university, firm, or scholarship body")
    student_achievements: Optional[str] = Field(default=None, description="Student awards, papers, or extracurricular highlights")
    letter_content: Optional[str] = Field(default=None, description="Initial letter content or draft")
    faculty_remarks: Optional[str] = Field(default=None, description="Internal or faculty remarks")

    @field_validator("purpose")
    @classmethod
    def validate_purpose(cls, v: str) -> str:
        allowed = {"graduate_admission", "scholarship", "internship", "job_application"}
        cleaned = v.strip().lower()
        if cleaned not in allowed:
            raise ValueError(f"Purpose must be one of: {', '.join(sorted(allowed))}")
        return cleaned

    @field_validator("target_institution")
    @classmethod
    def validate_target_institution(cls, v: str) -> str:
        cleaned = v.strip()
        if not cleaned:
            raise ValueError("Target institution cannot be empty.")
        return cleaned


class RecommendationUpdate(BaseModel):
    letter_content: Optional[str] = Field(default=None, description="Updated recommendation letter markdown/text")
    faculty_remarks: Optional[str] = Field(default=None, description="Faculty remarks or feedback")
    status: Optional[str] = Field(default=None, description="draft, rejected")

    @field_validator("status")
    @classmethod
    def validate_status(cls, v: Optional[str]) -> Optional[str]:
        if v is None:
            return None
        allowed = {"requested", "draft", "finalized", "rejected"}
        cleaned = v.strip().lower()
        if cleaned not in allowed:
            raise ValueError(f"Status must be one of: {', '.join(sorted(allowed))}")
        return cleaned


class RecommendationOut(BaseModel):
    id: int
    verification_code: Optional[str] = None
    student_id: int
    student_name: str
    student_email: Optional[str] = None
    student_code: Optional[str] = None
    faculty_id: int
    faculty_name: str
    faculty_email: Optional[str] = None
    course_id: Optional[int] = None
    course_code: Optional[str] = None
    course_name: Optional[str] = None
    purpose: str
    target_institution: str
    student_achievements: Optional[str] = None
    status: str
    letter_content: Optional[str] = None
    faculty_remarks: Optional[str] = None
    created_at: datetime.datetime
    finalized_at: Optional[datetime.datetime] = None

    model_config = ConfigDict(from_attributes=True)


class RecommendationVerifyOut(BaseModel):
    valid: bool = True
    verification_code: str
    student_name: str
    faculty_name: str
    course_name: Optional[str] = None
    purpose: str
    target_institution: str
    finalized_at: Optional[datetime.datetime] = None
    status: str = "finalized"


# ============================================================================
# FR-02: Course Prerequisites & Self-Registration Schemas
# ============================================================================

class CoursePrerequisiteCreate(BaseModel):
    prerequisite_course_id: int = Field(..., ge=1, description="ID of the prerequisite course")


class CoursePrerequisiteOut(BaseModel):
    id: int
    course_id: int
    prerequisite_course_id: int
    prerequisite_code: str
    prerequisite_name: str
    prerequisite_credits: int = 3


class CatalogPrerequisiteItem(BaseModel):
    id: int
    prerequisite_course_id: int
    code: str
    name: str
    credits: int = 3


class CourseCatalogItemOut(BaseModel):
    id: int
    code: str
    name: str
    credits: int = 3
    faculty_id: int
    faculty_name: str
    prerequisites: list[CatalogPrerequisiteItem] = []
    is_enrolled: bool = False
    is_eligible: bool = True
    missing_prerequisites: list[str] = []


class CourseRegistrationOut(BaseModel):
    course_id: int
    course_code: str
    course_name: str
    credits: int
    student_id: int
    student_code: str
    message: str




