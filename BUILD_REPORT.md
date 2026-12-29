# Pulsyn — Build & Verification Report

**Application:** Pulsyn — *Every connection has a pulse.*  
**Report Date:** 2026-12-28  
**Java Runtime:** OpenJDK Temurin 21.0.7+6  
**Maven:** Apache Maven 3.9.16 (cached wrapper distribution)  

---

## 1. Features Completed

### Backend (`backend/`) — Spring Boot 3.4.5, Java 21
- **Multi-tenant MySQL 8.0 / 8.4 schema + Flyway migration** ([V1__init_schema.sql](backend/src/main/resources/db/migration/V1__init_schema.sql), mirrored in [database/migrations/V1__init_schema.sql](database/migrations/V1__init_schema.sql)):
  - `organisations`, `users`, `locations`, `monitoring_agents`, `network_targets`, `probe_results`, `incidents`, `incident_evidence`, `audit_logs`
  - Primary keys, foreign keys, unique constraints (`uk_probe_results_event_id`, `uk_locations_org_code`, `uk_users_email`, `uk_agents_uid`, `uk_agents_key_prefix`, `uk_incidents_code`), and query indexes.
- **Security**:
  - BCrypt password hashing (cost 12)
  - JWT authentication (`JwtService`, `JwtAuthFilter`)
  - Agent API key authentication (`X-Agent-Key`) stored exclusively as SHA-256 hashes with prefix lookup and constant-time equality verification
  - Strict `organisation_id` tenant scoping on every repository query and WebSocket channel
  - Sliding-window rate limiting (`RateLimitFilter`)
  - Cloud SSRF protection (`TargetSafetyValidator`) blocking loopback, RFC1918 private networks, link-local, multicast, and cloud metadata endpoints (`169.254.169.254`, `metadata.google.internal`)
  - Centralised exception handling (`GlobalExceptionHandler`)
- **Real Network Monitoring Engine (`networking/`)**:
  - Real Java `Socket` TCP handshake monitoring
  - Real `InetAddress` DNS resolution monitoring
  - Real Java `HttpClient` HTTP/HTTPS monitoring with status validation
  - Optional bounded ICMP ping (blocked ICMP reported neutrally as `BLOCKED`, never falsely triggering an internet outage)
  - Safe bounded traceroute endpoint (`GET /api/targets/{id}/traceroute`)
- **Bounded Multithreading (`monitoring/`)**:
  - `ThreadPoolExecutor` (`core=4`, `max=16`, `ArrayBlockingQueue(200)`) with explicit rejection handler
  - `ScheduledExecutorService` for periodic cloud target dispatch and agent heartbeat watchdog
  - In-flight target set preventing duplicate concurrent probe scheduling
- **Rule-Based Diagnostic Engine (`diagnosis/`)**:
  - Classifies `LOCAL_GATEWAY_UNREACHABLE`, `DNS_RESOLUTION_FAILURE`, `TCP_CONNECTION_FAILURE`, `HTTP_APPLICATION_FAILURE`, `HIGH_LATENCY`, `INTERMITTENT_CONNECTIVITY`, `POSSIBLE_UPSTREAM_PROBLEM`, and `AGENT_UNAVAILABLE`
  - Separates **Observed Fact**, **Diagnostic Interpretation**, **Possible Cause (unconfirmed)**, and **Confidence / Uncertainty**
- **Incident Engine (`incident/`)**:
  - Configurable consecutive failure & recovery thresholds
  - Transactional `SELECT ... FOR UPDATE` row locking preventing duplicate incidents
  - Separate `AGENT_OFFLINE` incident lifecycle from `NETWORK_OUTAGE`
  - Late-arriving buffered event handling without corrupting current target state
- **REST APIs & OpenAPI**:
  - `/api/health`, `/api/auth/register`, `/api/auth/login`, `/api/auth/me`
  - `/api/dashboard/summary`
  - `/api/locations`, `/api/targets` (CRUD + `/run` + `/traceroute`)
  - `/api/agents`, `/api/agents/register`, `/api/agents/heartbeat`, `/api/agent/targets`
  - `/api/agent/probe-results` (idempotent batch ingestion), `/api/probes/results` (paginated)
  - `/api/incidents`, `/api/incidents/{id}`, `/api/incidents/{id}/acknowledge`
  - `/api/reports`, `/api/reports/{id}`
  - `/api/settings`, `/api/settings/users`, `/api/settings/audit-logs`
  - Swagger UI at `/swagger-ui.html`, OpenAPI JSON at `/v3/api-docs`
