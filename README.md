# Acadex deployment

Acadex has a React/Vite frontend and a Spring Boot/MySQL backend. Deploy them
separately: Vercel hosts the frontend; deploy the backend as a Docker web
service on a Java/container host and use a hosted MySQL database.

## 1. Prepare the backend and database

1. Create a hosted MySQL database and make sure its network settings allow your
   backend host to connect.
2. Create the Vercel project with Root Directory set to `frontend` and assign
   its production domain. Record its origin (scheme and hostname, without a
   path); you will need it for backend CORS. You can finish the Vercel
   environment-variable setup and deploy in step 2 below.
3. Deploy this repository's root `Dockerfile` as a Docker web service. The
   service must listen on the port provided by its host through `PORT`.
4. Configure these environment variables on the backend host:

   | Variable | Value |
   | --- | --- |
   | `DB_URL` | `jdbc:mysql://<database-host>:<port>/<database-name>` |
   | `DB_USERNAME` | The database username |
   | `DB_PASSWORD` | The database password |
   | `APP_JWT_SECRET` | A new Base64-encoded random secret with at least 32 bytes |
   | `CORS_ALLOWED_ORIGINS` | Your exact Vercel origin, e.g. `https://your-project.vercel.app` |
   | `SQL_INIT_MODE` | `never` for production; use `always` only for an intentional demo seed |

   Generate a JWT secret locally with Node.js:

   ```sh
   node -e "console.log(require('crypto').randomBytes(32).toString('base64'))"
   ```

   Keep the output private. Do not commit it or use it as a Vercel frontend
   variable. If using a Vercel preview domain, include each permitted origin in
   `CORS_ALLOWED_ORIGINS`, separated by commas.
5. Wait for the backend deployment to become healthy. Ensure the production
   database contains the faculty account you will use; demo seed SQL is disabled
   by default in production.

## 2. Deploy the frontend on Vercel

1. Use the Vercel project created above. Set the Vite framework preset, build
   command `npm run build`, and output
   directory `dist`.
2. Add `VITE_API_BASE_URL` as a Vercel environment variable. Set it to the
   backend's public URL followed by `/api`, for example
   `https://your-backend.example.com/api`. Do not add a trailing slash.
3. Deploy or redeploy the frontend. If you change Vercel domains, update
   `CORS_ALLOWED_ORIGINS` on the backend and redeploy it.

The Vercel rewrite in `frontend/vercel.json` serves the React app for direct
visits to routes such as `/login` and `/dashboard`. Vite's `/api` proxy is for
local development only; production API requests use `VITE_API_BASE_URL`.

## 3. Check login

Open the deployed site, sign in, and inspect browser Developer Tools → Network
if it fails:

- `404` to the backend `/api/auth/login`: check `VITE_API_BASE_URL` and backend
  deployment URL.
- Browser CORS error: check that `CORS_ALLOWED_ORIGINS` exactly matches the
  deployed Vercel origin, including `https://`, then redeploy the backend.
- `401`: the API was reached but rejected the credentials; check that the
  faculty account exists in the production database.
- `500`: inspect the backend logs and verify its database settings and
  connectivity.

## Security

The former `application.properties` included database and JWT credentials. They
have been removed from the configuration; rotate both credentials immediately,
and do not reuse them. If they were committed, removing them from the current
file does not remove them from Git history.

Backend secrets belong only in the backend host's environment settings. Vite
variables prefixed with `VITE_` are public and are included in browser assets.
