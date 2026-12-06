import datetime
from sqlalchemy import Column, Integer, String, Float, ForeignKey, Date, DateTime, Boolean, Text, UniqueConstraint
from sqlalchemy.orm import relationship
from .database import Base

class User(Base):
    __tablename__ = "users"
    id = Column(Integer, primary_key=True)
    name = Column(String, nullable=False)
    email = Column(String, unique=True, nullable=False, index=True)
    hashed_password = Column(String, nullable=False)
    role = Column(String, default="faculty", nullable=False)  # faculty, dept_head, student

    courses = relationship("Course", back_populates="faculty")
    notifications = relationship("Notification", back_populates="user", cascade="all, delete-orphan")
    audit_logs = relationship("AuditLog", back_populates="user")
    ai_chat_sessions = relationship("AIChatSession", back_populates="faculty", foreign_keys="[AIChatSession.faculty_id]", cascade="all, delete-orphan")
    generated_templates = relationship("GeneratedTemplate", back_populates="faculty", foreign_keys="[GeneratedTemplate.faculty_id]", cascade="all, delete-orphan")

class Course(Base):
    __tablename__ = "courses"
    id = Column(Integer, primary_key=True)
    code = Column(String, nullable=False)
    name = Column(String, nullable=False)
    credits = Column(Integer, default=3, nullable=False)
    faculty_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    is_marks_locked = Column(Boolean, default=False, nullable=False)

    faculty = relationship("User", back_populates="courses")
    assessment_plans = relationship("AssessmentPlan", back_populates="course", cascade="all, delete-orphan")
    danger_zone_rule = relationship("DangerZoneRule", back_populates="course", uselist=False, cascade="all, delete-orphan")
    assessment_items = relationship("AssessmentItem", back_populates="course", cascade="all, delete-orphan")
    marks_history = relationship("MarksHistory", back_populates="course", cascade="all, delete-orphan")
    change_requests = relationship("MarkChangeRequest", back_populates="course", cascade="all, delete-orphan")
    ai_chat_sessions = relationship("AIChatSession", back_populates="course", cascade="all, delete-orphan")
    generated_templates = relationship("GeneratedTemplate", back_populates="course", cascade="all, delete-orphan")
    prerequisites = relationship(
        "CoursePrerequisite",
        foreign_keys="[CoursePrerequisite.course_id]",
        back_populates="course",
        cascade="all, delete-orphan",
    )


class CoursePrerequisite(Base):
    __tablename__ = "course_prerequisites"
    id = Column(Integer, primary_key=True)
    course_id = Column(Integer, ForeignKey("courses.id"), nullable=False, index=True)
    prerequisite_course_id = Column(Integer, ForeignKey("courses.id"), nullable=False, index=True)

    __table_args__ = (
        UniqueConstraint("course_id", "prerequisite_course_id", name="uq_course_prerequisite"),
    )

    course = relationship("Course", foreign_keys=[course_id], back_populates="prerequisites")
    prerequisite_course = relationship("Course", foreign_keys=[prerequisite_course_id])

class DangerZoneRule(Base):
    __tablename__ = "danger_zone_rules"
    id = Column(Integer, primary_key=True)
    course_id = Column(Integer, ForeignKey("courses.id"), unique=True, nullable=False, index=True)
    quiz_limit = Column(Float, nullable=False, default=10.0)
    midterm_limit = Column(Float, nullable=False, default=15.0)
    class_limit = Column(Float, nullable=False, default=15.0)

    course = relationship("Course", back_populates="danger_zone_rule")

class AssessmentPlan(Base):
    __tablename__ = "assessment_plans"
    id = Column(Integer, primary_key=True)
    course_id = Column(Integer, ForeignKey("courses.id"), nullable=False)
    category = Column(String, nullable=False)  # quiz, assignment, midterm, final, presentation, attendance
    max_marks = Column(Float, nullable=False)

    __table_args__ = (
        UniqueConstraint("course_id", "category", name="uq_course_assessment_category"),
    )

    course = relationship("Course", back_populates="assessment_plans")