- **Real-Time WebSocket Stream (`/ws/live`)**:
  - JWT-authenticated handshake with org-isolated broadcasting for `PROBE_RESULT`, `INCIDENT_OPENED`, `INCIDENT_UPDATED`, `INCIDENT_RESOLVED`, and `AGENT_STATUS`.

### Monitoring Agent (`monitoring-agent/`) — Standalone Java 21 JAR
- Independently executable shaded fat JAR: `monitoring-agent/target/pulsyn-agent.jar` (2.37 MB)
- Bounded `ThreadPoolExecutor` + `ScheduledExecutorService`
- TCP, DNS, HTTP, and optional ICMP checks
- Durable local NDJSON queue (`PersistentLocalQueue`) preserving original `eventId` and `measuredAt` timestamps across restarts and backend outages
- Periodic heartbeat & batched replay on reconnection
- Fixed Windows file-handle leak (`Files.lines` wrapped in try-with-resources) and atomic-move fallback discovered by unit test

### Frontend (`frontend/`) — HTML5, CSS3, Vanilla JS, Chart.js, WebSocket
- Premium dark navy/charcoal design with electric blue & cyan accents, custom Pulsyn SVG logo and favicon
- All **12 required pages** wired to live backend APIs (zero hardcoded production data):
  1. `index.html` (Landing page)
  2. `login.html` (Login page)
  3. `register.html` (Registration page)
  4. `dashboard.html` (Dashboard + Chart.js uptime/latency/incident charts + location health)
  5. `monitoring.html` (Live WebSocket stream & filterable probe history)
  6. `targets.html` (CRUD + live Run + Traceroute + SSRF safety notice)
  7. `locations.html` (Branches, ISP & gateway IP)
  8. `agents.html` (Registration, one-time API key modal, heartbeat/queue visibility)
  9. `incidents.html` (Filterable list separating agent outages from network outages)
  10. `incident-detail.html` (Diagnostic evidence breakdown, timeline, acknowledge)
  11. `reports.html` (Evidence-based report viewer, print/PDF & JSON download)
  12. `settings.html` (Thresholds, members, audit logs, API endpoint override)

---

## 2. Build & Test Results

| Module | Artifact | Size | Tests Run | Passed | Failed | Status |
|--------|----------|------|-----------|--------|--------|--------|
| `backend` | `backend/target/pulsyn-backend-1.0.0.jar` | 38.13 MB | 14 | 14 | 0 | **BUILD SUCCESS** |
| `monitoring-agent` | `monitoring-agent/target/pulsyn-agent.jar` | 2.37 MB | 1 | 1 | 0 | **BUILD SUCCESS** |
| `frontend` | 12 HTML pages + 4 JS modules | Static | Syntax checks (`node --check` + `vm.Script`) | All | 0 | **PASSED** |

### Backend Test Breakdown
- `PulsynIntegrationTest`: **1/1 passed** — unauthorized access rejection, org registration, location creation, SSRF metadata blocking, target creation, agent registration & hashed key auth, heartbeat, idempotent batch ingestion with duplicate skipping, DNS failure incident creation, acknowledgement, automatic recovery, evidence report generation, and strict cross-organisation tenant isolation.
- `DiagnosticEngineTest`: **5/5 passed** — local gateway unreachable, DNS resolution failure, HTTP 500 application failure, intermittent connectivity, and agent offline separation.
- `NetworkProbeRunnerTest`: **3/3 passed** — real loopback TCP open/closed checks, DNS failure detection, and localhost resolution.
- `TargetSafetyValidatorTest`: **5/5 passed** — cloud metadata blocking, RFC1918/loopback blocking in CLOUD mode, LAN gateway allowed in AGENT mode, public target allowed, scheme/credential rejection.
- `PersistentLocalQueueTest` (agent): **1/1 passed** — persistence, simulated restart reload, timestamp & eventId preservation, and FIFO removal.

