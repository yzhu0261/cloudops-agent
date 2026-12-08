CloudOps Agent

CloudOps Agent is an AI-powered autonomous cloud operations system that detects anomalies in a running cloud application, investigates their causes, executes authorized remediation actions, and verifies recovery.

The project integrates Spring Boot, PostgreSQL, React, AWS CloudWatch, statistical and machine-learning anomaly detection, Spring AI, AI Agents, and Retrieval-Augmented Generation (RAG).

Its core objective is a closed-loop cloud operations workflow:

Automated Monitoring → Anomaly Detection → AI Agent Diagnosis → Safe Remediation → Post-Remediation Verification

Unlike a monitoring dashboard or a conversational AI assistant, CloudOps Agent proactively identifies and investigates operational issues without a user starting each investigation.

The initial integration target is FitCloud, an AWS serverless application using Lambda, API Gateway, and DynamoDB. The first monitored function is SaveWorkout.

Project Status: Active development. Scheduled monitoring, statistical anomaly detection, and automatically triggered AI investigations are implemented and verified end to end against real CloudWatch data. CloudWatch Logs, RAG, remediation, verification, and the dashboard are under development.

Project Goals

CloudOps Agent aims to:

Continuously monitor backend services without manual API requests.
Detect operational anomalies using statistical analysis and machine learning.
Automatically trigger AI Agent investigations when anomalies are detected.
Correlate metrics, application logs, and operational knowledge to identify likely root causes.
Use RAG to retrieve relevant incident histories, documentation, and remediation runbooks.
Execute only predefined remediation actions under explicit safety policies.
Verify recovery using fresh operational evidence.
Record investigations, decisions, actions, and outcomes for auditing.
Scope of "automatic remediation"

The Agent does not modify application source code and does not receive unrestricted infrastructure access. Remediation is limited to an allowlist of predefined, reversible operational actions (for example, rolling a Lambda alias back to a previous version, or adjusting concurrency or timeout settings within bounds). Higher-risk actions require human approval.

When the root cause is an application defect, the expected outcome is an evidence-backed diagnosis and recommendation for a developer, not an automated code change.

System Architecture
text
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
Anomaly Detection              [statistical: implemented]
[ML: planned]
|
Anomaly Detected?
/        \
No          Yes
|            |
Continue          v
Monitoring   AI Agent Investigation   [implemented: metrics tool]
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

Monitoring and anomaly detection start the workflow automatically. The AI Agent gathers evidence, produces a diagnosis, and (in later phases) selects permitted remediation tools. Execution remains subject to safety policies and approval requirements.

Current Implementation
1. Backend Infrastructure

Java 21 and Spring Boot.

REST API architecture.
PostgreSQL persistence through Spring Data JPA (ddl-auto=validate).
Incident creation, retrieval, pagination, filtering, and status management.
System metrics collection infrastructure.
AWS CloudWatch integration through the AWS SDK for Java.
Unit tests that use mocks and do not modify the development database.
2. Automated Monitoring

A Spring Boot scheduler collects Lambda metrics without user interaction.

Runs every 60 seconds (cloudops.monitoring.interval-ms) for the functions listed in cloudops.monitoring.functions.
Collects completed 5-minute windows of Invocations (Sum), Errors (Sum), and Duration (Average).
Stores each window in lambda_metric_samples.
Backfills missing windows from the previous 72 hours after downtime.
Logs AWS failures (for example, expired credentials) and retries on the next cycle instead of stopping.
3. Anomaly Detection

Current method: statistical, not machine learning.

Z-score detection on the error rate of each window against a recent baseline.
Windows with no invocations are skipped.
Detected anomalies are stored in anomaly_events with severity, observed value, baseline, z-score, and an investigation_status.

Machine-learning detection (for example, Isolation Forest) and latency / invocation-volume anomalies are planned.

4. Autonomous AI Agent Investigation

Investigations start automatically from anomaly events.