class Student(Base):
    __tablename__ = "students"
    id = Column(Integer, primary_key=True)
    student_code = Column(String, unique=True, nullable=False)
    name = Column(String, nullable=False)
    email = Column(String)

class Enrollment(Base):
    __tablename__ = "enrollments"
    id = Column(Integer, primary_key=True)
    student_id = Column(ForeignKey("students.id"), nullable=False)
    course_id = Column(ForeignKey("courses.id"), nullable=False)
    student = relationship("Student")

class Attendance(Base):
    __tablename__ = "attendance"
    id = Column(Integer, primary_key=True)
    student_id = Column(ForeignKey("students.id"), nullable=False)
    course_id = Column(ForeignKey("courses.id"), nullable=False)
    date = Column(Date, nullable=False)
    present = Column(Integer, nullable=False)  # 1 present, 0 absent

class Mark(Base):
    __tablename__ = "marks"
    id = Column(Integer, primary_key=True)
    student_id = Column(ForeignKey("students.id"), nullable=False)
    course_id = Column(ForeignKey("courses.id"), nullable=False)
    category = Column(String, nullable=False)     # quiz, assignment, presentation, midterm, final
    assessment = Column(String, nullable=False)   # Quiz 1, Midterm ...
    obtained = Column(Float, nullable=False)
    total = Column(Float, nullable=False)

class Notification(Base):
    __tablename__ = "notifications"
    id = Column(Integer, primary_key=True)
    user_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    title = Column(String, nullable=False)
    message = Column(String, nullable=False)
    link = Column(String, nullable=True)
    is_read = Column(Boolean, default=False, nullable=False)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)

    user = relationship("User", back_populates="notifications")

class AuditLog(Base):
    __tablename__ = "audit_logs"
    id = Column(Integer, primary_key=True)
    user_id = Column(Integer, ForeignKey("users.id"), nullable=True, index=True)
    action = Column(String, nullable=False)
    entity_type = Column(String, nullable=False)
    entity_id = Column(String, nullable=True)
    details = Column(Text, nullable=True)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)

    user = relationship("User", back_populates="audit_logs")

class AssessmentItem(Base):
    __tablename__ = "assessment_items"
    id = Column(Integer, primary_key=True)
    course_id = Column(Integer, ForeignKey("courses.id"), nullable=False, index=True)
    name = Column(String, nullable=False)          # Quiz 1, Quiz 2, Assignment, Presentation, Midterm, Final
    category = Column(String, nullable=False)      # quiz, assignment, presentation, midterm, final, attendance
    max_marks = Column(Float, nullable=False)
    due_date = Column(Date, nullable=True)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)

    course = relationship("Course", back_populates="assessment_items")

class MarksHistory(Base):
    __tablename__ = "marks_history"
    id = Column(Integer, primary_key=True)
    course_id = Column(Integer, ForeignKey("courses.id"), nullable=False, index=True)
    student_id = Column(Integer, ForeignKey("students.id"), nullable=False, index=True)
    assessment = Column(String, nullable=False)
    category = Column(String, nullable=False)
    old_value = Column(Float, nullable=True)
    new_value = Column(Float, nullable=False)
    source = Column(String, nullable=False)        # grid, upload, approval, manual
    user_id = Column(Integer, ForeignKey("users.id"), nullable=True)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)

    course = relationship("Course", back_populates="marks_history")
    student = relationship("Student")
    user = relationship("User")