### Bugs Caught & Fixed During Verification
1. `ApiKeyUtil.java`: Replaced invalid `HexFormat.formatBytes` with `HexFormat.formatHex`.
2. `PersistentLocalQueue.java`: Wrapped `Files.lines()` in try-with-resources to prevent Windows file-handle leaks and added fallback for `AtomicMoveNotSupportedException`/`AccessDeniedException` on `Files.move`.
3. `JdbcUtil.java` + repositories: Added `extractId(KeyHolder)` so generated primary keys work cleanly on both MySQL 8.x and H2 (where multiple key columns are returned).

---

## 3. Database & Deployment Verification

### Database — VERIFIED LIVE ON MYSQL 8.0.43
- Local Windows service `MySQL80` is **running** (`localhost:3306`, database `pulsyn`, user `pulsyn_user@localhost`).
- **Flyway `V1__init_schema.sql` executed cleanly against MySQL 8.0.43** (`installed_rank=1`, `version=1`, `description=init schema`, `success=1`).
- All 9 application tables + `flyway_schema_history` verified present: `organisations`, `users`, `locations`, `monitoring_agents`, `network_targets`, `probe_results`, `incidents`, `incident_evidence`, `audit_logs`.
- `GET http://localhost:8080/api/health` returned `{"status":"UP","database":"UP"}`.
- **Live end-to-end smoke test against MySQL 8.0.43 passed 10/10:**
  - Organisation registration & JWT issuance
  - Location creation
  - SSRF block on `169.254.169.254` (`HTTP 403`)
  - Real TCP probe to `1.1.1.1:443` (`UP`, `4.02 ms`)
  - Agent registration & heartbeat (`ONLINE`)
  - Idempotent batch probe ingestion (`accepted=3`, `duplicatesSkipped=1`, `rejected=0`)
  - Incident opened (`DNS_RESOLUTION_FAILURE`), acknowledged, auto-recovered after 2 healthy probes
  - Evidence report generated (`5` timeline events including MySQL `JSON` metadata)
  - Dashboard summary returned real aggregated metrics
  - Temporary smoke-test organisation deleted afterward so the database is spotless for real use.
- **No credentials were written to any tracked repository file.**

### Running Local Services
- Backend API: `http://localhost:8080` (Swagger UI: `http://localhost:8080/swagger-ui.html`)
- Frontend UI: `http://localhost:3000`
- WebSocket stream: `ws://localhost:8080/ws/live`

### Cloud Deployment Status
- **Not deployed yet** — `RAILWAY_TOKEN`, `NETLIFY_AUTH_TOKEN`, `railway`, `netlify`, `gh`, and `docker` CLIs are unavailable in this environment.
- No deployment URLs have been fabricated.
- Deployment-ready configs are complete: `backend/Dockerfile`, `backend/railway.json`, `monitoring-agent/Dockerfile`, `frontend/netlify.toml`, `frontend/_redirects`, and `docker-compose.yml`.

---

## 4. Known Limitations & Remaining Manual Steps

1. **GitHub push**: Initialise Git (`git init && git add . && git commit -m "Initial Pulsyn platform"`) and push to your GitHub repository. (Secrets were never written into repo files.)
2. **Managed MySQL + Railway Backend**: Provision MySQL 8.4 on Railway, deploy `backend/`, set env vars from `.env.example`, and verify `GET /api/health`.
3. **Netlify Frontend**: Update `defaultProdUrl` in `frontend/js/config.js` to your Railway backend URL and deploy the `frontend/` directory to Netlify.
4. **Production `CORS_ALLOWED_ORIGINS`**: Set to your exact `https://<site>.netlify.app` URL and generate a strong `JWT_SECRET`.
5. **Agent HTTP test coverage**: Local `probeHttp` uses `https://` for non-80 ports; adding explicit scheme override support for non-standard HTTP ports on internal LAN targets is a nice optional enhancement.
6. **Password hygiene**: Since database passwords were shared in chat, consider rotating the local password before using the database in a shared environment.
