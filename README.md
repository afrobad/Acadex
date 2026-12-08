# Acadex — AI Faculty Operations Agent (DIU SWE)

> **"Tell Acadex what you need — it understands, acts, and gets it done."**

Acadex is a full-stack Faculty Operations Workspace tailored for **Rahat Uddin Azad** (**Department of Software Engineering, Daffodil International University — DIU**). It opens directly into the live operational workspace without login/authentication screens.

## Strict Scope
- **Included (FR-04 through FR-08, Policy RAG, Human-in-the-Loop Confirmation, NFR-08 Audit Logs):**
  - **Command Workspace & AI Agent**: Natural-language action execution with interactive **Human-in-the-Loop (HITL) Confirmation** cards for sensitive actions (warning notices, ticket approvals/rejections, mark revisions).
  - **FR-04 Marks & Gradebook**: Inline mark editing (`Attendance /7`, `Quiz /15`, `Assignment /13`, `Midterm /25`, `Final /40`), DIU 4.00 GPA calculation, `.xlsx` bulk import/export (Apache POI `5.3.0`), and `.pdf` official grade sheet export (OpenPDF `2.0.3`).
  - **FR-05 Academic Tickets**: Student request inbox, approve/reject with faculty comments, AI reply drafts, and office-hour **Counselling Appointment** scheduling persisted in MySQL.
  - **FR-06 Tasks & Weekly Schedule**: **Notice/Email AI Task Extractor** (parses pasted circulars/emails into reviewable proposals before saving), persistent 3-column Kanban board (`TO_DO`, `IN_PROGRESS`, `DONE`), weekly DIU timetable, and free-slot finder.
  - **FR-07 Policy RAG & Assessments**: Policy Q&A with exact section citations (`[DIU-POL-XX • Section Y.Z]`) and `"Not found in uploaded university policy documents."` fallback when unsupported, policy `.txt`/`.md` upload, and assessment/rubric export in both `.xlsx` and `.pdf`.
  - **FR-08 Recommendation Letters**: Generates letters from **live MySQL student marks**, supports editing & finalization, and exports PDFs with **`REC-DIU-*`** verification codes.
  - **NFR-08 Audit Trail**: Immutable log of manual and AI-confirmed actions in `audit_logs`.
- **Excluded by Design:** Authentication/Login/Register (FR-01), Course Registration/Prerequisite Verification (FR-02), and Student Performance Analysis/Early Warning Charts (FR-03).

---

## Project Structure
- `database/acadex_db.sql` — MySQL 8+ DDL & DIU SWE seed script (11 tables)
- `backend-java/` — Java 17+ / Spring Boot 3.4.5 REST API (`port 8080`)
- `frontend-react/` — React + Vite + Tailwind CSS + Lucide React (`port 5173`, `/api` proxy to `8080`)
- `.vscode/tasks.json` — VS Code launch tasks for backend and frontend

---

## Running with MySQL in VS Code

### 1. Start MySQL & Load Schema
Ensure MySQL (or XAMPP MariaDB/MySQL) is running on `localhost:3306` with user `root` and empty password (or update `backend-java/src/main/resources/application.properties`).

Load the schema & seed data:
```powershell
Get-Content database\acadex_db.sql -Raw | C:\xampp\mysql\bin\mysql.exe -u root
```
*(Or using standard `mysql` CLI: `mysql -u root < database/acadex_db.sql`)*

### 2. Run via VS Code Tasks
Press `Ctrl+Shift+P` -> **Tasks: Run Task** and launch both:
1. **`Start Java Backend (8080)`** (`.\mvnw.cmd spring-boot:run` in `backend-java`)
2. **`Start React Frontend (5173)`** (`npm run dev` in `frontend-react`)

### 3. Or Run from Terminal
```powershell
# Terminal 1 — Backend (http://localhost:8080)
cd backend-java
.\mvnw.cmd spring-boot:run

# Terminal 2 — Frontend (http://localhost:5173)
cd frontend-react
npm install
npm run dev
```
Open `http://localhost:5173` in your browser.