class MarkChangeRequest(Base):
    __tablename__ = "mark_change_requests"
    id = Column(Integer, primary_key=True)
    course_id = Column(Integer, ForeignKey("courses.id"), nullable=False, index=True)
    faculty_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    student_id = Column(Integer, ForeignKey("students.id"), nullable=False, index=True)
    category = Column(String, nullable=False)
    assessment = Column(String, nullable=False)
    old_value = Column(Float, nullable=True)
    new_value = Column(Float, nullable=False)
    reason = Column(Text, nullable=False)
    status = Column(String, default="pending", nullable=False)  # pending, approved, rejected
    reviewer_id = Column(Integer, ForeignKey("users.id"), nullable=True)
    review_reason = Column(Text, nullable=True)
    reviewed_at = Column(DateTime, nullable=True)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)

    course = relationship("Course", back_populates="change_requests")
    faculty = relationship("User", foreign_keys=[faculty_id])
    reviewer = relationship("User", foreign_keys=[reviewer_id])
    student = relationship("Student")

class AcademicRequest(Base):
    __tablename__ = "academic_requests"
    id = Column(Integer, primary_key=True)
    student_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    course_id = Column(Integer, ForeignKey("courses.id"), nullable=True, index=True)
    faculty_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    category = Column(String, nullable=False)  # grade_review, makeup_exam, attendance_issue, general
    subject = Column(String, nullable=False)
    description = Column(Text, nullable=False)
    status = Column(String, default="pending", nullable=False)  # pending, in_review, resolved, rejected
    faculty_remark = Column(Text, nullable=True)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)
    updated_at = Column(DateTime, default=datetime.datetime.utcnow, onupdate=datetime.datetime.utcnow, nullable=False)

    student = relationship("User", foreign_keys=[student_id])
    faculty = relationship("User", foreign_keys=[faculty_id])
    course = relationship("Course")

class CounsellingSlot(Base):
    __tablename__ = "counselling_slots"
    id = Column(Integer, primary_key=True)
    faculty_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    day_of_week = Column(String, nullable=False)
    start_time = Column(String, nullable=False)
    end_time = Column(String, nullable=False)
    room_or_link = Column(String, nullable=False)
    is_active = Column(Boolean, default=True, nullable=False)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)

    faculty = relationship("User", foreign_keys=[faculty_id])
    appointments = relationship("CounsellingAppointment", back_populates="slot", cascade="all, delete-orphan")

class CounsellingAppointment(Base):
    __tablename__ = "counselling_appointments"
    id = Column(Integer, primary_key=True)
    slot_id = Column(Integer, ForeignKey("counselling_slots.id"), nullable=False, index=True)
    student_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    faculty_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    appointment_date = Column(Date, nullable=False)
    topic = Column(String, nullable=False)
    status = Column(String, default="booked", nullable=False)  # booked, completed, cancelled
    meeting_notes = Column(Text, nullable=True)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)

    slot = relationship("CounsellingSlot", back_populates="appointments")
    student = relationship("User", foreign_keys=[student_id])
    faculty = relationship("User", foreign_keys=[faculty_id])

class FacultyTask(Base):
    __tablename__ = "faculty_tasks"
    id = Column(Integer, primary_key=True)
    faculty_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    course_id = Column(Integer, ForeignKey("courses.id"), nullable=True, index=True)
    title = Column(String, nullable=False)
    description = Column(Text, nullable=True)
    priority = Column(String, default="medium", nullable=False)  # low, medium, high, urgent
    due_date = Column(Date, nullable=True)
    status = Column(String, default="todo", nullable=False)  # todo, in_progress, done
    is_auto_generated = Column(Boolean, default=False, nullable=False)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)
    updated_at = Column(DateTime, default=datetime.datetime.utcnow, onupdate=datetime.datetime.utcnow, nullable=False)

    faculty = relationship("User", foreign_keys=[faculty_id])
    course = relationship("Course")

