# CloudOps Agent

**CloudOps Agent is an AI-powered autonomous cloud operations system that detects anomalies in a running cloud application, investigates their causes, executes authorized remediation actions, and verifies recovery.**

The project integrates Spring Boot, PostgreSQL, React, AWS CloudWatch (metrics and logs), statistical and machine-learning anomaly detection, Spring AI, AI Agents, and Retrieval-Augmented Generation (RAG).

Its core objective is a closed-loop cloud operations workflow:

**Automated Monitoring → Anomaly Detection → AI Agent Diagnosis → Safe Remediation → Post-Remediation Verification**

Unlike a monitoring dashboard or a conversational AI assistant, CloudOps Agent proactively identifies and investigates operational issues without a user starting each investigation.

The initial integration target is **FitCloud**, an AWS serverless application using Lambda, API Gateway, and DynamoDB. The first monitored function is `SaveWorkout`.

> **Project Status:** Active development. Monitoring, anomaly detection and AI diagnosis (metrics + error logs) run end to end without manual steps: a real failure injected into `SaveWorkout` was collected, flagged and diagnosed down to the failing line of code in about 70 seconds. Remediation, verification, RAG and the dashboard are not started yet.

---

## Project Goals

CloudOps Agent aims to:

- Continuously monitor backend services without manual API requests.
- Detect operational anomalies using statistical analysis and machine learning.
- Automatically trigger AI Agent investigations when anomalies are detected.
- Correlate metrics, application logs, and operational knowledge to identify likely root causes.
- Use RAG to retrieve relevant incident histories, documentation, and remediation runbooks.
- Execute only predefined remediation actions under explicit safety policies.
- Verify recovery using fresh operational evidence.
- Record investigations, decisions, actions, and outcomes for auditing.

### Scope of "automatic remediation"

The Agent does not modify application source code and does not receive unrestricted infrastructure access. Remediation is limited to an allowlist of predefined, reversible operational actions (for example, rolling a Lambda alias back to a previous version, or adjusting concurrency or timeout settings within bounds). Higher-risk actions require human approval.

When the root cause is an application defect, the expected outcome is an evidence-backed diagnosis and recommendation for a developer, not an automated code change.

## System Architecture

```text
AWS Cloud Infrastructure
(Lambda / API Gateway / DynamoDB)
              |
              v
       Amazon CloudWatch
        Metrics + Logs
              |
              v
     Automated Monitoring            [implemented]
     (Spring Boot Scheduler)
              |
              v
      Anomaly Detection              [statistical + cold-start rule: implemented]
                                     [ML: planned]
              |
       Anomaly Detected?
          /        \
        No          Yes
        |            |
   Continue          v
   Monitoring   AI Agent Investigation   [implemented: metrics + error-log tools]
                     |
              +------+------+
              |             |
              v             v
        Monitoring      RAG Knowledge    [planned]
        Tools           Retrieval
              |             |
              +------+------+
                     |
                     v
             Root Cause Analysis
                     |
                     v
            Remediation Decision         [planned]
                     |
              Safety / Approval
                     |
                     v
             Authorized Action
                     |
                     v
            Recovery Verification        [planned]
                     |
                     v
            Incident Audit Trail
                     |
                     v
             Continue Monitoring
```

Monitoring and anomaly detection start the workflow automatically. The AI Agent gathers evidence, produces a diagnosis, and (in later phases) selects permitted remediation tools. Execution remains subject to safety policies and approval requirements.

## Current Implementation

### 1. Backend Infrastructure

Java 21 and Spring Boot.

- REST API architecture.
- PostgreSQL persistence through Spring Data JPA (`ddl-auto=validate`).
- Versioned schema migrations with Flyway (`src/main/resources/db/migration`).
- Incident creation, retrieval, pagination, filtering, and status management.
- AWS access configured in `application.properties` (`cloudops.aws.profile`, `cloudops.aws.region`), shared by all AWS clients.
- Unit tests that use mocks and do not modify the development database, plus a context test that starts the full application.

