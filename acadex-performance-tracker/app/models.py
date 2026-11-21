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

class Course(Base):
    __tablename__ = "courses"
    id = Column(Integer, primary_key=True)
    code = Column(String, nullable=False)
    name = Column(String, nullable=False)
    faculty_id = Column(Integer, ForeignKey("users.id"), nullable=False, index=True)

    faculty = relationship("User", back_populates="courses")
    assessment_plans = relationship("AssessmentPlan", back_populates="course", cascade="all, delete-orphan")
    danger_zone_rule = relationship("DangerZoneRule", back_populates="course", uselist=False, cascade="all, delete-orphan")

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

