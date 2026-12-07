"""Synthetic data (proposal: no real student data). Run: python seed.py"""
import random
import datetime
from app.database import Base, engine, SessionLocal
from app import models as m
from app.auth import hash_password

def seed_database(verbose=True):
    random.seed(7)
    Base.metadata.drop_all(engine)
    Base.metadata.create_all(engine)
    db = SessionLocal()

    # 1. Create Demo Faculty User with hashed password
    demo_faculty = m.User(
        name="Dr. Kamrul Hasan",
        email="faculty@diu.edu.bd",
        hashed_password=hash_password("Password123"),
        role="faculty"
    )
    db.add(demo_faculty)

    # 2. Create another faculty member to verify course access isolation (RBAC)
    other_faculty = m.User(
        name="Dr. Sadia Sultana",
        email="sadia.faculty@diu.edu.bd",
        hashed_password=hash_password("Password123"),
        role="faculty"
    )
    db.add(other_faculty)

    # 2b. Create Demo Department Head User
    demo_dept_head = m.User(
        name="Prof. Dr. Syed Akhter Hossain",
        email="head@diu.edu.bd",
        hashed_password=hash_password("Password123"),
        role="dept_head"
    )
    db.add(demo_dept_head)

    # 2c. Create Demo Student User
    demo_student_user = m.User(
        name="Tanvir Rahman",
        email="student@diu.edu.bd",
        hashed_password=hash_password("Password123"),
        role="student"
    )
    db.add(demo_student_user)

    # 2d. Create Demo Admin User
    demo_admin = m.User(
        name="System Admin",
        email="admin@diu.edu.bd",
        hashed_password=hash_password("Password123"),
        role="admin"
    )
    db.add(demo_admin)
    db.flush()

    # 3. Create courses:
    # Demo Faculty owns 3 courses: SE 331 (ID 1), SE 311 (ID 3), CSE 221 (ID 4)
    # Other Faculty owns 1 course: SE 412 (ID 2)
    course_se331 = m.Course(code="SE 331", name="Software Engineering Design", faculty_id=demo_faculty.id)
    db.add(course_se331)

    course_se412 = m.Course(code="SE 412", name="Software Architecture & Design Patterns", faculty_id=other_faculty.id)
    db.add(course_se412)

    course_se311 = m.Course(code="SE 311", name="Software Requirement Engineering", faculty_id=demo_faculty.id)
    db.add(course_se311)

    course_cse221 = m.Course(code="CSE 221", name="Data Structures", credits=3, faculty_id=demo_faculty.id)
    db.add(course_cse221)
    db.flush()

    # 3b. Course Prerequisites (FR-02): SE 331 requires CSE 221 (idempotent)
    existing_prereq = (
        db.query(m.CoursePrerequisite)
        .filter_by(course_id=course_se331.id, prerequisite_course_id=course_cse221.id)
        .first()
    )
    if not existing_prereq:
        db.add(m.CoursePrerequisite(course_id=course_se331.id, prerequisite_course_id=course_cse221.id))
        db.flush()

    # 3c. Ensure demo student user has a matching Student record for Course Registration
    demo_student_record = (
        db.query(m.Student)
        .filter(m.Student.email == demo_student_user.email)
        .first()
    )
    if not demo_student_record:
        db.add(m.Student(
            student_code="241-35-301",
            name=demo_student_user.name,
            email=demo_student_user.email
        ))
        db.flush()

    # 4. Assessment Plans
    # 100 Plan (Quiz 15, Assignment 5, Midterm 25, Final 40, Presentation 8, Attendance 7)
    plan_100_diu = [
        ("quiz", 15.0),
        ("assignment", 5.0),
        ("midterm", 25.0),
        ("final", 40.0),
        ("presentation", 8.0),
        ("attendance", 7.0),
    ]

    # SE 331 Plan (100)
    for cat, max_m in plan_100_diu:
        db.add(m.AssessmentPlan(course_id=course_se331.id, category=cat, max_marks=max_m))

    # SE 311 Plan (100)
    for cat, max_m in plan_100_diu:
        db.add(m.AssessmentPlan(course_id=course_se311.id, category=cat, max_marks=max_m))

    # CSE 221 Plan (100)
    for cat, max_m in plan_100_diu:
        db.add(m.AssessmentPlan(course_id=course_cse221.id, category=cat, max_marks=max_m))

    # SE 412 Plan (100) - Second Faculty
    plan_100 = [
        ("quiz", 20.0),
        ("assignment", 10.0),
        ("midterm", 25.0),
        ("final", 35.0),
        ("presentation", 5.0),
        ("attendance", 5.0),
    ]
    for cat, max_m in plan_100:
        db.add(m.AssessmentPlan(course_id=course_se412.id, category=cat, max_marks=max_m))
    db.flush()

    # 4b. Danger Zone Rules
    db.add(m.DangerZoneRule(course_id=course_se331.id, quiz_limit=10.0, midterm_limit=15.0, class_limit=15.0))
    db.add(m.DangerZoneRule(course_id=course_se311.id, quiz_limit=10.0, midterm_limit=15.0, class_limit=15.0))
    db.add(m.DangerZoneRule(course_id=course_cse221.id, quiz_limit=10.0, midterm_limit=15.0, class_limit=15.0))
    db.add(m.DangerZoneRule(course_id=course_se412.id, quiz_limit=12.0, midterm_limit=15.0, class_limit=15.0))

    # 4c. Assessment Items (FR-04)
    items_se331 = [
        ("Quiz 1", "quiz", 10.0),
        ("Quiz 2", "quiz", 5.0),
        ("Assignment", "assignment", 5.0),
        ("Presentation", "presentation", 8.0),
        ("Midterm", "midterm", 25.0),
        ("Attendance", "attendance", 7.0),
        ("Final", "final", 40.0),
    ]
    for n, cat, mm in items_se331:
        db.add(m.AssessmentItem(course_id=course_se331.id, name=n, category=cat, max_marks=mm))
    for n, cat, mm in items_se331:
        db.add(m.AssessmentItem(course_id=course_se311.id, name=n, category=cat, max_marks=mm))
        db.add(m.AssessmentItem(course_id=course_cse221.id, name=n, category=cat, max_marks=mm))
        db.add(m.AssessmentItem(course_id=course_se412.id, name=n, category=cat, max_marks=mm))
    db.flush()

    # 5. Helper function to seed attendance and marks for a course cohort
    def seed_cohort(course_obj, student_profile_pairs, start_date):
        for s, p in student_profile_pairs:
            db.add(m.Enrollment(student_id=s.id, course_id=course_obj.id))

            att_rate = 0.4 if p in ("poor_att", "both") else 0.9
            for d in range(20):
                db.add(m.Attendance(
                    student_id=s.id,
                    course_id=course_obj.id,
                    date=start_date + datetime.timedelta(days=d * 2),
                    present=int(random.random() < att_rate)
                ))

            low = p in ("poor_marks", "both")
            assessments = [
                ("quiz", "Quiz 1", 10),
                ("quiz", "Quiz 2", 10),
                ("assignment", "Assignment", 20),
                ("presentation", "Presentation", 10),
                ("midterm", "Midterm", 50),
            ]
            for cat, a, tot in assessments:
                pct = random.uniform(0.15, 0.38) if low else random.uniform(0.60, 0.95)
                db.add(m.Mark(
                    student_id=s.id,
                    course_id=course_obj.id,
                    category=cat,
                    assessment=a,
                    obtained=round(pct * tot, 1),
                    total=tot
                ))

    # Initial pool of 12 students for SE 331
    names_100 = [
        "Rafi Ahmed", "Nusrat Jahan", "Tanvir Hasan", "Sadia Islam", "Mahin Chowdhury", "Farhana Akter",
        "Imran Hossain", "Mim Sultana", "Arif Rahman", "Tasnim Ara", "Shakib Khan", "Jannat Ferdous"
    ]
    students_100 = []
    for i, n in enumerate(names_100, 1):
        s = m.Student(student_code=f"241-35-{100+i}", name=n, email=f"s{i}@diu.edu.bd")
        db.add(s)
        students_100.append(s)
    db.flush()

    # SE 331 cohort (12 students: 2 critical, 4 warning, 6 ok)
    profiles_se331 = [
        "good", "good", "poor_att", "poor_marks", "both", "good",
        "poor_att", "good", "poor_marks", "both", "good", "good"
    ]
    seed_cohort(course_se331, list(zip(students_100, profiles_se331)), datetime.date(2026, 9, 1))

    # Create login accounts (Password123) for 7 SE 331 students: 2 Safe (s1,s2), 3 Warning (s3,s4,s7), 2 Critical (s5,s10)
    shared_pw_hash = hash_password("Password123")
    for idx in [0, 1, 2, 3, 4, 6, 9]:
        st_obj = students_100[idx]
        db.add(m.User(
            name=st_obj.name,
            email=st_obj.email,
            hashed_password=shared_pw_hash,
            role="student",
        ))
    db.flush()

    # SE 412 cohort (Second faculty: 5 students)
    profiles_se412 = ["good", "poor_att", "poor_marks", "good", "both"]
    seed_cohort(course_se412, list(zip(students_100[:5], profiles_se412)), datetime.date(2026, 9, 1))

    # Create new students with 241-35-2xx codes for SE 311 and CSE 221
    names_200 = [
        ("241-35-201", "Hasibul Hasan", "hasib.201@diu.edu.bd"),
        ("241-35-202", "Mehedi Hasan", "mehedi.202@diu.edu.bd"),
        ("241-35-203", "Anika Tabassum", "anika.203@diu.edu.bd"),
        ("241-35-204", "Kazi Nazmul", "nazmul.204@diu.edu.bd"),
        ("241-35-205", "Sabrina Sharmin", "sabrina.205@diu.edu.bd"),
        ("241-35-206", "Tariqul Islam", "tariq.206@diu.edu.bd"),
        ("241-35-207", "Lamia Rahman", "lamia.207@diu.edu.bd"),
        ("241-35-208", "Fahim Faisal", "fahim.208@diu.edu.bd"),
        ("241-35-209", "Rifat Jahan", "rifat.209@diu.edu.bd"),
        ("241-35-210", "Shahriar Kabir", "shahriar.210@diu.edu.bd"),
    ]
    students_200 = {}
    for code, name, email in names_200:
        s = m.Student(student_code=code, name=name, email=email)
        db.add(s)
        students_200[code] = s
    db.flush()

    # SE 311 cohort (11 students: 6 reused from SE 331 + 5 new students with 241-35-2xx):
    # Profiles designed to give a distinct summary:
    # 3 critical, 3 warning, 5 ok
    students_se311 = [
        students_100[0], students_100[1], students_100[2],
        students_100[3], students_100[4], students_100[5],
        students_200["241-35-201"], students_200["241-35-202"],
        students_200["241-35-203"], students_200["241-35-204"],
        students_200["241-35-205"]
    ]
    profiles_se311 = [
        "both", "both", "both", "poor_att", "poor_marks",
        "poor_att", "good", "good", "good", "good", "good"
    ]
    seed_cohort(course_se311, list(zip(students_se311, profiles_se311)), datetime.date(2026, 9, 2))

    # CSE 221 cohort (10 students: 5 reused from SE 331 + 5 new students with 241-35-2xx):
    # Profiles designed to give another distinct summary:
    # 1 critical, 4 warning, 5 ok
    students_cse221 = [
        students_100[6], students_100[7], students_100[8],
        students_100[9], students_100[10],
        students_200["241-35-206"], students_200["241-35-207"],
        students_200["241-35-208"], students_200["241-35-209"],
        students_200["241-35-210"]
    ]
    profiles_cse221 = [
        "both", "poor_marks", "poor_att", "poor_marks",
        "poor_att", "good", "good", "good", "good", "good"
    ]
    seed_cohort(course_cse221, list(zip(students_cse221, profiles_cse221)), datetime.date(2026, 9, 3))

    # 6. Seed Sample Notifications
    now = datetime.datetime.now(datetime.timezone.utc)
    sample_notifications = [
        # Faculty notifications (1 unread, 1 read)
        m.Notification(
            user_id=demo_faculty.id,
            title="Assessment Deadline",
            message="Midterm marks submission for SE 331 is due this Friday.",
            link="#marks",
            is_read=False,
            created_at=now - datetime.timedelta(hours=2)
        ),
        m.Notification(
            user_id=demo_faculty.id,
            title="Counselling Request",
            message="Tanvir Rahman submitted a counselling request regarding SE 331.",
            link="#requests",
            is_read=False,
            created_at=now - datetime.timedelta(hours=5)
        ),
        m.Notification(
            user_id=demo_faculty.id,
            title="Welcome to Acadex",
            message="Your faculty account is active with 3 assigned courses.",
            link="#overview",
            is_read=True,
            created_at=now - datetime.timedelta(days=2)
        ),
        # Dept Head notifications
        m.Notification(
            user_id=demo_dept_head.id,
            title="Department Danger Zone Report",
            message="4 students flagged in danger zone across SE 331 and SE 311.",
            link="#overview",
            is_read=False,
            created_at=now - datetime.timedelta(hours=1)
        ),
        m.Notification(
            user_id=demo_dept_head.id,
            title="Curriculum Assessment Review",
            message="Syllabus weighting schemes for Fall 2026 have been approved.",
            link="#setup",
            is_read=True,
            created_at=now - datetime.timedelta(days=1)
        ),
        # Student notifications
        m.Notification(
            user_id=demo_student_user.id,
            title="Quiz 2 Marks Available",
            message="Quiz 2 marks have been published for SE 331.",
            link="#marks",
            is_read=False,
            created_at=now - datetime.timedelta(hours=3)
        ),
        m.Notification(
            user_id=demo_student_user.id,
            title="Attendance Summary",
            message="Your attendance for the current semester is in good standing.",
            link="#overview",
            is_read=True,
            created_at=now - datetime.timedelta(days=3)
        )
    ]
    db.add_all(sample_notifications)

    # 7. Seed Initial Audit Logs
    sample_audit_logs = [
        m.AuditLog(
            user_id=demo_faculty.id,
            action="CREATE_COURSE",
            entity_type="course",
            entity_id=str(course_se331.id),
            details='{"code": "SE 331", "name": "Software Engineering Design"}',
            created_at=now - datetime.timedelta(days=10)
        ),
        m.AuditLog(
            user_id=demo_faculty.id,
            action="UPDATE_ASSESSMENT_PLAN",
            entity_type="assessment_plan",
            entity_id=str(course_se331.id),
            details='{"course_code": "SE 331", "total_marks": 105.0}',
            created_at=now - datetime.timedelta(days=5)
        ),
        m.AuditLog(
            user_id=demo_dept_head.id,
            action="REVIEW_DEPARTMENT_METRICS",
            entity_type="system",
            entity_id="dept_cse",
            details='{"action": "Standing inspection for 4 running courses"}',
            created_at=now - datetime.timedelta(days=1)
        ),
    ]
    db.add_all(sample_audit_logs)

    # 8. FR-05: Seed Sample Academic Requests & Counselling Slots
    sample_requests = [
        m.AcademicRequest(
            student_id=demo_student_user.id,
            course_id=course_se331.id,
            faculty_id=demo_faculty.id,
            category="grade_review",
            subject="Quiz 2 score review request",
            description="I believe question 3 was marked incorrectly according to the answer key.",
            status="pending",
            created_at=now - datetime.timedelta(days=1),
            updated_at=now - datetime.timedelta(days=1)
        ),
        m.AcademicRequest(
            student_id=demo_student_user.id,
            course_id=course_se331.id,
            faculty_id=demo_faculty.id,
            category="attendance_issue",
            subject="Attendance discrepancy on Nov 10",
            description="I was present in class on Nov 10 but marked absent on the portal. Medical slip attached.",
            status="in_review",
            faculty_remark="Checking the physical attendance sheet.",
            created_at=now - datetime.timedelta(days=2),
            updated_at=now - datetime.timedelta(hours=4)
        ),
        m.AcademicRequest(
            student_id=demo_student_user.id,
            course_id=course_se331.id,
            faculty_id=demo_faculty.id,
            category="makeup_exam",
            subject="Makeup quiz request for SE 331 Quiz 1",
            description="Missed Quiz 1 due to university-approved hackathon participation; attached official letter.",
            status="resolved",
            faculty_remark="Approved and makeup quiz score recorded in SE 331.",
            created_at=now - datetime.timedelta(days=4),
            updated_at=now - datetime.timedelta(days=1)
        )
    ]
    db.add_all(sample_requests)
    db.flush()

    # Counselling Slots for Demo Faculty
    slot_mon = m.CounsellingSlot(
        faculty_id=demo_faculty.id,
        day_of_week="Monday",
        start_time="10:00 AM",
        end_time="11:30 AM",
        room_or_link="Room 402, AB-4",
        is_active=True
    )
    slot_wed = m.CounsellingSlot(
        faculty_id=demo_faculty.id,
        day_of_week="Wednesday",
        start_time="02:00 PM",
        end_time="03:30 PM",
        room_or_link="https://meet.google.com/acadex-counsel",
        is_active=True
    )
    db.add_all([slot_mon, slot_wed])
    db.flush()

    # 1 Sample Booked Appointment on next Monday
    days_ahead = (0 - now.weekday() + 7) % 7
    if days_ahead == 0:
        days_ahead = 7
    appt_date = (now + datetime.timedelta(days=days_ahead)).date()
    sample_appt = m.CounsellingAppointment(
        slot_id=slot_mon.id,
        student_id=demo_student_user.id,
        faculty_id=demo_faculty.id,
        appointment_date=appt_date,
        topic="Discuss project proposal and mid-term marks",
        status="booked"
    )
    sample_appt_2 = m.CounsellingAppointment(
        slot_id=slot_mon.id,
        student_id=demo_student_user.id,
        faculty_id=demo_faculty.id,
        appointment_date=appt_date + datetime.timedelta(days=7),
        topic="SE 331 Design Patterns project architecture feedback",
        status="booked"
    )
    db.add_all([sample_appt, sample_appt_2])

    # 10. Sample Tasks for Demo Faculty (FR-06)
    sample_tasks = [
        m.FacultyTask(
            faculty_id=demo_faculty.id,
            course_id=course_se331.id,
            title="Prepare Midterm Question Paper for SE 331",
            description="Draft and finalize 30-mark midterm question paper covering design patterns and architectural styles.",
            priority="urgent",
            due_date=now.date() + datetime.timedelta(days=2),
            status="todo",
            is_auto_generated=False
        ),
        m.FacultyTask(
            faculty_id=demo_faculty.id,
            course_id=course_cse221.id,
            title="Review Lab 4 Submissions for CSE 221",
            description="Evaluate binary search tree laboratory codes submitted on the online portal.",
            priority="medium",
            due_date=now.date() + datetime.timedelta(days=5),
            status="in_progress",
            is_auto_generated=False
        ),
        m.FacultyTask(
            faculty_id=demo_faculty.id,
            course_id=course_se331.id,
            title="Publish SE 331 Midterm Marks & Danger Zone Report",
            description="Upload verified midterm grades and schedule counselling for flagged SE 331 students.",
            priority="high",
            due_date=now.date() + datetime.timedelta(days=3),
            status="todo",
            is_auto_generated=False
        ),
        m.FacultyTask(
            faculty_id=demo_faculty.id,
            course_id=course_se331.id,
            title="Finalize SE 331 Design Pattern Project Rubric",
            description="Confirm presentation and assignment evaluation criteria for SE 331.",
            priority="low",
            due_date=now.date() + datetime.timedelta(days=7),
            status="done",
            is_auto_generated=False
        ),
    ]
    db.add_all(sample_tasks)

    # 11. Sample Weekly Class Schedule Slots for Demo Faculty (FR-06)
    sample_schedules = [
        m.ClassSchedule(
            faculty_id=demo_faculty.id,
            course_id=course_se331.id,
            day_of_week="Sunday",
            start_time="08:30 AM",
            end_time="10:00 AM",
            room="Room 602, AB-4",
            class_type="lecture"
        ),
        m.ClassSchedule(
            faculty_id=demo_faculty.id,
            course_id=course_se311.id,
            day_of_week="Tuesday",
            start_time="10:00 AM",
            end_time="11:30 AM",
            room="Room 604, AB-4",
            class_type="lecture"
        ),
        m.ClassSchedule(
            faculty_id=demo_faculty.id,
            course_id=course_cse221.id,
            day_of_week="Thursday",
            start_time="01:30 PM",
            end_time="03:30 PM",
            room="Lab 3, AB-4",
            class_type="lab"
        )
    ]
    db.add_all(sample_schedules)
    db.flush()

    # 13. Create Demo AI Chat Sessions & Messages (FR-07)
    sample_chat_session = m.AIChatSession(
        faculty_id=demo_faculty.id,
        course_id=course_se331.id,
        title="SE 331 Danger Zone Student Intervention"
    )
    db.add(sample_chat_session)
    db.flush()

    sample_chat_messages = [
        m.AIChatMessage(
            session_id=sample_chat_session.id,
            role="user",
            content="Which students in SE 331 are currently in the Critical danger zone and need urgent counselling?"
        ),
        m.AIChatMessage(
            session_id=sample_chat_session.id,
            role="assistant",
            content="### Academic Performance & Risk Assessment: SE 331 (Design Patterns)\n\nBased on continuous evaluation metrics, 2 students have triggered multiple risk thresholds:\n\n- **Tanvir Rahman** (`201-15-1101`): Quiz score 6.0/15, Attendance 58% (below 60% requirement).\n- **Farhan Ahmed** (`201-15-1105`): Midterm score 11.5/30, 2 missed quizzes.\n\n**Immediate Recommendations:**\n1. Schedule 1-on-1 counselling slots during your Tuesday routine.\n2. Issue a formal Academic Performance Warning email via the Templates tab.\n3. Highlight that achieving 40% aggregate in Final-Term is still reachable."
        )
    ]
    db.add_all(sample_chat_messages)

    # 14. Create Demo Generated Templates (FR-07)
    sample_templates = [
        m.GeneratedTemplate(
            faculty_id=demo_faculty.id,
            course_id=course_se331.id,
            template_type="syllabus",
            title="Course Syllabus: SE 331 - Design Patterns",
            content="# SE 331: Design Patterns\n**Department of Software Engineering**\n**Instructor:** Dr. Kamrul Hasan\n\n---\n\n## 1. Course Overview\nThis course introduces foundational object-oriented design patterns including Creational, Structural, and Behavioral patterns.\n\n## 2. Assessment Plan\n- Quizzes (Best 3/4): 15%\n- Midterm Exam: 30%\n- Project & Presentation: 8%\n- Class Attendance: 7%\n- Final-Term Exam: 40%\n**Total: 100%**"
        ),
        m.GeneratedTemplate(
            faculty_id=demo_faculty.id,
            course_id=course_se331.id,
            template_type="warning_email",
            title="Academic Advisory: Performance Intervention - SE 331",
            content="**Subject:** Academic Performance Advisory - SE 331\n**From:** Dr. Kamrul Hasan <faculty@diu.edu.bd>\n\n---\n\nDear Student,\n\nOur continuous assessment records indicate that your current quiz marks and attendance have entered the Danger Zone for SE 331.\n\nPlease schedule an appointment through Acadex Counselling hours immediately to discuss recovery steps before the Final-Term."
        )
    ]
    db.add_all(sample_templates)

    # 15. Create Demo Recommendation Letters (FR-08)
    sample_recommendations = [
        m.RecommendationLetter(
            verification_code="REC-DIU-20268800",
            student_id=demo_student_user.id,
            faculty_id=demo_faculty.id,
            course_id=course_se331.id,
            purpose="graduate_admission",
            target_institution="Stanford University",
            student_achievements="1st Runner-Up in National Hackathon 2025, Published research paper on Automated Static Code Analysis, ACM ICPC Regionalist.",
            status="requested",
            letter_content=None,
            faculty_remarks=None,
            created_at=datetime.datetime.utcnow() - datetime.timedelta(days=2),
            finalized_at=None
        ),
        m.RecommendationLetter(
            verification_code="REC-DIU-20268801",
            student_id=demo_student_user.id,
            faculty_id=demo_faculty.id,
            course_id=course_se331.id,
            purpose="scholarship",
            target_institution="DAAD German Academic Exchange Service",
            student_achievements="Dean's Honor List for 4 consecutive terms, Co-author of IEEE conference paper on Machine Learning in Academic Risk Detection.",
            status="finalized",
            faculty_remarks="Exceptional candidate with outstanding academic rigor and research discipline.",
            created_at=datetime.datetime.utcnow() - datetime.timedelta(days=5),
            finalized_at=datetime.datetime.utcnow() - datetime.timedelta(days=1),
            letter_content=(
                "# DAFFODIL INTERNATIONAL UNIVERSITY\n"
                "**Faculty of Science & Information Technology | Department of Computer Science & Engineering**  \n"
                "Daffodil Smart City, Birulia, Savar, Dhaka-1216, Bangladesh | Web: www.daffodilvarsity.edu.bd  \n\n"
                "---\n\n"
                "**OFFICIAL LETTER OF RECOMMENDATION**  \n"
                "**Official Verification Code:** `REC-DIU-20268801`  \n"
                f"**Date of Issuance:** {(datetime.date.today() - datetime.timedelta(days=1)).strftime('%B %d, %Y')}  \n\n"
                "**To:**  \n"
                "The Admissions & Selection Committee / Evaluation Panel  \n"
                "**DAAD German Academic Exchange Service**  \n\n"
                "**Subject: Official Letter of Recommendation for Tanvir Rahman for Academic Scholarship / Fellowship Award**  \n\n"
                "Dear Selection Committee Members,\n\n"
                "It is with immense pleasure and without hesitation that I write this letter of recommendation for **Tanvir Rahman**, "
                "who is applying for the **Academic Scholarship / Fellowship Award** at **DAAD German Academic Exchange Service**. "
                "As Associate Professor in the Department of Computer Science & Engineering at Daffodil International University (DIU), "
                "I have instructed Tanvir throughout multiple core undergraduate engineering courses and closely monitored his technical growth.\n\n"
                "### 1. Academic Record & Technical Acumen\n"
                "Throughout our academic engagement, Tanvir demonstrated rigorous problem-solving capacity and exceptional diligence in coursework:\n\n"
                "- **SE 331: Software Engineering Design** — Earned Grade / Score: **88.5%** *(Status: Safe / High Standing)*\n\n"
                "Tanvir consistently ranked among the highest performers in software architecture assessments, continuous algorithmic design quizzes, "
                "and hands-on laboratory implementations.\n\n"
                "### 2. Practical Projects & Co-Curricular Achievements\n"
                "In addition to exemplary course grades, Tanvir has demonstrated remarkable initiative:\n\n"
                "> Dean's Honor List for 4 consecutive terms, Co-author of IEEE conference paper on Machine Learning in Academic Risk Detection.\n\n"
                "### 3. Personal Character & Professional Attributes\n"
                "Tanvir possesses the highest standards of academic integrity, intellectual curiosity, and communicative maturity. "
                "He collaborates effortlessly in project groups and approaches complex engineering challenges with composure and tenacity.\n\n"
                "### 4. Unreserved Recommendation & Endorsement\n"
                "I give Tanvir Rahman my highest and unreserved recommendation for the DAAD Scholarship. I am confident he will make significant "
                "scholarly contributions. Please contact me at `faculty@diu.edu.bd` for any additional inquiries.\n\n"
                "Respectfully submitted,  \n\n"
                "**Dr. Kamrul Hasan**  \n"
                "Associate Professor  \n"
                "Department of Computer Science & Engineering  \n"
                "Daffodil International University (DIU)  \n"
                "Email: faculty@diu.edu.bd  \n\n"
                "---\n"
                "*Verification Notice: This institutional document was generated and officially authenticated via the DIU Acadex Platform. "
                "Its authenticity can be verified at the Acadex Public Verification Portal using Verification Code: **REC-DIU-20268801**.*"
            )
        )
    ]
    db.add_all(sample_recommendations)

    # Finalized recommendation notification for demo student
    rec_notif = m.Notification(
        user_id=demo_student_user.id,
        title="Recommendation Letter Finalized",
        message="Your recommendation letter for DAAD German Academic Exchange Service has been finalized by Dr. Kamrul Hasan. Verification code: REC-DIU-20268801.",
        link="#recommendations",
        is_read=False
    )
    db.add(rec_notif)

    db.commit()
    if verbose:
        print("Seeding completed successfully.")
        print("Demo Faculty: faculty@diu.edu.bd (Password: Password123) -> Owns SE 331, SE 311, CSE 221 (Plans: 105)")
        print("Other Faculty: sadia.faculty@diu.edu.bd (Password: Password123) -> Owns SE 412 (Plan: 100)")
        print("Demo Dept Head: head@diu.edu.bd (Password: Password123) -> Role: dept_head")
        print("Demo Student: student@diu.edu.bd (Password: Password123) -> Role: student")

    return db