### 2. Automated Monitoring

A Spring Boot scheduler collects Lambda metrics without user interaction.

- Runs every 60 seconds (`cloudops.monitoring.interval-ms`) for the functions listed in `cloudops.monitoring.functions`.
- Collects completed 5-minute windows of Invocations (Sum), Errors (Sum), and Duration (Average).
- Stores each window in `lambda_metric_samples`.
- Backfills missing windows from the previous 72 hours after downtime, and **evaluates every backfilled window**, so failures that happened while the application was stopped are still detected.
- Logs AWS failures as one short, readable cause (for example an expired login session or a DNS failure) and retries on the next cycle.

### 3. Anomaly Detection

Two methods, neither of them machine learning:

- **Z-score (statistical)** on each window's error rate against the function's own recent baseline. Requires at least 10 historical windows that had invocations; a window is anomalous at z ≥ 3 and critical at z ≥ 6.
- **Cold-start rule** used only while that history is insufficient (new or rarely called functions): at least 2 invocations and an error rate of at least 50% is reported as a `WARNING` anomaly, with a reason starting with `Rule-based`.

Detected anomalies are stored in `anomaly_events`. Machine-learning detection and latency / invocation-volume anomalies are planned.

### 4. Autonomous AI Agent Investigation

Investigations start automatically from anomaly events.

- `InvestigationScheduler` picks up `PENDING` events every 30 seconds (`cloudops.investigation.interval-ms`).
- Event lifecycle: `PENDING → IN_PROGRESS → COMPLETED | INCONCLUSIVE | FAILED`.
  - `COMPLETED`: at least one tool call returned real evidence.
  - `INCONCLUSIVE`: the investigation finished but no tool call returned data (for example expired credentials); the reason is stored in `investigation_error`.
  - `FAILED`: the investigation itself could not run.
- On startup, events left `IN_PROGRESS` by a previous shutdown are returned to `PENDING` (assumes a single application instance per database).
- The Agent (Spring AI `ChatClient`, Ollama, Qwen3 4B) uses two read-only tools, in order:
  1. `get_lambda_window_metrics`: real Invocations, Errors and Duration for the anomaly window.
  2. `get_lambda_error_logs`: if there were errors, the ERROR lines from CloudWatch Logs for that window, reduced to error type, error message and the failing code location.
- Log content is **redacted** (bearer tokens, JWTs, email addresses) before it reaches the model, the report or the database.

Verified behaviour (real `SaveWorkout` failure caused by an invalid request body):

- The backfilled window (2 invocations, 2 errors) was flagged by the cold-start rule, investigated automatically, and the report identified `SyntaxError` at `index.mjs:10:28` (`JSON.parse` of the request body) and recommended input validation.
- Without valid AWS credentials, investigations end `INCONCLUSIVE` instead of reporting a diagnosis without evidence.

Known limitations:

- Reports are free-form text, not yet structured.
- The Agent cannot see function code, configuration, deployment history, API Gateway or DynamoDB; root causes outside metrics and error logs are reported as insufficient evidence.

`POST /api/agent/investigate` remains as a development and debugging interface. It is not the trigger for investigations.

### 5. Frontend Foundation

React, TypeScript, Vite, and Recharts. The frontend is a development foundation; the operations dashboard is planned.

## Core Development Modules

| Module | Status |
|---|---|
| 1. Automated Monitoring | Implemented |
| 2. Anomaly Detection | Z-score + cold-start rule implemented; ML planned |
| 3. Autonomous AI Agent Investigation | Implemented with metrics and error-log tools; structured results planned |
| 4. Retrieval-Augmented Generation (RAG) | Planned (pgvector under consideration) |
| 5. Safe Automated Remediation | Planned (dry run first) |
| 6. Post-Remediation Verification | Planned |
| 7. Operations Dashboard | Frontend foundation only |

### Module 5: Safe Automated Remediation (planned)

Remediation controls will include:

