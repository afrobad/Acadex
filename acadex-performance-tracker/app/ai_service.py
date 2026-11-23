"""Shared AI Service Layer (app/ai_service.py)

Reusable service supporting:
- FR-07: Context-Aware Faculty AI Assistant & Academic Template Generator
- FR-08: Student Performance Insights & AI Recommendation Generator

Operates in dual mode:
1. Live LLM (Gemini or OpenAI) if GEMINI_API_KEY or OPENAI_API_KEY is configured.
2. Offline / Deterministic Generator: If no API key is set, or if an API call fails/times out,
   seamlessly synthesizes rich, data-driven, structured responses with zero downtime.
"""

import os
import datetime
from typing import Optional, List, Dict, Any
import httpx

GEMINI_API_KEY = os.getenv("GEMINI_API_KEY", "").strip()
OPENAI_API_KEY = os.getenv("OPENAI_API_KEY", "").strip()
LLM_TIMEOUT_SECONDS = float(os.getenv("AI_SERVICE_TIMEOUT", "4.0"))


# ============================================================================
# LLM INTEGRATION HELPERS
# ============================================================================

def _call_gemini_api(system_prompt: str, user_prompt: str, api_key: str) -> Optional[str]:
    """Invoke Google Gemini REST API using httpx."""
    url = f"https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent?key={api_key}"
    payload = {
        "contents": [
            {
                "role": "user",
                "parts": [{"text": f"System Context:\n{system_prompt}\n\nTask:\n{user_prompt}"}]
            }
        ],
        "generationConfig": {
            "temperature": 0.4,
            "maxOutputTokens": 1500
        }
    }
    try:
        with httpx.Client(timeout=LLM_TIMEOUT_SECONDS) as client:
            resp = client.post(url, json=payload)
            if resp.status_code == 200:
                data = resp.json()
                candidates = data.get("candidates", [])
                if candidates:
                    parts = candidates[0].get("content", {}).get("parts", [])
                    if parts and "text" in parts[0]:
                        return parts[0]["text"].strip()
    except Exception:
        pass
    return None


def _call_openai_api(system_prompt: str, messages: List[Dict[str, str]], api_key: str) -> Optional[str]:
    """Invoke OpenAI REST API using httpx."""
    url = "https://api.openai.com/v1/chat/completions"
    headers = {
        "Authorization": f"Bearer {api_key}",
        "Content-Type": "application/json"
    }
    chat_history = [{"role": "system", "content": system_prompt}]
    for m in messages:
        chat_history.append({"role": m["role"], "content": m["content"]})

    payload = {
        "model": "gpt-4o-mini",
        "messages": chat_history,
        "temperature": 0.4,
        "max_tokens": 1500
    }
    try:
        with httpx.Client(timeout=LLM_TIMEOUT_SECONDS) as client:
            resp = client.post(url, json=payload, headers=headers)
            if resp.status_code == 200:
                data = resp.json()
                choices = data.get("choices", [])
                if choices:
                    return choices[0].get("message", {}).get("content", "").strip()
    except Exception:
        pass
    return None


def _try_llm_call(system_prompt: str, messages: List[Dict[str, str]]) -> Optional[str]:
    """Attempts LLM calls according to configured API keys."""
    # 1. Try Gemini
    gemini_key = os.getenv("GEMINI_API_KEY", GEMINI_API_KEY).strip()
    if gemini_key:
        last_user_msg = messages[-1]["content"] if messages else ""
        context_block = "\n".join([f"{m['role'].title()}: {m['content']}" for m in messages[:-1]])
        combined_prompt = f"Conversation History:\n{context_block}\n\nUser Question:\n{last_user_msg}" if context_block else last_user_msg
        res = _call_gemini_api(system_prompt, combined_prompt, gemini_key)
        if res:
            return res

    # 2. Try OpenAI
    openai_key = os.getenv("OPENAI_API_KEY", OPENAI_API_KEY).strip()
    if openai_key:
        res = _call_openai_api(system_prompt, messages, openai_key)
        if res:
            return res

    return None


# ============================================================================
# DETERMINISTIC RESPONSE GENERATORS (OFFLINE / FALLBACK)
# ============================================================================

