# Pulsyn REST & WebSocket API

Interactive OpenAPI/Swagger documentation is available on the running backend at `/swagger-ui.html` (JSON spec at `/v3/api-docs`).

## Authentication
- User endpoints: `Authorization: Bearer <jwt>`
- Agent endpoints: `X-Agent-Key: pls_<prefix>_<secret>`

## Endpoints

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| GET | `/api/health` | Public | Service & database health check |
| POST | `/api/auth/register` | Public | Register organisation & initial ADMIN user |
| POST | `/api/auth/login` | Public | Authenticate user, return JWT |
| GET | `/api/auth/me` | JWT | Current user profile |
| GET | `/api/dashboard/summary` | JWT | KPIs, hourly trends, location health, recent incidents |
| GET/POST | `/api/locations` | JWT | List or create branch locations |
| DELETE | `/api/locations/{id}` | JWT | Delete a location |
| GET/POST | `/api/targets` | JWT | List or create monitoring targets (SSRF-checked) |
| PUT/DELETE | `/api/targets/{id}` | JWT | Update or delete target |
| POST | `/api/targets/{id}/run` | JWT | Execute a single live probe on a `CLOUD` target |
| GET | `/api/targets/{id}/traceroute` | JWT | Bounded traceroute on a public `CLOUD` target |
| GET | `/api/agents` | JWT | List registered agents (hashes excluded) |
| POST | `/api/agents/register` | JWT | Register agent and return one-time plaintext API key |
| DELETE | `/api/agents/{id}` | JWT | Revoke agent |
| POST | `/api/agents/heartbeat` | Agent | Report heartbeat, queue depth, active threads |
| GET | `/api/agent/targets` | Agent | Fetch enabled targets assigned to the agent's location |
| POST | `/api/agent/probe-results` | Agent | Idempotent batch ingestion of probe measurements |
| GET | `/api/probes/results` | JWT | Paginated probe telemetry query |
| GET | `/api/incidents` | JWT | Paginated incident list with filters |
| GET | `/api/incidents/{id}` | JWT | Incident detail, diagnostic breakdown & evidence timeline |
| POST | `/api/incidents/{id}/acknowledge` | JWT | Acknowledge an open incident |
| GET | `/api/reports` | JWT | List reportable incidents |
| GET | `/api/reports/{id}` | JWT | Generate full evidence-based report |
| GET/PUT | `/api/settings` | JWT | Organisation threshold settings |
| GET | `/api/settings/users` | JWT | List workspace members |
| GET | `/api/settings/audit-logs` | JWT | Recent audit events |

## WebSocket Stream
Connect to: `ws://<backend-host>/ws/live?token=<jwt>` (`wss://` in production).

Server emits org-scoped JSON envelopes:
- `CONNECTED`
- `PROBE_RESULT`
- `INCIDENT_OPENED`
- `INCIDENT_UPDATED`
- `INCIDENT_RESOLVED`
- `AGENT_STATUS`