- Tool allowlists with predefined, reversible actions.
- Least-privilege AWS permissions, separate from the read-only monitoring identity.
- Policy-based action restrictions.
- Human approval for higher-risk operations.
- Dry-run mode before any real execution.
- Execution timeouts and safeguards.
- Audit logging.
- Prevention of repeated or conflicting actions.

### Module 6: Post-Remediation Verification (planned)

After a remediation action, CloudOps Agent will re-query the relevant metrics, compare pre- and post-remediation conditions, record the outcome, and escalate unresolved incidents. A remediation is not considered successful solely because an API call completed.

## Technology Stack

| Component | Technology | Status |
|---|---|---|
| Backend | Java 21, Spring Boot | Implemented |
| Persistence | PostgreSQL 16, Spring Data JPA | Implemented |
| Schema migrations | Flyway | Implemented |
| Frontend | React, TypeScript, Vite | Foundation implemented |
| Visualization | Recharts | Dependency added |
| Cloud Monitoring | AWS CloudWatch metrics and Logs, AWS SDK for Java | Implemented |
| Automated Monitoring | Spring Boot Scheduling | Implemented |
| Anomaly Detection | Z-score (statistical) + cold-start rule | Implemented |
| Anomaly Detection | Machine learning | Planned |
| AI Framework | Spring AI | Integrated |
| LLM Runtime | Ollama | Integrated |
| Language Model | Qwen3 4B | Integrated |
| Agent Tool Calling | CloudWatch metrics and error-log tools | Verified end to end |
| Knowledge Retrieval | RAG, embeddings, vector database | Planned |
| Remediation | Allowlisted Agent tools | Planned |
| Recovery Verification | Automated metric re-evaluation | Planned |

## Repository Structure

```text
cloudops-agent/
├── backend/           Spring Boot backend, monitoring, detection,
│                      AI investigation, and persistence
└── frontend/          React and TypeScript frontend
```

## Local Development

### Prerequisites

- Java 21.
- Docker Desktop, with the PostgreSQL container `cloudops-postgres` exposing `localhost:5433`.
- Maven Wrapper.
- Node.js LTS.
- Ollama with Qwen3 4B.
- An AWS IAM user for monitoring with read-only access: CloudWatch metrics, and `logs:FilterLogEvents` / `logs:DescribeLogGroups` on the Lambda log groups. Do not use the root user.

### Database

Start Docker Desktop, then:

```powershell
docker start cloudops-postgres
```

`spring.datasource.password` is read from `DB_PASSWORD` and has no default. In Windows PowerShell 5.1:

```powershell
$sec = Read-Host 'Database password' -AsSecureString
$env:DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec))
```

The default database username is `cloudops`. It can be overridden using `DB_USERNAME`.

Flyway applies the migrations in `src/main/resources/db/migration` on startup, so an empty database is created automatically. An existing database without Flyway history is baselined at version 1. Hibernate then validates the schema (`ddl-auto=validate`).

### Ollama

```powershell
ollama pull qwen3:4b
```

The backend expects Ollama at `http://localhost:11434`:

```properties
spring.ai.ollama.base-url=http://localhost:11434
spring.ai.ollama.chat.options.model=qwen3:4b
spring.ai.ollama.chat.options.temperature=0.2
```

### AWS Authentication

The profile and region are configured in `application.properties`:

```properties
cloudops.aws.profile=${AWS_PROFILE:fitcloud-dev}
cloudops.aws.region=ap-southeast-2
```

Setting `AWS_PROFILE` is therefore optional. An empty profile falls back to the SDK default credential chain (for example an IAM role when deployed on AWS).

Sign in as the monitoring IAM user, then verify:

```powershell
aws login --profile fitcloud-dev
aws sts get-caller-identity --profile fitcloud-dev
```

If the browser cannot return to `127.0.0.1` after signing in, use `aws login --profile fitcloud-dev --remote`.

Do not commit credentials, session tokens, or database passwords.

### Start the Backend

```powershell
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--logging.file.name=app.log"
```

