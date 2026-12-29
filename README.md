# Pulsyn — Internet Reliability & Outage Intelligence Platform

<p align="center">
  <strong>Every connection has a pulse.</strong>
</p>

<p align="center">
  A production-quality B2B SaaS platform that helps colleges, hospitals, clinics, offices, retail stores, coworking spaces, and multi-branch organisations monitor internet connectivity, detect outages, analyse network failures, and generate evidence-based diagnostic reports.
</p>

---

## Overview

Internet connectivity is critical for modern organisations, yet disruptions are often difficult to diagnose, verify, and document. Organisations frequently encounter:

- Unexpected internet disconnections.
- DNS resolution failures.
- High network latency and instability.
- Intermittent connectivity across branches.
- TCP connection failures.
- Application accessibility problems (e.g., HTTP 5xx).

**Pulsyn** replaces anecdotal reports with timestamped, multi-layer network evidence across three cleanly separated components:

1. **Pulsyn Monitoring Agent (`monitoring-agent/`)** — Independently executable Java 21 JAR deployed inside the customer's local network. Executes concurrent TCP, DNS, HTTP, and optional ICMP checks, preserves original measurement timestamps, buffers results durably on disk during backend outages, replays safely upon reconnection, and sends periodic heartbeats.
2. **Pulsyn Backend (`backend/`)** — Spring Boot 3.4 modular monolith (Java 21, Spring Security, JdbcTemplate + HikariCP, Flyway, WebSocket, OpenAPI). Handles multi-tenant authentication, agent registration, idempotent probe ingestion, rule-based diagnostics, incident detection & recovery, report generation, and live WebSocket streaming.
3. **Pulsyn Frontend (`frontend/`)** — Responsive dark navy/charcoal B2B SaaS dashboard (12 pages) built with HTML5, CSS3, Vanilla JS, Chart.js, Fetch API, and WebSocket. All metrics come from live backend APIs.

---

## System Architecture

```text
                  ORGANISATION LAN                          CLOUD / SERVER
           ┌────────────────────────────┐          ┌──────────────────────────────┐
           │  Pulsyn Monitoring Agent   │          │   Pulsyn Backend             │
           │  (Standalone Java 21 JAR)  │  HTTPS   │   (Spring Boot 3.4 / Java 21)│
           │  • TCP / DNS / HTTP / ICMP │─────────▶│   • JWT + X-Agent-Key Auth   │
           │  • Bounded ThreadPool      │ X-Agent- │   • Idempotent Ingestion     │
           │  • Persistent NDJSON Queue │   Key    │   • Rule-Based Diagnostics   │
           └────────────────────────────┘          │   • Incident Engine          │
                                                   │   • WebSocket (/ws/live)     │
                                                   └──────────────┬───────────────┘
                                                                  │ JDBC / HikariCP
                                                   ┌──────────────▼───────────────┐
                                                   │  MySQL 8.0 / 8.4 (Flyway)    │
                                                   │  9 multi-tenant tables       │
                                                   └──────────────────────────────┘
```

---

## Technology Stack

| Layer | Technologies |
|---|---|
| Frontend | HTML5, CSS3, Vanilla JavaScript, Chart.js, Fetch API, WebSocket |
| Backend | Java 21, Spring Boot 3.4.5, Spring Web, Spring Security, Spring WebSocket, Springdoc OpenAPI |
| Database | MySQL 8.0 / 8.4, Spring JDBC / JdbcTemplate, HikariCP, Flyway |
| Networking | Java Socket API, `InetAddress`, Java `HttpClient`, optional bounded ICMP ping & traceroute |
| Concurrency | `ExecutorService`, `ThreadPoolExecutor` (bounded), `ScheduledExecutorService`, `Future`, `CompletableFuture` |
| Testing | JUnit 5, Mockito, Spring Boot Test, H2 (`MODE=MySQL` for portable CI tests) |
| Packaging & Deployment | Maven, Docker Compose, Netlify (`frontend/`), Railway (`backend/`), Managed MySQL |

---

## Key Features & Engineering Guarantees

- **Multi-layer active probing** — TCP handshake timing, DNS resolution timing, HTTP/HTTPS status checks, and optional ICMP echo checks. Blocked ICMP replies are reported neutrally as `BLOCKED` and never falsely trigger an internet outage.
- **Bounded multithreading** — Bounded `ThreadPoolExecutor` queues with backpressure handling, graceful shutdown, timeouts, and in-flight deduplication on both the backend and monitoring agent.
- **Offline-resilient agent** — Events carry unique `eventId`s and original `measuredAt` timestamps inside a persistent local NDJSON queue (`pending-events.ndjson`). On reconnection, batches replay chronologically and the backend deduplicates retries idempotently.
- **Automated incident lifecycle** — Configurable consecutive failure & recovery thresholds, transactional `SELECT ... FOR UPDATE` row locking to prevent duplicate incidents, late-arrival handling, and strict separation of `AGENT_OFFLINE` from `NETWORK_OUTAGE`.
- **Honest rule-based diagnostics** — Every incident clearly distinguishes **Observed Fact**, **Diagnostic Interpretation**, **Possible Cause (unconfirmed)**, and **Confidence / Uncertainty** across classifications (`LOCAL_GATEWAY_UNREACHABLE`, `DNS_RESOLUTION_FAILURE`, `TCP_CONNECTION_FAILURE`, `HTTP_APPLICATION_FAILURE`, `HIGH_LATENCY`, `INTERMITTENT_CONNECTIVITY`, `POSSIBLE_UPSTREAM_PROBLEM`, `AGENT_UNAVAILABLE`).
- **Evidence-based reporting** — Printable/PDF-ready and JSON-exportable incident reports with duration, DNS/TCP observations, packet-loss notes, and chronological probe timelines.
- **Strict security & multi-tenancy** — BCrypt password hashing (cost 12), JWT bearer tokens, SHA-256 hashed agent API keys with constant-time lookup, `organisation_id` isolation across every query and WebSocket channel, rate limiting, and cloud SSRF blocking (`169.254.169.254`, `metadata.google.internal`, loopback, and private RFC1918 ranges).

