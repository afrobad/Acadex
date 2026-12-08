# AGENTS.md — Acadex Project Golden Rules & Engineering Standards

This file defines mandatory architectural, security, AI-governance, and verification rules for all contributors and AI coding agents working in `acadex-mysql-agent`.

---

## 1. Target Tech Stack
- **Backend (`backend-java/`):**
  - Java 17+, Spring Boot 3.4.x (`.\mvnw.cmd` Maven Wrapper)
  - Spring Web, Spring Data JPA, Spring Validation
  - Spring Security + JWT RBAC (`ROLE_FACULTY`, `ROLE_STUDENT`, `ROLE_ADMIN`)
  - Apache POI (`org.apache.poi:poi-ooxml` `5.3.0`) for `.xlsx` and `.docx` (`XWPFDocument`) import/export
  - OpenPDF (`com.github.librepdf:openpdf` `2.0.3`) for `.pdf` export
  - Spring Mail (`spring-boot-starter-mail`) with local MySQL `email_outbox` fallback when SMTP is unavailable or disabled
  - JUnit 5 + `MockMvc` integration & security tests (`.\mvnw.cmd test`)
- **Frontend (`frontend-react/`):**
  - React + Vite (port `5173`, `/api` proxy to `http://localhost:8080`)
  - Tailwind CSS + Lucide React icons
  - Chart.js (`chart.js` + `react-chartjs-2`) for FR-03 analytics & early-warning visualizations
  - Preserve the **Acadex Academic Hub** design language: dark forest-teal sidebar (`#0b2926`, active pill `#134e4a` with emerald accent) and crisp white card workspace UI
- **Database (`database/`):**
  - MySQL 8.0 (`acadex_db` on `localhost:3306`)
  - Idempotent DDL & synthetic seed script in `database/acadex_db.sql`

---

## 2. Deterministic Rules Only (Zero LLM Math or Policy Decisions)
- All quantitative and rule-based calculations **must** execute in deterministic Java services, **never** by an LLM:
  - Marks totals, category range checks against `assessment_plans` (weights summing to `100`), and DIU 4.00 GPA / letter grade mapping
  - Attendance percentages and minimum attendance thresholds
  - Course prerequisite verification and eligibility checks (FR-02)
  - Pre-final rankings, course distribution stats, and early-warning risk flags (FR-03)

---

## 3. Advisory AI with Mandatory Human Approval
- Every AI-generated output (warning notices, ticket draft replies, extracted task proposals, assessment templates/rubrics, recommendation letter drafts, policy Q&A summaries) **must**:
  1. Be explicitly labeled **`"AI-generated draft"`** in both API payloads and UI components.
  2. Be displayed in an **editable review UI** (allowing faculty to modify or discard).
  3. Be persisted to MySQL **only after explicit faculty confirmation** (`POST /api/chat/confirm`, `POST /api/tasks/confirm-batch`, etc.). Auto-saving unreviewed AI mutations to primary operational tables is prohibited.

---

## 4. Privacy & Minimal Context
- The AI orchestrator may receive **only** deliberately submitted text (e.g., pasted notice/email/OCR text or explicit user prompt) or records strictly authorized for the active authenticated role.
- Pass only **student codes/IDs and aggregated/course-scoped metrics** to AI providers—never raw private chat transcripts, credentials, PII emails/phones, or unauthorized cross-faculty records.

---

## 5. Mandatory Request & AI Execution Pipeline
Every mutating or AI-assisted operation must follow this exact sequence:
1. **Input** — Receive HTTP request / DTO.
2. **RBAC & Ownership Check** — Validate JWT role and verify the authenticated user owns the target course/section/student/record.
3. **Sanitize & Validate** — Bean Validation (`@Valid`) + input sanitization + deterministic business bounds check (HTTP `400` on invalid input per NFR-06).
4. **Deterministic Rules Engine or AI Orchestrator** — Run deterministic Java rules directly, or invoke the AI Orchestrator (`MOCK` offline provider or configured external LLM).
5. **LLM Response (if AI)** — Bounded payload with minimal context.
6. **JSON Schema & Factual Validation** — Validate structured AI JSON output and verify all referenced student codes, course codes, and policy sections exist in MySQL.
7. **Faculty Approval (HITL)** — Present `"AI-generated draft"` in editable UI; wait for explicit confirmation.
8. **Save to MySQL** — Persist confirmed domain changes inside a `@Transactional` boundary.
9. **Immutable Audit Log (NFR-08)** — Record actor, action type, entity type, entity ID, timestamp, and description in `audit_logs`.

---

## 6. AI Resilience & UX Feedback
- During any AI request, the UI **must** display a visible **`"Processing with AI..."`** loading state.
- On an invalid JSON/schema response or unavailable external AI provider:
  1. **Retry once** automatically.
  2. If still unavailable/invalid, **fall back cleanly to manual entry** with a clear non-blocking notice—all non-AI features (CRUD, gradebook, Excel/PDF/DOCX exports, tickets, Kanban, routine, verification) must remain 100% operational.

---

## 7. Ownership, Security & Environments
- **Strict Section & Student Ownership:** Faculty members may only view or mutate their own assigned courses, sections, and enrolled students. Requests targeting another faculty member's section or student **must return HTTP `404`** (avoiding resource existence leakage).
- **Synthetic Data Only:** All seeded names, student IDs, emails, and records in `database/acadex_db.sql` and tests must remain strictly synthetic.
- **Secrets Management:** Never hardcode real API keys, SMTP passwords, or JWT signing secrets in source files. Use `.env` / `application.properties` environment-variable placeholders (e.g., `${ACADEX_JWT_SECRET:...}`, `${ACADEX_AI_API_KEY:}`, `${SPRING_MAIL_PASSWORD:}`).
- **Offline `MOCK` AI Provider:** Configure `acadex.ai.provider=MOCK` by default so the full application and test suite run deterministically offline with zero external API keys required.

---

## 8. Non-Negotiable Verification Gate
Before marking any slice complete:
1. Preserve all existing working features (zero regressions).
2. Run `.\mvnw.cmd test` in `backend-java/` (0 failures/errors).
3. Run `npm run build` in `frontend-react/` (0 build errors).
4. Run the Spring Boot backend (`8080`) + Vite frontend (`5173`) and verify live flows in a real browser.