class ClassSchedule(Base):
    __tablename__ = "class_schedules"
    id = Column(Integer, primary_key=True)
    faculty_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    course_id = Column(Integer, ForeignKey("courses.id"), nullable=False, index=True)
    day_of_week = Column(String, nullable=False)  # Sunday, Monday, etc.
    start_time = Column(String, nullable=False)  # e.g. "08:30 AM" or "08:30"
    end_time = Column(String, nullable=False)    # e.g. "10:00 AM" or "10:00"
    room = Column(String, nullable=False)
    class_type = Column(String, default="lecture", nullable=False)  # lecture, lab, counselling
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)

    faculty = relationship("User", foreign_keys=[faculty_id])
    course = relationship("Course")

class AIChatSession(Base):
    __tablename__ = "ai_chat_sessions"
    id = Column(Integer, primary_key=True)
    faculty_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    course_id = Column(Integer, ForeignKey("courses.id"), nullable=True, index=True)
    title = Column(String, nullable=False)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)

    faculty = relationship("User", back_populates="ai_chat_sessions", foreign_keys=[faculty_id])
    course = relationship("Course", back_populates="ai_chat_sessions")
    messages = relationship("AIChatMessage", back_populates="session", cascade="all, delete-orphan", order_by="AIChatMessage.created_at")

class AIChatMessage(Base):
    __tablename__ = "ai_chat_messages"
    id = Column(Integer, primary_key=True)
    session_id = Column(Integer, ForeignKey("ai_chat_sessions.id"), nullable=False, index=True)
    role = Column(String, nullable=False)  # user, assistant
    content = Column(Text, nullable=False)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)

    session = relationship("AIChatSession", back_populates="messages")

class GeneratedTemplate(Base):
    __tablename__ = "generated_templates"
    id = Column(Integer, primary_key=True)
    faculty_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    course_id = Column(Integer, ForeignKey("courses.id"), nullable=True, index=True)
    template_type = Column(String, nullable=False)  # syllabus, notice, exam_guideline, warning_email, rubric
    title = Column(String, nullable=False)
    content = Column(Text, nullable=False)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)

    faculty = relationship("User", back_populates="generated_templates", foreign_keys=[faculty_id])
    course = relationship("Course", back_populates="generated_templates")

class RecommendationLetter(Base):
    __tablename__ = "recommendation_letters"
    id = Column(Integer, primary_key=True)
    verification_code = Column(String, unique=True, index=True, nullable=True)
    student_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    faculty_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)
    course_id = Column(Integer, ForeignKey("courses.id"), nullable=True, index=True)
    purpose = Column(String, nullable=False)  # graduate_admission, scholarship, internship, job_application
    target_institution = Column(String, nullable=False)
    student_achievements = Column(Text, nullable=True)
    status = Column(String, default="requested", nullable=False)  # requested, draft, finalized, rejected
    letter_content = Column(Text, nullable=True)
    faculty_remarks = Column(Text, nullable=True)
    created_at = Column(DateTime, default=datetime.datetime.utcnow, nullable=False)
    finalized_at = Column(DateTime, nullable=True)

    student = relationship("User", foreign_keys=[student_id])
    faculty = relationship("User", foreign_keys=[faculty_id])
    course = relationship("Course", foreign_keys=[course_id])


class StudentDocument(Base):
    __tablename__ = "student_documents"
    id = Column(Integer, primary_key=True)
    student_id = Column(Integer, ForeignKey("students.id"), unique=True, nullable=False, index=True)
    overall_percentage = Column(Float, default=0.0, nullable=False)
    gpa = Column(Float, default=0.0, nullable=False)
    letter_grade = Column(String, default="F", nullable=False)
    danger_status = Column(String, default="safe", nullable=False)
    document_json = Column(Text, nullable=False)
    last_source = Column(String, default="system", nullable=False)
    updated_by_user_id = Column(Integer, ForeignKey("users.id"), nullable=True)
    updated_at = Column(DateTime, default=datetime.datetime.utcnow, onupdate=datetime.datetime.utcnow, nullable=False)

    student = relationship("Student")
    updated_by = relationship("User", foreign_keys=[updated_by_user_id])





