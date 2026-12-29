# Pulsyn – Internet Reliability & Outage Intelligence Platform

<p align="center">
  <strong>Every connection has a pulse.</strong>
</p>

<p align="center">
  An intelligent network monitoring platform designed to detect connectivity failures, analyse network performance, and transform network events into actionable evidence.
</p>

---

## Overview

Internet connectivity is essential for modern organisations, yet network disruptions are often difficult to identify, investigate, and document.

Pulsyn is an internet reliability and outage intelligence platform that continuously monitors configured network endpoints, collects connectivity measurements, identifies potential failures, and maintains historical evidence of network incidents.

It is designed to help organisations gain better visibility into their network health across multiple locations.

Rather than simply reporting whether a connection is online or offline, Pulsyn aims to provide insights into what failed, when it happened, how long it lasted, and what the collected network evidence suggests.

## The Problem

Organisations frequently encounter:

- Unexpected internet disconnections.
- DNS resolution failures.
- High network latency.
- Intermittent connectivity.
- TCP connection failures.
- Application accessibility issues.
- Network disruptions across multiple branches.

Without continuous monitoring and historical records, identifying the nature and duration of these disruptions can be difficult.

## The Solution

Pulsyn combines network probing, concurrent execution, incident detection, and evidence-based diagnostics into a unified monitoring platform.

Its architecture consists of three major components:

1. **Monitoring Agent:** An independently executable Java component designed to perform network checks from within an organisation's local network.
2. **Backend Service:** A Spring Boot application responsible for receiving measurements, managing incidents, processing diagnostics, and storing historical records.
3. **Web Dashboard:** A responsive interface for visualising network health, monitoring locations, viewing incidents, and analysing performance.

## Key Features

### Network Monitoring
- TCP connectivity checks.
- DNS resolution monitoring.
- HTTP/HTTPS endpoint monitoring.
- Optional ICMP-based connectivity checks.
- Network latency measurement.
- Configurable monitoring intervals.

### Concurrent Monitoring
- Parallel network probe execution.
- Java ExecutorService and ThreadPoolExecutor.
- Scheduled monitoring tasks.
- Timeout and exception handling.
- Controlled thread and task management.

### Outage and Incident Detection
- Consecutive failure-based incident detection.
- Incident lifecycle tracking.
- Recovery detection.
- Historical incident records.
- Monitoring agent heartbeat tracking.

### Network Diagnostics
- DNS failure identification.
- TCP connection failure detection.
- HTTP response failure analysis.
- High-latency observations.
- Intermittent connectivity analysis.
- Evidence-based diagnostic classifications.

### Analytics and Reporting
- Network health overview.
- Historical latency analysis.
- Incident frequency.
- Location-based monitoring.
- Incident timelines.
- Evidence-oriented diagnostic reports.

### Real-Time Communication
- REST API integration.
- WebSocket-based monitoring updates.
- Live incident notifications.
- Monitoring agent status updates.

## System Architecture

```text
                 ORGANISATION NETWORK
                          |
                 +------------------+
                 | Pulsyn Monitoring|
                 |      Agent       |
                 +------------------+
                          |
                  Network Probes
                          |
             +------------+------------+
             |            |            |
            TCP          DNS          HTTP
             |            |            |
             +------------+------------+
                          |
                   HTTPS Upload
                          |
                          v
                 +------------------+
                 | Pulsyn Backend   |
                 |   Spring Boot    |
                 +------------------+
                          |
             +------------+------------+
             |            |            |
         Monitoring   Diagnostics   Incidents
             |            |            |
             +------------+------------+
                          |
                          v
                 +------------------+
                 |   MySQL Database |
                 +------------------+
                          |
                     REST / WebSocket
                          |
                          v
                 +------------------+
                 |  Pulsyn Dashboard|
                 |  HTML / CSS / JS |
                 +------------------+
```

## Technology Stack