InvestigationScheduler picks up PENDING events every 30 seconds (cloudops.investigation.interval-ms).
Event lifecycle: PENDING → IN_PROGRESS → COMPLETED | FAILED.
On startup, events left IN_PROGRESS by a previous shutdown are returned to PENDING. This assumes a single application instance per database.
The Agent (Spring AI ChatClient, Ollama, Qwen3 4B) uses a window-scoped CloudWatch metrics tool to retrieve the actual data for the anomaly window.
The report is stored in investigation_report, with investigation_finished_at; errors are stored in investigation_error.

Verified behaviour:

With valid AWS credentials, the Agent retrieved real metrics for the anomaly window and correctly identified a manually inserted test event as inconsistent with the real data.
Without valid credentials, the Agent reported that evidence was insufficient instead of fabricating data.

Known limitations:

Reports are free-form text, not yet structured.
An investigation whose tools could not retrieve any data is still marked COMPLETED.
CloudWatch Logs are not yet available to the Agent.

POST /api/agent/investigate remains as a development and debugging interface. It is not the trigger for investigations.

5. Frontend Foundation

React, TypeScript, Vite, and Recharts. The frontend is a development foundation; the operations dashboard is planned.

Core Development Modules
Module	Status
1. Automated Monitoring	Implemented
2. Anomaly Detection	Statistical (Z-score) implemented; ML planned
3. Autonomous AI Agent Investigation	Implemented with metrics tool; logs tool and structured results planned
4. Retrieval-Augmented Generation (RAG)	Planned (pgvector under consideration)
5. Safe Automated Remediation	Planned (dry run first)
6. Post-Remediation Verification	Planned
7. Operations Dashboard	Frontend foundation only
   Module 5: Safe Automated Remediation (planned)

Remediation controls will include:

Tool allowlists with predefined, reversible actions.
Least-privilege AWS permissions.
Policy-based action restrictions.
Human approval for higher-risk operations.
Dry-run mode before any real execution.
Execution timeouts and safeguards.
Audit logging.
Prevention of repeated or conflicting actions.
Module 6: Post-Remediation Verification (planned)

After a remediation action, CloudOps Agent will re-query the relevant metrics, compare pre- and post-remediation conditions, record the outcome, and escalate unresolved incidents. A remediation is not considered successful solely because an API call completed.

Technology Stack
Component	Technology	Status
Backend	Java 21, Spring Boot	Implemented
Persistence	PostgreSQL 16, Spring Data JPA	Implemented
Frontend	React, TypeScript, Vite	Foundation implemented
Visualization	Recharts	Dependency added
Cloud Monitoring	AWS CloudWatch, AWS SDK for Java	Implemented
Automated Monitoring	Spring Boot Scheduling	Implemented
Anomaly Detection	Z-score (statistical)	Implemented
Anomaly Detection	Machine learning	Planned
AI Framework	Spring AI	Integrated
LLM Runtime	Ollama	Integrated
Language Model	Qwen3 4B	Integrated
Agent Tool Calling	CloudWatch metrics tool	Verified end to end
Knowledge Retrieval	RAG, embeddings, vector database	Planned
Remediation	Allowlisted Agent tools	Planned
Recovery Verification	Automated metric re-evaluation	Planned
Repository Structure
text
cloudops-agent/
├── backend/           Spring Boot backend, monitoring, detection,
│                      AI investigation, and persistence
└── frontend/          React and TypeScript frontend
Local Development
Prerequisites
Java 21.
Docker Desktop, with the PostgreSQL container cloudops-postgres exposing localhost:5433.
Existing cloudops_db database.
Maven Wrapper.
Node.js LTS.
Ollama with Qwen3 4B.
AWS credentials with read permissions for CloudWatch.
Database

Start Docker Desktop, then:

powershell
docker start cloudops-postgres

Set the database password:

powershell
$env:DB_PASSWORD = Read-Host 'Database password' -MaskInput

The default database username is cloudops. It can be overridden using DB_USERNAME.

Hibernate uses ddl-auto=validate, so the schema (including lambda_metric_samples and anomaly_events) must exist before the application starts.

Ollama
powershell
ollama pull qwen3:4b

The backend expects Ollama at http://localhost:11434:

