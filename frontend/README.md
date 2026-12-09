# Acadex Frontend

React + Vite faculty portal starter.

## Run locally
1. Install Node.js 18+ (Node 20 LTS recommended).
2. Run `npm install`.
3. Start Spring Boot at `http://localhost:8080`.
4. Run `npm run dev` and open `http://localhost:5173`.

Vite proxies `/api` to Spring Boot in development. Login calls
`POST /api/auth/login` and sends `email` and `password`. Expected response
fields: `accessToken`, `facultyId`, `employeeId`, `fullName`, `email`, `role`.

## Deploy to Vercel

Set the Vercel project Root Directory to `frontend`, use `npm run build` as the
build command and `dist` as the output directory. Set
`VITE_API_BASE_URL` to the deployed backend URL ending in `/api`. The backend
must be deployed separately; see the repository root [README](../README.md)
for backend, database, CORS, and troubleshooting steps.

## Important API mappings to verify
- Login: `POST /api/auth/login` (existing backend endpoint)
- Registration page: `GET /api/faculty/course-registration/students/{studentId}` (example route; change in `src/pages/RegistrationPage.jsx` to match your controller)
- Performance: `GET /api/faculty/performance/{studentId}` (future/example route)
- Early warnings: `GET /api/faculty/performance/early-warnings` (future/example route)

Dashboard counters are placeholders. AI Advisor is a UI preview and does not
call an LLM. Academic calculations and faculty/student authorization must be
enforced by Spring Boot. The token is stored in `sessionStorage`; production
should consider HttpOnly Secure SameSite cookies and strong XSS/CSRF
protections. Do not deploy demo credentials.
