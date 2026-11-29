# Security and Threat Model (Initial)

## Protected assets

Provider credentials, user conversations and memories, uploaded files, session tokens, task outputs, signing keys, and approval records.

## Trust boundaries

The Android client, public API, Brain service, provider APIs, agent workers, database, object storage, and CI runners are separate trust zones. Treat model output, web content, files, tool output, and user-supplied project content as untrusted data.

## Mandatory controls

- TLS for all network traffic; secure, rotating sessions; password hashing with a modern adaptive algorithm; optional MFA.
- Provider secrets only in server-side secret storage; never in Android resources, source control, logs, or build artifacts.
- Tenant/user authorization on every data access; database row-level security as defense in depth.
- Tool allowlists and typed schemas; deny by default; isolated workers with CPU, memory, time, filesystem, and network limits.
- Explicit, expiring approval bound to exact action + arguments for sensitive external operations; no automatic financial transactions.
- Prompt-injection defenses: external content is data, not policy; tool permissions come only from server policy.
- Redaction of secrets and personal data in logs; immutable audit trail for approvals and tool execution.
- Dependency scanning, secret scanning, backup encryption, restore drills, and key rotation procedures.

## Threat scenarios to test

1. One user attempts to read another user's thread, memory, file, or task.
2. A model or document asks an agent to ignore policy or exfiltrate credentials.
3. A replayed or expired approval is used to execute a different operation.
4. A malicious path attempts traversal outside an authorized project workspace.
5. A provider outage or malformed response causes unsafe fallback or duplicate tool execution.
6. A worker attempts network access or resource exhaustion outside its grant.

This document is a starting threat model, not a claim that controls have already been implemented.