def seed_if_empty(verbose=False):
    """Idempotent startup seeder: seeds demo users and sample courses only if DB has no users."""
    Base.metadata.create_all(engine)
    db = SessionLocal()
    try:
        has_demo_faculty = db.query(m.User).filter(m.User.email == "faculty@diu.edu.bd").first() is not None
        has_demo_student = db.query(m.User).filter(m.User.email == "student@diu.edu.bd").first() is not None
        has_demo_head = db.query(m.User).filter(m.User.email == "head@diu.edu.bd").first() is not None
        has_demo_admin = db.query(m.User).filter(m.User.email == "admin@diu.edu.bd").first() is not None
        user_count = db.query(m.User).count()

        if user_count == 0:
            db.close()
            return seed_database(verbose=verbose)

        # Ensure demo accounts exist even if DB was partially populated
        if not (has_demo_faculty and has_demo_student and has_demo_head and has_demo_admin):
            if not has_demo_faculty:
                db.add(m.User(name="Dr. Kamrul Hasan", email="faculty@diu.edu.bd", hashed_password=hash_password("Password123"), role="faculty"))
            if not has_demo_head:
                db.add(m.User(name="Prof. Dr. Syed Akhter Hossain", email="head@diu.edu.bd", hashed_password=hash_password("Password123"), role="dept_head"))
            if not has_demo_admin:
                db.add(m.User(name="System Admin", email="admin@diu.edu.bd", hashed_password=hash_password("Password123"), role="admin"))
            if not has_demo_student:
                db.add(m.User(name="Tanvir Rahman", email="student@diu.edu.bd", hashed_password=hash_password("Password123"), role="student"))
                if not db.query(m.Student).filter(m.Student.email == "student@diu.edu.bd").first():
                    db.add(m.Student(student_code="241-35-301", name="Tanvir Rahman", email="student@diu.edu.bd"))
            db.commit()
        return db
    except Exception:
        db.rollback()
        raise
    finally:
        db.close()


if __name__ == "__main__":
    import sys
    if "--reset" in sys.argv:
        seed_database(verbose=True)
    else:
        seed_if_empty(verbose=True)