def _generate_deterministic_chat(
    user_message: str,
    course_context: Optional[Dict[str, Any]] = None
) -> str:
    """
    Generates structured, professional, academic responses tailored to the faculty's query
    and live course statistics.
    """
    msg_lower = user_message.lower().strip()
    course_code = course_context.get("code") if course_context else None
    course_name = course_context.get("name") if course_context else None
    faculty_name = course_context.get("faculty_name", "Faculty Member") if course_context else "Faculty Member"
    total_enrolled = course_context.get("total_enrolled", 0) if course_context else 0
    critical_count = course_context.get("critical_count", 0) if course_context else 0
    warning_count = course_context.get("warning_count", 0) if course_context else 0
    safe_count = course_context.get("safe_count", 0) if course_context else 0
    avg_marks = course_context.get("avg_marks", 0.0) if course_context else 0.0
    pending_tasks = course_context.get("pending_tasks", []) if course_context else []
    critical_students = course_context.get("critical_students", []) if course_context else []

    # 1. Query about Danger Zone / At-Risk Students / Performance Intervention
    if any(k in msg_lower for k in ["danger", "at risk", "at-risk", "critical", "warning", "fail", "struggl", "intervention"]):
        if course_code:
            crit_names = [f"**{s.get('name')}** (`{s.get('code')}`)" for s in critical_students[:5]]
            crit_list_str = ", ".join(crit_names) if crit_names else "None at this time"
            return (
                f"### Academic Performance & Risk Assessment: {course_code} ({course_name})\n\n"
                f"Based on real-time continuous evaluation data for **{course_code}**, here is the risk breakdown:\n\n"
                f"- **Total Enrolled Students:** {total_enrolled}\n"
                f"- **Critical Danger Zone:** {critical_count} student(s) *(triggered 2+ risk limits)*\n"
                f"- **Warning Danger Zone:** {warning_count} student(s) *(triggered 1 risk limit)*\n"
                f"- **Safe / On Track:** {safe_count} student(s)\n"
                f"- **Cohort Average Marks:** {avg_marks:.1f}%\n\n"
                f"**Immediate Recommended Interventions:**\n"
                f"1. **Targeted Counselling:** Schedule 1-on-1 counselling slots with Critical students: {crit_list_str}.\n"
                f"2. **Continuous Assessment Support:** Consider hosting a targeted remedial session on Midterm and Quiz weak areas.\n"
                f"3. **What-If Advisory:** Remind at-risk students of the Final-Term recovery target (40% course aggregate).\n"
                f"4. **Automated Warning Notice:** Use the **Academic Template Generator** tab to draft an intervention warning email."
            )
        else:
            return (
                "### General Student Risk Intervention Guidelines\n\n"
                "When addressing students in the Danger Zone across courses:\n\n"
                "1. **Early Diagnostic Identification:** Track quiz marks and attendance within the first 4 weeks to intervene before Midterm.\n"
                "2. **Counselling Hours:** Open recurring office slots in Acadex (`Counselling Appointments`) so students can book guidance.\n"
                "3. **Milestone Feedback:** Break large assignments into smaller checkpoints to prevent end-of-semester failure.\n\n"
                "*Tip: Select a specific course from the dropdown above to analyze live student risk figures and danger badges.*"
            )

    # 2. Query about Quizzes, Exams, Assessments, or Marks
    if any(k in msg_lower for k in ["quiz", "exam", "test", "question", "assessment", "rubric", "midterm", "final", "mark"]):
        c_prefix = f"for **{course_code} ({course_name})**" if course_code else "for university courses"
        return (
            f"### Assessment & Evaluation Strategy {c_prefix}\n\n"
            f"Here are pedagogical recommendations for structuring assessments:\n\n"
            f"1. **Bloom's Taxonomy Balance:**\n"
            f"   - *Remembering & Understanding (30%):* Core definitions, syntax, and foundational principles.\n"
            f"   - *Application & Analysis (50%):* Problem-solving scenarios, code/case analysis, and algorithmic tracing.\n"
            f"   - *Evaluation & Creation (20%):* System architecture design, open-ended optimizations, or essay reflections.\n"
            f"2. **Transparent Marking Rubrics:**\n"
            f"   - Ensure each assessment item has explicit criteria for clarity, technical depth, and presentation.\n"
            f"   - You can use the **Academic Template Generator** to generate a 4-tier rubric table instantly.\n"
            f"3. **Course Alignment:** Ensure total assessment weights sum to exactly 100 marks as enforced in FR-04."
        )

    # 3. Query about Tasks, Schedule, or Faculty Workload
    if any(k in msg_lower for k in ["task", "schedule", "routine", "todo", "to-do", "deadline", "workload"]):
        if course_code and pending_tasks:
            task_bullets = "\n".join([f"- **{t.get('title')}** (Priority: `{t.get('priority')}`, Status: `{t.get('status')}`)" for t in pending_tasks[:4]])
            return (
                f"### Task & Routine Status for {course_code}\n\n"
                f"You currently have active tasks tracked for this course:\n\n"
                f"{task_bullets}\n\n"
                f"**Recommendation:** Prioritize high-urgency items before entering next week's class routine."
            )
        else:
            return (
                "### Faculty Routine & Task Management Best Practices\n\n"
                "1. **Automate Routine Checks:** Use the `Smart Auto-Suggest Tasks` feature on the Tasks & Schedule tab to detect unrecorded marks and pending student tickets.\n"
                "2. **Routine Conflict Prevention:** Keep your weekly lecture/lab routine updated in Acadex to prevent double-booking counselling slots.\n"
                "3. **Batch Mark Recording:** Record marks promptly within 72 hours of assessment completion to maintain accurate Danger Zone alerts."
            )

    # 4. Default Context-Aware Academic Assistant Response
    c_info = f" assigned to **{course_code} - {course_name}**" if course_code else ""
    return (
        f"### Acadex Faculty Assistant\n\n"
        f"Hello {faculty_name}! I am your AI academic co-pilot{c_info}.\n\n"
        f"**How I can assist you today:**\n"
        f"- **Performance Analysis:** Ask *'Who is at risk in this course?'* or *'How can I help students struggling with quizzes?'*\n"
        f"- **Assessment Design:** Ask *'Draft a quiz question structure'* or *'Suggest rubric criteria for final project.'*\n"
        f"- **Document Templates:** Switch to the **Academic Template Generator** tab to produce syllabi, formal notices, exam instructions, or warning letters.\n\n"
        f"*All recommendations align with institutional standards and live cohort metrics.*"
    )