| Layer | Technologies |
|---|---|
| Frontend | HTML5, CSS3, JavaScript |
| Visualisation | Chart.js |
| Backend | Java 21, Spring Boot |
| Database | MySQL 8.4 |
| Database Access | JDBC, JdbcTemplate |
| Connection Pooling | HikariCP |
| Database Migrations | Flyway |
| Networking | Java Socket API, InetAddress, HttpClient |
| Multithreading | ExecutorService, ThreadPoolExecutor, ScheduledExecutorService |
| Real-Time Communication | WebSocket |
| API | REST APIs |
| Testing | JUnit 5, Mockito |
| Build | Maven |
| Deployment | Netlify, Railway, Docker |

## Core Engineering Concepts

Pulsyn incorporates practical computer science and software engineering concepts:

**Object-Oriented Programming**
- Abstraction through network probe interfaces.
- Encapsulation of monitoring configurations and results.
- Inheritance for shared probe functionality.
- Polymorphism for different network probing strategies.

**Multithreading**
- Concurrent network operations.
- Thread-pool management.
- Scheduled background execution.
- Timeout and exception handling.
- Controlled task execution.

**Computer Networking**
- TCP socket communication.
- DNS resolution.
- HTTP and HTTPS communication.
- Network latency.
- Connectivity failure analysis.
- WebSocket communication.

**Database Management**
- Relational database design.
- JDBC connectivity.
- Transaction management.
- Database indexing.
- Historical monitoring data storage.

## Project Structure

```text
pulsyn/
|
|-- frontend/
|   |-- index.html
|   |-- css/
|   |-- js/
|   |-- assets/
|
|-- backend/
|   |-- src/main/java/com/pulsyn/
|   |   |-- config/
|   |   |-- controller/
|   |   |-- service/
|   |   |-- repository/
|   |   |-- model/
|   |   |-- dto/
|   |   |-- security/
|   |   |-- networking/
|   |   |-- monitoring/
|   |   |-- diagnosis/
|   |   |-- incident/
|   |
|   |-- src/main/resources/
|   |-- pom.xml
|
|-- monitoring-agent/
|
|-- database/
|-- docs/
|-- docker-compose.yml
|-- README.md
```

## Getting Started

### Prerequisites

Install the following:

- Java 21
- MySQL 8.4
- Maven
- Node.js (if required by the frontend tooling)
- Git

### 1. Clone the repository

```bash
git clone https://github.com/YOUR_USERNAME/pulsyn.git
cd pulsyn
```

### 2. Create the database

Open MySQL and execute:

```sql
CREATE DATABASE pulsyn;
```

### 3. Configure environment variables

Configure your database credentials using environment variables.

```text
DB_USERNAME=your_database_username
DB_PASSWORD=your_database_password
```

Never commit actual credentials or `.env` files.

### 4. Run the backend

```bash
cd backend
./mvnw spring-boot:run
```

On Windows:

```powershell
.\mvnw.cmd spring-boot:run
```

### 5. Access the application

Once the services are running, access the frontend and backend using their configured local URLs.

Swagger/OpenAPI documentation is available through the backend's Swagger UI endpoint.

Refer to the project configuration and documentation for the exact ports and endpoints.

## Security Considerations

Pulsyn is designed with the following security considerations:

- Secure password storage.
- Authenticated API access.
- Organisation-level data isolation.
- Authenticated monitoring agents.
- Secure transmission of monitoring data.
- Input validation.
- Authorised network target configuration.
- Protection against arbitrary network probing.

## Current Development Status

Pulsyn is under active development.

The local frontend and Spring Boot backend have been started, and local MySQL integration has been verified according to the current build report.

The remaining production deployment and end-to-end verification steps are documented separately.

Features should be considered production-ready only after their corresponding implementation and tests have been verified.

## Future Enhancements

- Multi-organisation SaaS support.
- Advanced network diagnostics.
- More detailed incident correlation.
- Configurable alert notifications.
- PDF incident evidence exports.
- Advanced network topology visualisation.
- Additional monitoring protocols.
- Historical reliability analytics.

## Project Vision

Pulsyn aims to make network reliability measurable, observable, and easier to investigate.

The goal is to move beyond simple connectivity checks and provide organisations with meaningful network intelligence backed by actual measurements.

---

**Pulsyn – Every connection has a pulse.**
