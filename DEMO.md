# DEMO.md — Acadex Local Setup & End-to-End Walkthrough

Acadex AI Academic Hub is a full-stack Spring Boot 3.4.5 + React (Vite) + MySQL 8+ application for **Daffodil International University (Department of Software Engineering)**.

---

## 1. Prerequisites

- **MySQL 8.0+** (or XAMPP MySQL/MariaDB running on `localhost:3306`)
- **Java 17+** (uses included Maven Wrapper `backend-java\mvnw.cmd`)
- **Node.js 18+ & npm** (for `frontend-react/`)

---

## 2. Step-by-Step Startup Instructions

### Step 1: Start MySQL & Import `database/acadex_db.sql`
Ensure MySQL is running on `localhost:3306` (`root` user, empty password by default, or configure `ACADEX_DB_USER` / `ACADEX_DB_PASSWORD`).

Import the idempotent schema and synthetic seed data:
```powershell
# Using XAMPP MySQL on Windows
Get-Content database\acadex_db.sql -Raw | C:\xampp\mysql\bin\mysql.exe -u root

# Or standard mysql CLI
mysql -u root < database/acadex_db.sql
```
*(Safe to re-run multiple times without duplicating rows.)*

### Step 2: Start Spring Boot Backend (Port `8080`)
```powershell
cd backend-java
.\mvnw.cmd spring-boot:run
```
Wait for `Tomcat started on port 8080` in the console.

### Step 3: Start React + Vite Frontend (Port `5173`)
In a second terminal:
```powershell
cd frontend-react
npm install
npm run dev
```
Open **`http://localhost:5173`** in your browser. Vite automatically proxies `/api/*` requests to `http://localhost:8080`.

---

## 3. Sample Login Credentials (Synthetic Dev Accounts)

All seeded accounts share the development password **`acadex123`** (also available as quick-fill buttons on `/login`):

| Portal / Role | Username | Password | Active Role | Notes |
|---|---|---|---|---|
| **Faculty** (+ Mentor / Dept Admin switcher) | `rahat.azad` | `acadex123` | `FACULTY` | Primary instructor for `SE 331` & `SE 332` (`B2`) |
| **Secondary Faculty** (for 404 ownership demo) | `imran.mahmud` | `acadex123` | `FACULTY` | Instructor for `SE 333` (`A1`) |
| **Department Admin** | `dept.admin` | `acadex123` | `DEPT_ADMIN` | Admin Panel: students, roles, sections, outbox, unassigned tickets |
| **System Admin** | `sys.admin` | `acadex123` | `SYS_ADMIN` | Full administrative access |
| **Student Portal** | `241-35-459` | `acadex123` | `STUDENT` | Aporajita Sanyal Pooja (also `241-35-385`, `241-35-088`) |

---

## 4. End-to-End Walkthrough (Faculty AI Agent FR-03 through FR-08)

Sign in as **`rahat.azad`** (`acadex123`) at `http://localhost:5173/login`:

1. **FR-03 — Overview & Performance Analytics (`/faculty/analytics`)**
   - View deterministic attendance percentages, pre-final scores/rankings, Chart.js grade distribution, and early-warning risk flags for `SE 331` / `SE 332`.
   - Generate an editable **`"AI-generated draft"`** intervention warning notice for an at-risk student, review/edit the wording, and confirm to record it in `email_outbox` and `audit_logs`.

2. **FR-04 — Marks & Multi-Format Gradebook (`/faculty/marks-entry`, `/faculty/auto-upload`, `/faculty/course-setup`)**
   - Inspect/edit assessment plans (`assessment_plans` weights summing to `100`) and inline marks (`quiz`, `assignment`, `midterm`, `final_exam`, `presentation`, `attendance`) with deterministic DIU 4.00 GPA calculation.
   - Use **Auto-Upload Marks** (`/faculty/auto-upload`) to upload a `.csv`, `.xlsx`, `.pdf`, or structured sheet image, inspect validation errors & preview rows, confirm save to MySQL, and export `.xlsx` / `.csv` / `.pdf` mark sheets.