Logs are written to the terminal and to `backend/app.log` (log files are ignored by Git). The startup log shows which AWS profile and region are in use.

Useful checks:

```powershell
Select-String -Path app.log -Pattern "ANOMALY|Investigation started|AGENT TOOL|Investigation completed|Investigation inconclusive|Investigation failed"
docker exec -it cloudops-postgres psql -P pager=off -x -U cloudops -d cloudops_db -c "SELECT severity, reason, investigation_status, investigation_report FROM anomaly_events ORDER BY detected_at DESC LIMIT 1;"
```

### Backend Tests

```powershell
cd backend
.\mvnw.cmd test
```

Tests do not connect to or modify the development PostgreSQL database.

### Frontend Development

```powershell
cd frontend
npm ci
npm run dev
```

The Vite development server proxies `/api` requests to `http://localhost:8080`.

## Database Evolution

Schema changes are made only through new Flyway migrations (`V2__...sql`, `V3__...sql`, ...). Migrations that have already been applied are never edited.

Existing `incidents`, `alerts`, and `system_metrics` tables should not be dropped without an explicit data-retention decision.

The automated pipeline currently records anomalies in `anomaly_events`; `incidents` is not yet linked to it. How anomaly events map to incidents will be decided before the remediation and audit phases.

## Development Roadmap

### Phase 1 — Core Infrastructure

- [x] Spring Boot REST API.
- [x] PostgreSQL integration.
- [x] Basic incident management.
- [x] React and TypeScript frontend foundation.
- [x] AWS CloudWatch metric retrieval.
- [x] Spring AI and local Qwen3 integration.
- [x] Register CloudWatch metric retrieval tool.
- [x] Verify end-to-end model-triggered tool execution.

### Phase 2 — Autonomous Monitoring and Detection

- [x] Scheduled CloudWatch monitoring.
- [x] Configurable monitored functions and 5-minute metric windows.
- [x] Statistical (Z-score) error-rate anomaly detection.
- [x] Cold-start rule for functions without enough history.
- [x] Evaluate backfilled windows after downtime.
- [x] Persist anomaly events with investigation status.
- [x] Recover interrupted investigations on startup.
- [x] Versioned migration baseline for the current schema (Flyway).
- [ ] Latency and invocation-volume anomalies.
- [ ] Machine learning-based anomaly detection.

### Phase 3 — Autonomous AI Diagnosis

- [x] Automatically trigger AI investigations from anomaly events.
- [x] Persist investigation reports.
- [x] Distinguish inconclusive investigations (tools returned no data) from completed ones.
- [x] Integrate CloudWatch Logs (error lines, redacted).
- [x] Correlate metrics and error logs in one investigation.
- [ ] Read-only tools for function configuration and deployment history.
- [ ] Implement RAG using embeddings and a vector database.
- [ ] Generate structured root-cause investigation results.

### Phase 4 — Safe Remediation

- [ ] Implement predefined remediation tools.
- [ ] Add policy-based authorization and approval controls.
- [ ] Test simulated (dry-run) remediation.
- [ ] Enable approved actions in controlled environments.
- [ ] Record remediation decisions and execution results.

### Phase 5 — Verification and Dashboard

- [ ] Implement automatic post-remediation verification.
- [ ] Add incident audit trails.
- [ ] Build an operations dashboard.
- [ ] Demonstrate the complete autonomous workflow.

## Project Status

**Active Development — Autonomous Cloud Operations System**

CloudOps Agent monitors FitCloud on a schedule, detects error-rate anomalies (statistically, or by a cold-start rule while history is short), and automatically investigates them with an AI Agent that reads real CloudWatch metrics and redacted error logs, then stores its report.

The next priorities are designing safe remediation (starting with dry runs), read-only tools for function configuration and deployment history, and RAG, followed by recovery verification and the dashboard.

**The project's defining objective is not to answer monitoring questions, but to automatically detect operational failures, investigate their causes, safely respond, and verify recovery.**