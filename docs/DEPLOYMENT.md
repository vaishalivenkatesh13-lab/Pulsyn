# Pulsyn Production Deployment Guide

## 1. Managed MySQL 8.4 (Railway / PlanetScale / Aiven / RDS)
1. Provision a MySQL 8.4 instance.
2. Note the JDBC connection string, username, and password.
3. Flyway runs automatically on backend startup and applies `V1__init_schema.sql`.

## 2. Backend on Railway
1. Connect the GitHub repository and set the service root directory to `backend/`.
2. Railway automatically detects `backend/Dockerfile` and `backend/railway.json` (health check: `/api/health`).
3. Configure environment variables:
   - `SPRING_PROFILES_ACTIVE=prod`
   - `DB_URL=jdbc:mysql://<host>:<port>/<db>?useSSL=true&requireSSL=true&serverTimezone=UTC&rewriteBatchedStatements=true`
   - `DB_USERNAME=<user>`
   - `DB_PASSWORD=<password>`
   - `JWT_SECRET=<base64 48+ random bytes>`
   - `CORS_ALLOWED_ORIGINS=https://<your-site>.netlify.app`
   - `PULSYN_SECURITY_ALLOW_PRIVATE_TARGETS=false`
4. Verify `GET https://<your-backend>.up.railway.app/api/health` returns `{"status":"UP","database":"UP"}`.

## 3. Frontend on Netlify
1. Set `window.PULSYN_API_BASE` or update `defaultProdUrl` in `frontend/js/config.js` to your Railway backend URL.
2. Create a new Netlify site from the repo with publish directory `frontend`.
3. `frontend/netlify.toml` and `frontend/_redirects` configure security headers and clean URLs automatically.
4. Verify registration, login, target creation, live probing, and WebSocket `Live stream` indicator.
