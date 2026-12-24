# CloudOps Agent

**CloudOps Agent is an AI-powered autonomous cloud operations system that detects anomalies in a running cloud application, investigates their causes, executes authorized remediation actions, and verifies recovery.**

The project integrates Spring Boot, PostgreSQL, React, AWS CloudWatch (metrics and logs), statistical and machine-learning anomaly detection, Spring AI, AI Agents, and Retrieval-Augmented Generation (RAG).

Its core objective is a closed-loop cloud operations workflow:

**Automated Monitoring → Anomaly Detection → AI Agent Diagnosis → Safe Remediation → Post-Remediation Verification**

Unlike a monitoring dashboard or a conversational AI assistant, CloudOps Agent proactively identifies and investigates operational issues without a user starting each investigation.

The initial integration target is **FitCloud**, an AWS serverless application using Lambda, API Gateway, and DynamoDB. The first monitored function is `SaveWorkout`.

> **Project Status:** Active development. Monitoring, anomaly detection, evidence-based AI diagnosis and rollback *planning* run end to end without manual steps. In a live demo, a buggy `SaveWorkout` version was deployed; CloudOps Agent flagged the failure, collected metrics, error logs and deployment history, located the failing line of code, and recorded a dry-run proposal to roll the `live` alias back, 51 seconds after the anomaly was detected and without changing anything in AWS ([details](#end-to-end-demo-bad-deployment-to-rollback-proposal)). Executing rollbacks, recovery verification, RAG and the dashboard are not started yet.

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
   Monitoring   Evidence Collection      [implemented: metrics, error logs,
                (rule-based, in code)     deployment history]
                     |
              +------+------+
              |             |
              v             v
        AI Analysis     RAG Knowledge    [AI analysis: implemented]
        (LLM, no tools) Retrieval        [RAG: planned]
              |             |
              +------+------+
                     |
                     v
             Root Cause Analysis
                     |
                     v
            Remediation Decision         [implemented: rollback policy,
            (deterministic policy)        dry-run proposals only]
                     |
              Safety / Approval          [planned]
                     |
                     v
             Authorized Action           [planned]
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

Monitoring and anomaly detection start the workflow automatically. Evidence is gathered by code following fixed rules, the language model only writes the diagnosis from that evidence, and whether to propose a remediation is decided by a deterministic policy, not by the model. Execution will remain subject to safety policies and approval requirements.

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

**Evidence is collected by code, not by the model.** An earlier version let the model decide which tools to call. During testing, Qwen3 4B skipped the deployment-history tool and then invented a deployment-related cause. Automatic investigations now work in two steps:

1. `EvidenceCollector` (plain Java, fixed rules) calls three read-only tools directly:
  - `get_lambda_window_metrics`: Invocations, Errors and Duration for the anomaly window. Always collected.
  - `get_lambda_error_logs`: ERROR lines from CloudWatch Logs for that window, reduced to error type, error message and failing code location. Collected when the window had errors (or metrics were unavailable).
  - `get_lambda_deployment_info`: which version the `live` alias points to, the previous version, and the most recent published versions with upload times. Collected under the same condition.
2. A separate model client **without tools** (Spring AI `ChatClient`, Ollama, Qwen3 4B) receives the evidence and writes the report. Its system prompt requires it to use only the evidence, separate evidence from hypotheses, distinguish bad input from code defects, never claim that anything was fixed, and never invent statistics or tools.

Every tool call is counted. An investigation is `COMPLETED` only if at least one call returned real data; otherwise it ends `INCONCLUSIVE` (for example with expired AWS credentials) instead of producing a diagnosis without evidence.

Log content is **redacted** (bearer tokens, JWTs, email addresses) before it reaches the model, the report or the database.

Verified behaviour:

- Invalid request body: the backfilled window (2 invocations, 2 errors) was flagged by the cold-start rule and the report identified `SyntaxError` at `index.mjs:10:28` (`JSON.parse` of the request body).
- Bad deployment: see the [end-to-end demo](#end-to-end-demo-bad-deployment-to-rollback-proposal).

Known limitations:

- Reports are free-form text, not yet structured.
- The model can still make arithmetic mistakes or over-interpret version descriptions (see the demo). Decisions are therefore never taken from the report text.
- The Agent cannot see function code, configuration, API Gateway or DynamoDB.

`POST /api/agent/investigate` remains as a development and debugging interface, where the model calls the tools itself. It is not the trigger for automatic investigations.

### 5. Rollback Planning (dry run)

After an investigation is `COMPLETED`, `RemediationPlanner` decides whether to propose rolling the function's `live` alias back to the previous version. The decision is made by `RollbackPolicy`, a deterministic class with seven checks applied in order:

1. The function is on the remediation allowlist (`cloudops.remediation.functions`).
2. The anomaly window had errors.
3. Deployment evidence exists and the function has a `live` alias.
4. A previous published version exists.
5. The current version was uploaded no later than the end of the anomaly window (the deployment came before the failure).
6. The current version was uploaded within `cloudops.remediation.max-deployment-age-hours` (default 24) of the window, so old deployments are not blamed.
7. No proposal was recorded for the same function within `cloudops.remediation.cooldown-minutes` (default 30).

If all checks pass, a row with status `DRY_RUN` is stored in `remediation_actions` and a `DRY RUN: would roll back ...` warning is logged. Otherwise the reason for skipping is logged. A database constraint allows at most one proposal per anomaly event.

Only `COMPLETED` investigations are planned. Planning errors are logged and never change the investigation result. **Nothing in AWS is modified**: the monitoring identity is read-only, and no execution code exists yet.

### End-to-end demo: bad deployment to rollback proposal

Run against the real FitCloud `SaveWorkout` function (24 December 2026):

1. A version with a deliberate bug (`requestData.exercise.length`, a typo for `exercises`) was published as version 3 and the `live` alias was moved to it.
2. Saving workouts from the FitCloud web app failed: 2 invocations, 2 errors in the 07:00–07:05 UTC window, `TypeError: Cannot read properties of undefined (reading 'length')` at `index.mjs:33:46`.
3. CloudOps Agent, without any manual step:
  - flagged the window as an anomaly (cold-start rule);
  - collected metrics, error logs and deployment history (3 tool calls succeeded, 0 failed);
  - produced a report naming version 3, the error and the failing line;
  - passed all seven policy checks and recorded `ROLLBACK_ALIAS live 3 → 2, DRY_RUN`.

   Anomaly detected to proposal recorded: **51 seconds**.
4. The alias was then moved back by hand in the AWS console and saving worked again.

Lessons from the demo:

- The report said version 3 was uploaded "5 minutes" before the window; the real gap was 15 seconds. It also treated version 2's description text as evidence that version 2 was faulty. Neither affected the proposal, which comes from the policy, but timing facts should be computed in code and given to the model.
- Version 2 had been published by mistake with the same code as version 1, so "previous version" was a healthy version. A future policy should prefer the last version known to have been healthy.
- After a long downtime, backfilling 31 hours of windows took around 40 minutes at the default interval, which delays detection.

### 6. Database Migrations

Flyway migrations in `src/main/resources/db/migration`:

- `V1__baseline.sql`: the original tables (`alerts`, `incidents`, `system_metrics`, `lambda_metric_samples`, `anomaly_events`).
- `V2__create_remediation_actions.sql`: rollback proposals, linked to `anomaly_events`, unique per event, indexed by function and time for the cooldown check.

### 7. Frontend Foundation

React, TypeScript, Vite, and Recharts. The frontend is a development foundation; the operations dashboard is planned.

## Core Development Modules

| Module | Status |
|---|---|
| 1. Automated Monitoring | Implemented |
| 2. Anomaly Detection | Z-score + cold-start rule implemented; ML planned |
| 3. Autonomous AI Agent Investigation | Implemented (code-collected evidence: metrics, error logs, deployment history); structured results planned |
| 4. Retrieval-Augmented Generation (RAG) | Planned (pgvector under consideration) |
| 5. Safe Automated Remediation | Rollback policy and dry-run proposals implemented; approval and execution planned |
| 6. Post-Remediation Verification | Planned |
| 7. Operations Dashboard | Frontend foundation only |

### Module 5: Safe Automated Remediation

Implemented:

- Allowlist of functions that may be remediated.
- A single predefined, reversible action: move the `live` alias to the previous published version.
- Deterministic policy checks (deployment timing, deployment age, previous version available).
- Dry-run mode: proposals are recorded, nothing is executed.
- Prevention of repeated actions (one proposal per event, cooldown per function).
- Audit record of each proposal in `remediation_actions`.

Planned:

- Human approval endpoint for proposals.
- A separate, least-privilege AWS identity allowed only to update the `live` alias of allowlisted functions; the monitoring identity stays read-only.
- Execution with timeouts and safeguards, and statuses beyond `DRY_RUN`.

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
| Cloud Monitoring | AWS CloudWatch metrics and Logs, Lambda API (read-only), AWS SDK for Java v2 | Implemented |
| Automated Monitoring | Spring Boot Scheduling | Implemented |
| Anomaly Detection | Z-score (statistical) + cold-start rule | Implemented |
| Anomaly Detection | Machine learning | Planned |
| AI Framework | Spring AI | Integrated |
| LLM Runtime | Ollama | Integrated |
| Language Model | Qwen3 4B | Integrated |
| Evidence Tools | Metrics, error-log and deployment-history tools, called by code | Verified end to end |
| Knowledge Retrieval | RAG, embeddings, vector database | Planned |
| Remediation | Deterministic rollback policy, dry-run proposals | Implemented (no execution yet) |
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
- An AWS IAM user for monitoring with read-only access. Do not use the root user. It needs:
  - CloudWatch metrics read access;
  - `logs:FilterLogEvents` and `logs:DescribeLogGroups` on the Lambda log groups;
  - `lambda:GetAlias`, `lambda:ListAliases` and `lambda:ListVersionsByFunction` on each monitored function (`arn:...:function:<name>` and `arn:...:function:<name>:*`).

### AWS-side Setup for Monitored Functions

Rollback planning assumes each monitored function is deployed through versions and an alias:

1. Every deployment uploads the code, **publishes a new version**, and then moves the `live` alias to it (`cloudops.deployment.alias`, default `live`).
2. API Gateway invokes the alias (`<function>:live`), not `$LATEST`. API Gateway also needs permission to invoke the alias.
3. Published versions are immutable, so the previous version is always available to roll back to.

Without an alias, deployment evidence reports `NO_ALIAS` and no rollback is proposed.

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
Select-String -Path app.log -Encoding UTF8 -Pattern "anomaly event saved|Investigation started|Investigation completed|Investigation inconclusive|Investigation failed|DRY RUN|Remediation"
docker exec -it cloudops-postgres psql -P pager=off -x -U cloudops -d cloudops_db -c "SELECT severity, reason, investigation_status, investigation_report FROM anomaly_events ORDER BY detected_at DESC LIMIT 1;"
docker exec cloudops-postgres psql -U cloudops -d cloudops_db -c "SELECT function_name, action_type, alias_name, from_version, to_version, status, created_at FROM remediation_actions ORDER BY created_at DESC;"
```

After a long downtime, catching up on missed windows can take a while. For a demo, the interval can be shortened for one terminal session only:

```powershell
$env:CLOUDOPS_MONITORING_INTERVAL_MS = "5000"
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

The automated pipeline currently records anomalies in `anomaly_events` and rollback proposals in `remediation_actions`; `incidents` is not yet linked to either. How anomaly events map to incidents will be decided before the remediation and audit phases.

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
- [x] Read-only deployment-history tool (Lambda versions and alias).
- [x] Collect evidence in code; the model only analyses it.
- [ ] Compute timing facts in code before they reach the model.
- [ ] Read-only tool for function configuration.
- [ ] Implement RAG using embeddings and a vector database.
- [ ] Generate structured root-cause investigation results.

### Phase 4 — Safe Remediation

- [x] Deploy the monitored function through versions and a `live` alias.
- [x] Deterministic rollback policy (allowlist, deployment timing and age, cooldown).
- [x] Record dry-run rollback proposals (`remediation_actions`).
- [x] Demonstrate bad deployment → detection → diagnosis → dry-run proposal on the real function.
- [ ] Approval endpoint for proposals.
- [ ] Separate least-privilege identity for executing rollbacks.
- [ ] Execute approved rollbacks and record the results.

### Operational Improvements

- [ ] Make the number of backfilled windows per cycle configurable, so the monitor catches up faster after downtime.
- [ ] Prefer the last version known to be healthy as the rollback target.

### Phase 5 — Verification and Dashboard

- [ ] Implement automatic post-remediation verification.
- [ ] Add incident audit trails.
- [ ] Build an operations dashboard.
- [ ] Demonstrate the complete autonomous workflow.

## Project Status

**Active Development — Autonomous Cloud Operations System**

CloudOps Agent monitors FitCloud on a schedule, detects error-rate anomalies (statistically, or by a cold-start rule while history is short), collects metrics, redacted error logs and deployment history, has a local model write a diagnosis from that evidence, and records a dry-run rollback proposal when a deterministic policy finds that a recent deployment matches the failure.

The next priorities are approving and executing rollbacks with a separate least-privilege identity, then verifying recovery after a rollback, followed by RAG and the dashboard.

**The project's defining objective is not to answer monitoring questions, but to automatically detect operational failures, investigate their causes, safely respond, and verify recovery.**