def _generate_deterministic_template(
    template_type: str,
    course_context: Optional[Dict[str, Any]] = None,
    topic_or_context: Optional[str] = None,
    tone: str = "formal"
) -> Dict[str, str]:
    """Generates structured, production-ready academic document templates in Markdown."""
    course_code = course_context.get("code", "CSE-XXX") if course_context else "CSE-XXX"
    course_name = course_context.get("name", "Academic Course") if course_context else "Academic Course"
    faculty_name = course_context.get("faculty_name", "Dr. Faculty Member") if course_context else "Dr. Faculty Member"
    today_str = datetime.date.today().strftime("%B %d, %Y")
    topic = (topic_or_context or "").strip()

    t_type = (template_type or "").lower().strip()

    if t_type == "syllabus":
        title = f"Course Syllabus: {course_code} - {course_name}"
        focus_note = f"\n**Course Focus / Special Topics:** {topic}\n" if topic else ""
        content = (
            f"# {course_code}: {course_name}\n"
            f"**Department of Computer Science & Engineering**  \n"
            f"**Instructor:** {faculty_name} | **Term:** Fall / Spring Semester | **Date:** {today_str}  \n"
            f"**Office Hours:** Check Acadex Counselling Portal | **Email:** faculty@diu.edu.bd  \n\n"
            f"---\n\n"
            f"## 1. Course Overview\n"
            f"Welcome to **{course_code}: {course_name}**. This course provides rigorous theoretical foundations "
            f"and hands-on practical applications. Students develop problem-solving abilities and system design skills "
            f"aligned with ABET engineering accreditation criteria.\n"
            f"{focus_note}\n"
            f"## 2. Course Learning Outcomes (CLOs)\n"
            f"By the end of this course, students will be able to:\n"
            f"- **CLO-1 (Cognitive - Analyze):** Formulate computational models and articulate fundamental domain concepts.\n"
            f"- **CLO-2 (Psychomotor - Implement):** Design, implement, and benchmark robust solutions to real-world problems.\n"
            f"- **CLO-3 (Affective - Professional Ethics):** Collaborate ethically in teams and adhere to academic integrity standards.\n\n"
            f"## 3. Assessment & Grading Scheme (100 Marks Total)\n"
            f"| Assessment Component | Weight | Description |\n"
            f"| :--- | :--- | :--- |\n"
            f"| **Continuous Quizzes** | 15% | Best 3 out of 4 scheduled in-class quizzes |\n"
            f"| **Assignments & Homework** | 5% | Hands-on laboratory problem sets |\n"
            f"| **Class Attendance & Participation** | 7% | Regular attendance (min 60% requirement) |\n"
            f"| **Project / Presentation** | 8% | Group project deliverable and oral defense |\n"
            f"| **Midterm Examination** | 25% | Comprehensive mid-semester written assessment |\n"
            f"| **Final-Term Examination** | 40% | Department-wide summative examination |\n"
            f"| **Total** | **100%** | Acadex Normalized Assessment Plan |\n\n"
            f"## 4. Academic Integrity & Course Policies\n"
            f"- **Attendance Rule:** Students falling below 60% attendance will trigger Acadex Danger Zone alerts.\n"
            f"- **Late Submissions:** 10% penalty per calendar day; no submissions accepted after solution publication.\n"
            f"- **Zero-Tolerance Plagiarism:** Unattributed copying results in an automatic zero and departmental disciplinary review."
        )

    elif t_type == "notice":
        subject_line = topic if topic else f"Important Class Schedule & Assessment Update for {course_code}"
        title = f"Academic Notice: {subject_line}"
        content = (
            f"**DAFFODIL INTERNATIONAL UNIVERSITY**  \n"
            f"**Department of Computer Science and Engineering**  \n"
            f"**Date:** {today_str}  \n"
            f"**Course:** {course_code} - {course_name}  \n\n"
            f"---\n\n"
            f"### **NOTICE: {subject_line.upper()}**\n\n"
            f"Dear Students,\n\n"
            f"Please take note of the following official announcement regarding **{course_code} ({course_name})**:\n\n"
            f"{topic if topic else 'All enrolled students are hereby informed about the upcoming continuous assessment schedule and deadlines. Please ensure full attendance and timely preparation.'}\n\n"
            f"**Key Action Items & Guidelines:**\n"
            f"1. **Verification:** Check your updated marks and attendance records in the Acadex Student Portal.\n"
            f"2. **Queries & Conflicts:** Any schedule conflicts or attendance queries must be submitted via the Acadex Academic Requests tab within 3 working days.\n"
            f"3. **Office Hours:** Students requiring clarification may book an appointment via the Counselling module.\n\n"
            f"Best regards,  \n\n"
            f"**{faculty_name}**  \n"
            f"Course Instructor, {course_code}  \n"
            f"Department of Computer Science & Engineering"
        )

    elif t_type == "exam_guideline":
        exam_topic = topic if topic else "Midterm / Final-Term Examination"
        title = f"Exam Guidelines & Code of Conduct: {course_code}"
        content = (
            f"# Examination Guidelines & Instructions\n"
            f"**Course:** {course_code} - {course_name}  \n"
            f"**Instructor:** {faculty_name} | **Date:** {today_str}  \n"
            f"**Subject:** {exam_topic}  \n\n"
            f"---\n\n"
            f"### 1. General Examination Instructions\n"
            f"- **Arrival:** Students must be seated in their designated examination hall at least **15 minutes** before commencement.\n"
            f"- **Identification:** Valid DIU Student ID card is strictly mandatory on the desk at all times.\n"
            f"- **Stationery:** Bring your own pens, pencils, rulers, and non-programmable scientific calculators. Borrowing is prohibited.\n\n"
            f"### 2. Permitted & Prohibited Materials\n"
            f"- **Allowed:** Approved writing materials and admit card.\n"
            f"- **Strictly Prohibited:** Smartwatches, mobile phones, programmable devices, loose sheets, or unauthorized electronic aids.\n"
            f"- **Device Rule:** All mobile devices must be switched off and deposited at the invigilator's desk.\n\n"
            f"### 3. Question Pattern & Time Allocation\n"
            f"- **Duration:** 2 Hours (120 Minutes).\n"
            f"- **Section A (Analytical/Short Answer):** 20 marks — Answer all questions.\n"
            f"- **Section B (Problem Solving & Design):** 30 marks — Detailed step-by-step solutions with diagrams.\n\n"
            f"### 4. Academic Integrity & Disciplinary Action\n"
            f"Any student found attempting unfair means, communicating during the exam, or possessing unauthorized notes "
            f"will face immediate paper cancellation and reporting to the Central Examination Disciplinary Committee."
        )

    elif t_type == "warning_email":
        student_issue = topic if topic else "Continuous Assessment and Attendance Shortage"
        tone_descriptor = "Urgent Notice" if tone == "firm" else "Academic Advisory"
        title = f"{tone_descriptor}: Academic Performance Intervention - {course_code}"
        
        greeting = "Dear Student,"
        if tone == "firm":
            salutation = (
                f"This is an official academic warning regarding your current performance in **{course_code}: {course_name}**. "
                f"Our records indicate that you have breached critical performance thresholds ({student_issue})."
            )
            action_demand = (
                f"**Mandatory Action Required:** You are required to meet with me during office counselling hours within the next "
                f"48 hours. Continued negligence will lead to debarment from the final semester examination pursuant to DIU academic policies."
            )
        else:  # supportive / formal
            salutation = (
                f"I am reaching out regarding your progress in **{course_code}: {course_name}**. "
                f"According to recent evaluation records ({student_issue}), you are currently entering the Danger Zone for this course."
            )
            action_demand = (
                f"**Recommended Support Steps:** I strongly encourage you to schedule an academic counselling session with me "
                f"through the Acadex portal so we can review your coursework, clarify difficult concepts, and construct an actionable recovery plan."
            )

        content = (
            f"**Subject:** {title}  \n"
            f"**Date:** {today_str}  \n"
            f"**From:** {faculty_name} <faculty@diu.edu.bd>  \n"
            f"**Course:** {course_code} - {course_name}  \n\n"
            f"---\n\n"
            f"{greeting}\n\n"
            f"{salutation}\n\n"
            f"**Current Status Summary:**\n"
            f"- **Flagged Area:** {student_issue}\n"
            f"- **Course Benchmark:** 60% minimum attendance and 40% cumulative assessment pass limit.\n"
            f"- **Risk Level:** Warning / Critical Danger Zone triggered.\n\n"
            f"{action_demand}\n\n"
            f"You still have the opportunity to recover through upcoming assessments if remedial action is taken immediately. "
            f"Please treat this communication with high priority.\n\n"
            f"Sincerely,  \n\n"
            f"**{faculty_name}**  \n"
            f"Course Instructor, {course_code}  \n"
            f"Daffodil International University"
        )

    elif t_type == "rubric":
        rubric_subject = topic if topic else "Laboratory Project & Viva Voce Evaluation"
        title = f"Assessment Rubric: {rubric_subject} ({course_code})"
        content = (
            f"# Marking & Evaluation Rubric: {rubric_subject}\n"
            f"**Course:** {course_code} - {course_name} | **Instructor:** {faculty_name} | **Date:** {today_str}\n\n"
            f"---\n\n"
            f"| Criterion | Weight | Exemplary (85-100%) | Competent (70-84%) | Developing (50-69%) | Inadequate (<50%) |\n"
            f"| :--- | :--- | :--- | :--- | :--- | :--- |\n"
            f"| **1. Technical Correctness & Design** | 35% | Flawless implementation; optimal complexity; robust error handling. | Functional with minor edge-case flaws; good structure. | Partially working; recurring logic bugs or inefficiencies. | Major functional failures; incomplete implementation. |\n"
            f"| **2. Code Quality & Modularity** | 25% | Clean architecture; follows PEP-8 / industry styles; self-documenting. | Well-organized with readable comments and modular functions. | Monolithic structure; sparse comments; inconsistent naming. | Disorganized code; impossible to maintain or test. |\n"
            f"| **3. Analytical Defense & Viva** | 25% | Explains trade-offs masterfully; provides deep conceptual answers. | Confident responses with solid fundamental comprehension. | Struggles with theoretical edge questions; surface answers. | Unable to explain basic code concepts or algorithms. |\n"
            f"| **4. Report & Documentation** | 15% | Professional Markdown/PDF report; clear architecture diagrams. | Complete report covering setup, results, and brief analysis. | Missing experimental results or incomplete explanations. | Incomplete, untidy, or plagiarized documentation. |\n\n"
            f"**Mark Conversion Table:** Total Rubric Score is normalized directly to the **{course_code} Assessment Plan**."
        )

    else:
        title = f"Academic Document: {t_type.title()} - {course_code}"
        content = (
            f"# {title}\n"
            f"**Course:** {course_code} - {course_name} | **Instructor:** {faculty_name} | **Date:** {today_str}\n\n"
            f"---\n\n"
            f"### Context / Details\n"
            f"{topic if topic else 'Custom academic document generated via Acadex AI Assistant.'}\n\n"
            f"Generated on {today_str} by {faculty_name}."
        )

    return {"title": title, "content": content}