---

## Repository Structure

```text
Pulsyn/
├── frontend/               # 12 responsive SaaS pages, CSS, JS, Chart.js, WebSocket, Netlify config
│   ├── index.html          # Landing page
│   ├── login.html          # Login page
│   ├── register.html       # Organisation registration
│   ├── dashboard.html      # Main dashboard & charts
│   ├── monitoring.html     # Live telemetry & probe history
│   ├── targets.html        # Network targets CRUD + Run + Traceroute
│   ├── locations.html      # Locations & branches
│   ├── agents.html         # Monitoring agents registry
│   ├── incidents.html      # Incidents list
│   ├── incident-detail.html# Evidence timeline & diagnosis
│   ├── reports.html        # Evidence-based reports (Print/JSON)
│   ├── settings.html       # Org thresholds, members & audit logs
│   ├── css/                # tokens.css, base.css, app.css, landing.css
│   ├── js/                 # config.js, api.js, ui.js, ws.js
│   ├── assets/             # Custom Pulsyn SVG logo & favicon
│   ├── netlify.toml
│   └── _redirects
├── backend/                # Spring Boot 3.4.5 + Java 21 + JdbcTemplate + Flyway + Tests
│   ├── src/main/java/com/pulsyn/
│   ├── src/main/resources/db/migration/V1__init_schema.sql
│   ├── src/test/java/com/pulsyn/
│   ├── Dockerfile
│   ├── railway.json
│   └── pom.xml
├── monitoring-agent/       # Standalone executable Java 21 agent (shaded fat JAR)
│   ├── src/main/java/com/pulsyn/agent/
│   ├── src/test/java/com/pulsyn/agent/
│   ├── agent.properties.example
│   ├── Dockerfile
│   └── pom.xml
├── database/migrations/    # MySQL 8.0 / 8.4 schema mirror (V1__init_schema.sql)
├── docs/                   # Architecture, API, Agent Setup & Deployment guides
├── docker-compose.yml      # Local full-stack stack (MySQL 8.4 + Backend + Nginx Frontend)
├── .env.example            # Environment variable template (never commit real secrets)
├── .gitignore
├── README.md
└── BUILD_REPORT.md         # Build, test, and live MySQL verification report
```

---

## Getting Started

### Prerequisites
- Java 21 (JDK)
- MySQL 8.0 or 8.4 (or Docker)
- Maven 3.9+
- Git

### Option 1: Docker Compose (MySQL 8.4 + Backend + Frontend)
```bash
cp .env.example .env
# Edit .env with strong local values
docker compose up --build
```
- Frontend: `http://localhost:3000`
- Backend Health: `http://localhost:8080/api/health`
- Swagger / OpenAPI UI: `http://localhost:8080/swagger-ui.html`

### Option 2: Direct Local Run (Java 21 + MySQL 8)

1. **Clone the repository**
   ```bash
   git clone https://github.com/vaishalivenkatesh13-lab/Pulsyn.git
   cd Pulsyn
   ```

2. **Create the MySQL database & dedicated user**
   ```sql
   CREATE DATABASE pulsyn CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
   CREATE USER 'pulsyn_user'@'localhost' IDENTIFIED BY '<strong_password>';
   GRANT ALL PRIVILEGES ON pulsyn.* TO 'pulsyn_user'@'localhost';
   FLUSH PRIVILEGES;
   ```

3. **Build & run the backend** (Flyway applies `V1__init_schema.sql` automatically)
   ```bash
   cd backend
   mvn package
   DB_URL="jdbc:mysql://localhost:3306/pulsyn?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&rewriteBatchedStatements=true" \
   DB_USERNAME=pulsyn_user \
   DB_PASSWORD="<strong_password>" \
   java -jar target/pulsyn-backend-1.0.0.jar
   ```

4. **Serve the frontend**
   Serve the `frontend/` directory over HTTP (e.g., `npx serve frontend -l 3000` or VS Code Live Server on port 5500) and open `http://localhost:3000`.

5. **Build & run the standalone monitoring agent**
   Register an agent in the dashboard (**Monitoring Agents → + Register Agent**), copy the one-time `pls_...` key, and run:
   ```bash
   cd monitoring-agent
   mvn package
   PULSYN_BACKEND_URL=http://localhost:8080 \
   PULSYN_AGENT_KEY=pls_your_generated_key \
   java -jar target/pulsyn-agent.jar
   ```

Never commit real database passwords, JWT secrets, agent keys, or `.env` files.

---

## Documentation
- [Architecture](docs/ARCHITECTURE.md)
- [REST & WebSocket API](docs/API.md)
- [Monitoring Agent Setup](docs/AGENT_SETUP.md)
- [Production Deployment Guide](docs/DEPLOYMENT.md)
- [Build & Verification Report](BUILD_REPORT.md)

---

## Verification Status
- Backend builds and passes **14/14** unit and integration tests.
- Monitoring agent builds into a shaded executable JAR and passes **1/1** offline-queue persistence test.
- Live MySQL 8.0.43 Flyway migration (`V1__init_schema.sql`) and end-to-end REST/probe/incident/report smoke test verified (details in [BUILD_REPORT.md](BUILD_REPORT.md)).
- Cloud deployment configs (Netlify, Railway, Docker) are included; live cloud deployment requires account credentials (see [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md)).

---

**Pulsyn — Every connection has a pulse.**