properties
spring.ai.ollama.base-url=http://localhost:11434
spring.ai.ollama.chat.options.model=qwen3:4b
spring.ai.ollama.chat.options.temperature=0.2
AWS Authentication

The application reads credentials from an AWS CLI profile. The profile must be set in the same terminal that starts the backend; otherwise the SDK falls back to the default profile.

powershell
aws login --profile fitcloud-dev
$env:AWS_PROFILE = "fitcloud-dev"
$env:AWS_REGION = "ap-southeast-2"
aws sts get-caller-identity --profile fitcloud-dev

Do not commit credentials, session tokens, or database passwords.

Start the Backend
powershell
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--logging.file.name=app.log"

Logs are written to the terminal and to backend/app.log (ignored by Git).

Useful checks:

powershell
Select-String -Path app.log -Pattern "Investigation started|Investigation completed|Investigation failed|Recovered"
docker exec -it cloudops-postgres psql -P pager=off -x -U cloudops -d cloudops_db -c "SELECT investigation_status, investigation_report, investigation_finished_at FROM anomaly_events;"
Backend Tests
powershell
cd backend
.\mvnw.cmd test

Tests do not connect to or modify the development PostgreSQL database.

Frontend Development
powershell
cd frontend
npm ci
npm run dev

The Vite development server proxies /api requests to http://localhost:8080.

Database Evolution

The schema is validated at startup. New tables and columns (lambda_metric_samples, anomaly_events, and the investigation report columns) must be captured in versioned migrations so the database can be rebuilt reproducibly.

Existing incidents, alerts, and system_metrics tables should not be dropped without an explicit data-retention decision.

The automated pipeline currently records anomalies in anomaly_events; incidents is not yet linked to it. How anomaly events map to incidents will be decided before the remediation and audit phases.

Development Roadmap
Phase 1 — Core Infrastructure
[x] Spring Boot REST API.
[x] PostgreSQL integration.
[x] Basic incident management.
[x] React and TypeScript frontend foundation.
[x] AWS CloudWatch metric retrieval.
[x] Spring AI and local Qwen3 integration.
[x] Register CloudWatch metric retrieval tool.
[x] Verify end-to-end model-triggered tool execution.
Phase 2 — Autonomous Monitoring and Detection
[x] Scheduled CloudWatch monitoring.
[x] Configurable monitored functions and 5-minute metric windows.
[x] Statistical (Z-score) error-rate anomaly detection.
[x] Persist anomaly events with investigation status.
[x] Recover interrupted investigations on startup.
[ ] Versioned migration baseline for the current schema.
[ ] Latency and invocation-volume anomalies.
[ ] Machine learning-based anomaly detection.
Phase 3 — Autonomous AI Diagnosis
[x] Automatically trigger AI investigations from anomaly events.
[x] Persist investigation reports.
[ ] Distinguish inconclusive investigations (tools returned no data) from completed ones.
[ ] Integrate CloudWatch Logs.
[ ] Correlate metrics and logs.
[ ] Implement RAG using embeddings and a vector database.
[ ] Generate structured root-cause investigation results.
Phase 4 — Safe Remediation
[ ] Implement predefined remediation tools.
[ ] Add policy-based authorization and approval controls.
[ ] Test simulated (dry-run) remediation.
[ ] Enable approved actions in controlled environments.
[ ] Record remediation decisions and execution results.
Phase 5 — Verification and Dashboard
[ ] Implement automatic post-remediation verification.
[ ] Add incident audit trails.
[ ] Build an operations dashboard.
[ ] Demonstrate the complete autonomous workflow.
Project Status

Active Development — Autonomous Cloud Operations System

CloudOps Agent now monitors FitCloud on a schedule, detects error-rate anomalies statistically, and automatically investigates them with an AI Agent that retrieves real CloudWatch evidence and stores its report.

The next priorities are distinguishing inconclusive investigations, adding CloudWatch Logs as Agent evidence, and introducing RAG, followed by controlled remediation and recovery verification.

The project's defining objective is not to answer monitoring questions, but to automatically detect operational failures, investigate their causes, safely respond, and verify recovery.