# ============================================================================
# PUBLIC SERVICE API
# ============================================================================

def generate_chat_response(
    messages: List[Dict[str, str]],
    course_context: Optional[Dict[str, Any]] = None
) -> str:
    """
    Main entry point for AI Chat interactions.
    Attempts live LLM invocation; seamlessly falls back to deterministic generator on failure.
    """
    if not messages:
        return "How can I assist you with your academic tasks today?"

    last_user_msg = messages[-1]["content"]

    # 1. Check for API keys and attempt LLM call
    gemini_key = os.getenv("GEMINI_API_KEY", GEMINI_API_KEY).strip()
    openai_key = os.getenv("OPENAI_API_KEY", OPENAI_API_KEY).strip()

    if gemini_key or openai_key:
        sys_prompt = (
            "You are Acadex AI, an expert academic assistant for university faculty at Daffodil International University (DIU). "
            "You assist instructors with course management, Bloom's taxonomy assessments, identifying students at risk in the Danger Zone, "
            "and drafting professional academic notices and rubrics. "
            "Provide clear, professional, structured Markdown responses."
        )
        if course_context:
            sys_prompt += f"\nLive Course Context:\n{course_context}"

        llm_response = _try_llm_call(sys_prompt, messages)
        if llm_response:
            return llm_response

    # 2. Seamless fallback to deterministic response generator
    return _generate_deterministic_chat(last_user_msg, course_context)


