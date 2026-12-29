# Pulsyn Monitoring Agent Setup Guide

The **Pulsyn Monitoring Agent** runs independently on a server, office PC, or Raspberry Pi inside the customer's local network.

## Prerequisites
- Java 21 JRE (or Docker)
- Outbound HTTPS access to your Pulsyn backend URL

## 1. Register the Agent in Pulsyn
1. Sign in to the Pulsyn dashboard.
2. Open **Monitoring Agents** → **+ Register Agent**.
3. Select the branch location and save the generated `pls_...` API key immediately (it is stored hashed and shown only once).

## 2. Build the Executable JAR
```bash
cd monitoring-agent
mvn clean package
# Produces target/pulsyn-agent.jar
```

## 3. Run the Agent
Using environment variables:
```bash
PULSYN_BACKEND_URL=https://your-pulsyn-backend.up.railway.app \
PULSYN_AGENT_KEY=pls_your_generated_key \
PULSYN_AGENT_QUEUE_DIR=./agent-data/queue \
java -jar target/pulsyn-agent.jar
```

Or using `agent.properties` (copy from `agent.properties.example`):
```bash
java -jar target/pulsyn-agent.jar /path/to/agent.properties
```

## Offline Buffering Behavior
When the backend is unreachable:
- Probes continue running on schedule.
- Events are appended durably to `pending-events.ndjson` with their original `eventId` and `measuredAt` timestamp.
- Once connectivity returns, queued batches replay chronologically; the backend deduplicates any retried event IDs and marks delayed measurements as `is_late_arrival=true`.
