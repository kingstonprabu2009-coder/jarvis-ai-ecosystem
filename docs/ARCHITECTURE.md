# JARVIS Architecture

## 1. Design principles

- Brain-first: the Android client is a control surface; the cloud Brain owns orchestration and durable state.
- Provider-independent: providers are adapters behind one internal model interface. Provider APIs never own memory, planning, permissions, or task state.
- Explicit state: every task has a durable ID, lifecycle, event trail, and resumable checkpoint.
- Least privilege: tools declare capabilities and risk; policy is checked before execution; sensitive actions require a user approval bound to the exact action and arguments.
- Tenant isolation: every persisted user-owned record is scoped to an authenticated tenant/user and enforced in application queries and database policy.
- Observable and recoverable: structured logs, trace IDs, idempotency keys, retries with limits, and auditable task events.

## 2. Logical architecture

```text
Android Control Center
  | HTTPS / WebSocket (authenticated)
  v
API Gateway + Auth
  |-- identity, sessions, rate limits, request validation
  v
Brain Orchestrator
  |-- Context Builder ---- Conversation / Memory Store
  |-- Planner ------------ Task / Checkpoint Store
  |-- Policy Engine ------ Permission / Approval Store
  |-- Model Router ------- Provider Adapters (DeepSeek, OpenAI, Claude, local where practical)
  |-- Tool Registry ------ Sandboxed Agent Runtime
  |-- Evaluator / Recovery / Audit Events
  v
PostgreSQL (source of truth) + optional Redis (cache/queue only)
  |
  +--> Object storage for user-authorized files and artifacts
```

## 3. Brain request lifecycle

1. Authenticate the caller and derive tenant/user identity from the verified session, never from client-supplied user IDs.
2. Load the user's conversation and memory under tenant scope.
3. Build a bounded context with provenance, recency, and token-budget rules.
4. Classify intent and required capabilities; select a model route using task requirements, policy, availability, and configured cost limits.
5. Ask the planner for a typed plan. Validate every proposed tool call against schemas and policy.
6. If an action is sensitive or externally consequential, create a pending approval describing the exact operation; do not execute until approved.
7. Execute permitted tools in isolated workers with timeouts, resource limits, and scoped filesystem access.
8. Observe results, validate outputs, retry only transient/idempotent failures, and checkpoint task progress.
9. Persist assistant response, memory candidates, usage, and audit events transactionally where possible.
10. Return a response with task status and trace ID; stream progress separately from durable task state.

## 4. Core service boundaries

- `identity`: accounts, sessions, roles, team membership.
- `conversations`: messages, threads, summaries, context windows.
- `memory`: user-scoped facts/preferences, provenance, confidence, expiry, correction/deletion lifecycle.
- `brain`: orchestration state machine, context assembly, planning, evaluation, recovery.
- `models`: provider-neutral request/response contracts, adapters, routing and fallback policy.
- `tools`: capability registry, JSON schemas, risk levels, policy checks, execution contracts.
- `agents`: isolated job workers for coding, research, and file/project operations.
- `approvals`: exact-action approvals, expiry, replay protection.
- `files`: metadata, ownership, safe paths, versioning, artifact storage.
- `observability`: audit events, traces, metrics, health/readiness.

## 5. Initial technology choices

- Backend: Python 3.12+, FastAPI, Pydantic contracts, SQLAlchemy 2 async.
- Database: PostgreSQL as durable source of truth; migrations are mandatory.
- Queue/cache: Redis only for ephemeral coordination and queued jobs; never sole storage for conversations or memory.
- Agent workers: separate processes/containers with deny-by-default network and filesystem access. No arbitrary host shell in the API process.
- Android: Kotlin + Jetpack Compose, separate application ID and signing key; cloud API client isolated from UI.
- API: versioned REST for commands and WebSocket/SSE for progress; TLS only.
- CI: GitHub Actions for lint, type checks, unit/integration tests, dependency and secret scanning, and Android build.

These are initial decisions and can be revised through documented architecture decision records before implementation depends on them.

## 6. Data ownership and isolation

Every user-owned row carries `tenant_id` and, where applicable, `user_id`. Authorization derives these from the authenticated principal. PostgreSQL row-level security is planned as defense in depth. Team resources use explicit membership and role checks. Cross-user memory retrieval is prohibited by design and tested with adversarial integration tests.

## 7. Model routing

The router consumes a provider-neutral task specification: task type, required capabilities, latency/cost budget, privacy constraints, context size, and user-configured provider preferences. It returns a route decision with a reason code. Provider adapters normalize outputs and errors. Routing never bypasses tool policy or grants tools to a model.

## 8. Task and recovery model

Tasks move through `created -> planning -> awaiting_approval | running -> validating -> completed | failed | cancelled`. Every transition is persisted. Checkpoints store completed step IDs and safe references to outputs, not secrets. Retries require idempotency or explicit compensation. A resumed task revalidates identity, permissions, approval expiry, and resource ownership.

## 9. Android responsibility

Android handles presentation, microphone permission, speech recognition, playback, waveform/activity visualization, notifications, and explicit user approvals. It does not contain provider API keys or become the source of truth for memory/plans. Device-only fallback is opt-in and clearly labeled as local.

## 10. Acceptance gates

No cloud deployment is called complete until authenticated conversations, cross-session memory persistence, tenant isolation, provider routing, approval enforcement, and agent file operations pass integration tests against the deployed environment. No APK is called ready until the signed artifact installs as a distinct app and its cloud/voice flows are device-tested.