def generate_template(
    template_type: str,
    topic_or_context: Optional[str] = None,
    tone: Optional[str] = "formal",
    course_context: Optional[Dict[str, Any]] = None
) -> Dict[str, str]:
    """
    Main entry point for Academic Template generation.
    Generates structured, professional academic documents across types:
    syllabus, notice, exam_guideline, warning_email, rubric.
    """
    tone_clean = (tone or "formal").strip().lower()
    t_type_clean = (template_type or "notice").strip().lower()

    # 1. Check for API keys and attempt LLM generation if configured
    gemini_key = os.getenv("GEMINI_API_KEY", GEMINI_API_KEY).strip()
    openai_key = os.getenv("OPENAI_API_KEY", OPENAI_API_KEY).strip()

    if gemini_key or openai_key:
        prompt = (
            f"Generate a complete, ready-to-use academic document template in Markdown.\n"
            f"Document Type: {t_type_clean}\n"
            f"Tone: {tone_clean}\n"
            f"Topic/Context: {topic_or_context or 'Standard course requirements'}\n"
            f"Course Metadata: {course_context}\n"
            f"Provide the output with a title heading and comprehensive markdown sections."
        )
        sys_prompt = "You are an institutional academic document generator for higher education faculty. Return a complete, polished document in Markdown."
        llm_text = _try_llm_call(sys_prompt, [{"role": "user", "content": prompt}])
        if llm_text:
            lines = llm_text.strip().split("\n")
            first_line = lines[0].replace("#", "").strip() if lines else f"{t_type_clean.title()} Template"
            return {"title": first_line, "content": llm_text}

    # 2. Seamless deterministic generation
    return _generate_deterministic_template(
        template_type=t_type_clean,
        course_context=course_context,
        topic_or_context=topic_or_context,
        tone=tone_clean
    )


