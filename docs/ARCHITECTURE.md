# Pulsyn Architecture

## Data Flow

```text
[Customer LAN]                                 [Cloud Platform]
┌─────────────────────────────────┐            ┌─────────────────────────────────┐
│ Pulsyn Monitoring Agent (JAR)   │   HTTPS    │ Pulsyn Backend (Spring Boot)    │
│ • ThreadPoolExecutor (bounded)  │──────────▶ │ • JWT + X-Agent-Key Auth        │
│ • ScheduledExecutorService      │  X-Agent-  │ • Idempotent Ingestion          │
│ • TCP / DNS / HTTP / ICMP       │    Key     │ • DiagnosticEngine (Rule-Based) │
│ • Persistent NDJSON Local Queue │            │ • IncidentEngine (FOR UPDATE)   │
└─────────────────────────────────┘            │ • WebSocket Live Stream         │
                                               └────────────────┬────────────────┘
                                                                │ JDBC / HikariCP
                                               ┌────────────────▼────────────────┐
                                               │ Managed MySQL 8.4 (Flyway)      │
                                               │ 9 normalised multi-tenant tables│
                                               └─────────────────────────────────┘
```

## Concurrency Model

- **Backend**: Bounded `ThreadPoolExecutor` (`core=4`, `max=16`, `ArrayBlockingQueue(200)`) + `ScheduledExecutorService` (2 threads). An in-flight `ConcurrentHashMap.newKeySet()` prevents duplicate overlapping probes for the same target.
- **Monitoring Agent**: Bounded `ThreadPoolExecutor` (`core=2`, `max=8`, `ArrayBlockingQueue(100)`) + `ScheduledExecutorService` (3 threads) handling target sync, heartbeat, probe dispatch, and batched queue replay.
- **Incident Safety**: `SELECT ... FOR UPDATE` row locking on `network_targets` inside `@Transactional` prevents duplicate open incidents under concurrent uploads.