3. **FR-05 — Requests & Counselling (`/faculty/requests-counselling`)**
   - Review student tickets (`MAKEUP_QUIZ`, `MISSED_MIDTERM`, `ASSIGNMENT_EXTENSION`, `PRESENTATION_RESCHEDULING`, `COUNSELLING`) with validated state transitions and attachment downloads.
   - Generate an editable AI draft reply, approve/update a ticket, and schedule a non-overlapping **Counselling Appointment**.
   - *(Optional cross-portal check)* Sign in as student `241-35-459` to submit a new request with a safe `.pdf`/image attachment on `/student/requests` or inspect `/admin` as `dept.admin` for unassigned tickets.

4. **FR-06 — Tasks & Schedule (`/faculty/tasks-schedule`)**
   - Paste an academic notice or circular into the **AI Notice/Email Task Extractor** (resolves explicit and relative dates deterministically in Java).
   - Review the `"AI-generated draft"` proposals, edit fields/priorities if needed, confirm to save to `faculty_tasks`, move tasks across Kanban columns (`TO_DO`, `IN_PROGRESS`, `DONE`), and view weekly routine slots.

5. **FR-07 — AI Assistant, Policy RAG & Rubrics (`/faculty/ai-templates`)**
   - Click **Generate Section Insights** in the Faculty AI Assistant tab to inspect advisory observations grounded strictly in DB section metrics.
   - Ask policy questions in Policy RAG (cites `[DIU-POL-XX • Section Y.Z]`).
   - Generate an editable rubric criteria draft (`maxMarks`), save it to `rubric_templates`, and download the formatted **`.xlsx` Rubric Workbook**.

6. **FR-08 — Recommendation Letters (`/faculty/recommendations`) & Public Verifier (`/verify/:code`)**
   - Click **Draft New Recommendation**, select student `241-35-459`, purpose `HIGHER_STUDY`, target institution `ETH Zurich`, and click **Generate AI Draft** (produces an `"AI-generated draft"` using only verified MySQL course/attendance/grade metrics).
   - Click **Save Draft to MySQL**, edit the letter text, and click **Approve & Generate Verification Code** to mint a unique `REC-DIU-2026-*` code.
   - Test the inline **Verify Code** checker (or open `http://localhost:5173/verify/<CODE>` while logged out), export **PDF**/**TXT**, and verify `LETTER_CREATE`, `LETTER_APPROVE`, and `LETTER_EXPORT` entries in **Audit Logs** (`/faculty/audit-logs`).

---

## 5. Offline AI Fallback Mode (`ACADEX_AI_PROVIDER=off`)

By default (`backend-java/src/main/resources/application.properties`), `acadex.ai.provider` uses `${ACADEX_AI_PROVIDER:MOCK}` so the app runs offline with deterministic mock AI responses.

To verify clean non-AI / rule-based fallback behavior when AI is disabled:
```powershell
cd backend-java
$env:ACADEX_AI_PROVIDER = "off"
.\mvnw.cmd spring-boot:run
```
When `ACADEX_AI_PROVIDER=off`:
- **FR-06 Task Extraction (`POST /api/tasks/extract`)** falls back to deterministic rule/keyword extraction (`OFF_FALLBACK`) and still returns reviewable drafts with resolved dates.
- **FR-07 Faculty Insights & Rubric Generator (`POST /api/analytics/...` / `/api/rubrics/generate`)** returns deterministic structured advisory summaries and rubric criterion templates cleanly.
- **FR-08 Recommendation Drafts (`POST /api/recommendations/draft`)** returns a clean structured manual template grounded in verified student records.
- All non-AI CRUD, gradebook, exports, tickets, student/admin portals, and verification flows continue operating at 100% capacity.