# ============================================================================
# FR-08: AI RECOMMENDATION LETTER GENERATOR (DUAL MODE)
# ============================================================================

def _generate_deterministic_recommendation(
    student_name: str,
    student_code: Optional[str] = None,
    faculty_name: str = "Dr. Kamrul Hasan",
    faculty_title: str = "Associate Professor, Department of Computer Science & Engineering",
    faculty_email: str = "faculty@diu.edu.bd",
    purpose: str = "graduate_admission",
    target_institution: str = "Target University",
    courses_info: Optional[List[Dict[str, Any]]] = None,
    student_achievements: Optional[str] = None,
    verification_code: str = "REC-DIU-000000"
) -> str:
    """
    Deterministic academic recommendation letter generator with institutional DIU letterhead,
    exact marks, and verification metadata.
    """
    today_str = datetime.date.today().strftime("%B %d, %Y")
    code_str = f" (Student ID: {student_code})" if student_code else ""
    
    purpose_map = {
        "graduate_admission": "Graduate Studies & Research Admission",
        "scholarship": "Academic Scholarship / Fellowship Award",
        "internship": "Professional Technical Internship",
        "job_application": "Full-Time Engineering / Industry Position"
    }
    purpose_display = purpose_map.get((purpose or "").strip().lower(), purpose.replace("_", " ").title())

    # Build academic performance section from database records
    if courses_info:
        course_bullets = []
        for c in courses_info:
            c_code = c.get("code", "CSE")
            c_name = c.get("name", "Computer Science Course")
            pct = c.get("percentage")
            pct_str = f"{pct:.1f}%" if pct is not None else "High Standing"
            status_desc = c.get("status", "Safe / High Standing")
            course_bullets.append(
                f"- **{c_code}: {c_name}** — Earned Grade / Score: **{pct_str}** *(Status: {status_desc})*"
            )
        courses_text = (
            f"Throughout our academic engagement, {student_name} demonstrated rigorous problem-solving capacity "
            f"and exceptional technical diligence in the following coursework under my supervision:\n\n"
            + "\n".join(course_bullets) + "\n\n"
            f"{student_name} consistently ranked among the top performers in continuous assessments, mid-term examinations, "
            f"and hands-on laboratory deliverables, showcasing mastery over algorithmic formulation and system architecture."
        )
    else:
        courses_text = (
            f"During our academic engagement at Daffodil International University, {student_name} consistently displayed "
            f"exemplary commitment to higher-order problem solving, rigorous theoretical understanding, and software design principles."
        )

    # Build achievements endorsement
    if student_achievements and student_achievements.strip():
        achievements_text = (
            f"In addition to exceptional academic achievement, {student_name} has demonstrated remarkable initiative "
            f"and extracurricular leadership:\n\n> {student_achievements.strip()}\n\n"
            f"These accomplishments reflect an exceptional drive toward impactful research, collaborative development, and continuous self-improvement."
        )
    else:
        achievements_text = (
            f"Beyond standard coursework, {student_name} has continually distinguished themselves through peer collaboration, "
            f"creative technical curiosity, and an unwavering commitment to engineering excellence."
        )

    return (
        f"# DAFFODIL INTERNATIONAL UNIVERSITY\n"
        f"**Faculty of Science & Information Technology | Department of Computer Science & Engineering**  \n"
        f"Daffodil Smart City, Birulia, Savar, Dhaka-1216, Bangladesh | Web: www.daffodilvarsity.edu.bd  \n\n"
        f"---\n\n"
        f"**OFFICIAL LETTER OF RECOMMENDATION**  \n"
        f"**Official Verification Code:** `{verification_code}`  \n"
        f"**Date of Issuance:** {today_str}  \n\n"
        f"**To:**  \n"
        f"The Admissions & Selection Committee / Evaluation Panel  \n"
        f"**{target_institution}**  \n\n"
        f"**Subject: Official Letter of Recommendation for {student_name}{code_str} for {purpose_display}**  \n\n"
        f"Dear Selection Committee Members,\n\n"
        f"It is with immense pleasure and without hesitation that I write this letter of recommendation for **{student_name}**"
        f"{code_str}, who is applying for **{purpose_display}** at **{target_institution}**. "
        f"As {faculty_title} at Daffodil International University (DIU), I have had the privilege of instructing and mentoring "
        f"{student_name} in undergraduate engineering courses and supervising their academic progression.\n\n"
        f"### 1. Academic Record & Technical Acumen\n"
        f"{courses_text}\n\n"
        f"### 2. Practical Projects & Co-Curricular Achievements\n"
        f"{achievements_text}\n\n"
        f"### 3. Personal Character & Professional Attributes\n"
        f"{student_name} possesses not only technical depth but also the highest standards of professional ethics, intellectual integrity, "
        f"and interpersonal maturity. They communicate complex ideas with clarity, work harmoniously in diverse project teams, "
        f"and demonstrate resilience when confronting challenging research and implementation obstacles.\n\n"
        f"### 4. Unreserved Recommendation & Endorsement\n"
        f"I give {student_name} my highest and unreserved recommendation for {purpose_display} at {target_institution}. "
        f"I am fully confident that they will thrive in your rigorous environment and make meaningful contributions. "
        f"Please do not hesitate to contact me at `{faculty_email}` should you require any additional evaluation or academic records.\n\n"
        f"Respectfully submitted,  \n\n"
        f"**{faculty_name}**  \n"
        f"{faculty_title}  \n"
        f"Department of Computer Science & Engineering  \n"
        f"Daffodil International University (DIU)  \n"
        f"Email: {faculty_email}  \n\n"
        f"---\n"
        f"*Verification Notice: This institutional document was generated and officially authenticated via the DIU Acadex Platform. "
        f"Its authenticity can be verified at the Acadex Public Verification Portal using Verification Code: **{verification_code}**.*"
    )


def generate_recommendation_letter(
    student_name: str,
    student_code: Optional[str] = None,
    faculty_name: str = "Dr. Kamrul Hasan",
    faculty_title: str = "Associate Professor, Department of Computer Science & Engineering",
    faculty_email: str = "faculty@diu.edu.bd",
    purpose: str = "graduate_admission",
    target_institution: str = "Target Institution",
    courses_info: Optional[List[Dict[str, Any]]] = None,
    student_achievements: Optional[str] = None,
    verification_code: str = "REC-DIU-000000"
) -> str:
    """
    Main entry point for AI Recommendation Letter synthesis.
    Attempts live LLM generation; seamlessly falls back to deterministic generator on failure.
    """
    gemini_key = os.getenv("GEMINI_API_KEY", GEMINI_API_KEY).strip()
    openai_key = os.getenv("OPENAI_API_KEY", OPENAI_API_KEY).strip()

    if gemini_key or openai_key:
        sys_prompt = (
            "You are an expert academic recommendation synthesizer for Daffodil International University (DIU). "
            "Write a formal, comprehensive, professional institutional Letter of Recommendation incorporating the student's "
            "real course marks, target institution, achievements, and unique verification code in Markdown."
        )
        prompt = (
            f"Draft an official institutional recommendation letter with the following parameters:\n"
            f"- Student Name: {student_name}\n"
            f"- Student ID: {student_code or 'N/A'}\n"
            f"- Faculty Name & Title: {faculty_name}, {faculty_title}\n"
            f"- Purpose: {purpose}\n"
            f"- Target Institution: {target_institution}\n"
            f"- Enrolled Courses & Marks: {courses_info}\n"
            f"- Student Achievements: {student_achievements or 'N/A'}\n"
            f"- Verification Code: {verification_code}\n\n"
            f"Include formal letterhead, detailed academic performance citations, co-curricular achievements, "
            f"unreserved endorsement, and the official verification notice at the bottom."
        )
        llm_letter = _try_llm_call(sys_prompt, [{"role": "user", "content": prompt}])
        if llm_letter and len(llm_letter.strip()) > 100:
            return llm_letter.strip()

    return _generate_deterministic_recommendation(
        student_name=student_name,
        student_code=student_code,
        faculty_name=faculty_name,
        faculty_title=faculty_title,
        faculty_email=faculty_email,
        purpose=purpose,
        target_institution=target_institution,
        courses_info=courses_info,
        student_achievements=student_achievements,
        verification_code=verification_code
    )

