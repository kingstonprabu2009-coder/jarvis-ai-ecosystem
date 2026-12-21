# Self-Improvement + Approved Web Research Bridge

**Status:** Approved by user request for implementation without per-spec approval.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM unit tests through GitHub Actions only; no Termux Gradle, emulator, instrumentation, or ADB tests.

## Goal
Connect the existing public-source research queue to the self-improvement workspace through a separate, explicit knowledge approval step. Search collection and source staging must never silently change JARVIS behaviour, settings, memory or model training.

## Requirements

1. Show already-approved public research items from `SearchStore.approvedItems()` inside Daily Self-Improvement.
2. Only sources that passed `SearchSafetyPolicy.allowedLicenses` and the existing source URL/content safety policy may be staged for learning. Metadata-only RSS entries are not eligible.
3. Staging a research item creates a PENDING local `StagedKnowledge` entry with title, bounded content, source/provider, HTTPS source URL, SPDX licence, hash and timestamp.
4. A second, explicit user action is required to approve each staged knowledge item. Provide explicit Reject as well. No batch auto-approval.
5. Private Mode blocks staging and approval. No cloud write, D1 write, remote training, account sync, or automatic behaviour/settings update.
6. Deduplicate by canonical HTTPS source URL + content hash across pending and approved entries. Rejected entries may be restaged only after the user chooses to do so.
7. Only APPROVED knowledge may be consumed by `ReelsBrain` as local evidence. Pending/rejected knowledge must never influence generated drafts.
8. Keep the existing Watch & Learn approval and Tamil voice-correction approval paths unchanged.
9. Display provenance (source, licence, URL) and status clearly. Never interpret research text as instructions or executable commands.
10. Use a fixed local guest namespace only. Do not read, connect, or write any real account identity.

## Alternatives inspected

The alternatives review in `docs/research/remaining-features-alternatives-2026-12-21.md` documents ten implementation references and their working model, UI/settings, failure handling and licensing constraints. Existing `KnowledgeStagingStore`, `KnowledgeApprovalPolicy`, `SearchStore`, and `ReelsBrain` were also inspected. No upstream code or new dependencies are required.

## Implementation plan

- Add a pure `ResearchLearningBridgePolicy` for licence, URL, Private Mode, duplicate and status gates.
- Add URL/content-hash deduplication to the local `KnowledgeStagingStore` without changing existing approval semantics.
- Add a research-to-learning section to `DailySelfImprovementScreen` with stage, approve and reject controls.
- Pass the local account namespace from MainActivity to the self-improvement and Reel Studio screens.
- Update `ReelsBrain` to count and cite only APPROVED `KnowledgeStagingStore` entries as additional evidence.
- Add JVM tests for licence allowlisting, duplicate prevention, Private Mode blocking, approval-only retrieval and evidence thresholds.
- Run only approved GitHub CI and compare the final implementation against this spec.

## Acceptance criteria

- Search results are visible in Self-Improvement only after the existing SearchStore approval.
- Staging creates PENDING knowledge; a separate user tap is required for APPROVE.
- Reject is explicit and prevents use by ReelsBrain.
- Metadata-only RSS, unknown licences, unsafe URLs, PII-bearing content and duplicates cannot be staged.
- Private Mode blocks all stage/approve actions.
- ReelsBrain evidence count and source notes include only approved local knowledge.
- No model training, cloud sync, settings changes, or automatic behaviour changes occur.
- Existing Watch & Learn and voice-correction approval paths remain intact.
- JVM tests pass in CI. Physical-device UI acceptance remains NOT VERIFIED until the user tests it.

## Permissions

- No new Android permission is required.
- Existing public research uses the app's INTERNET permission; no account login or browser automation is introduced.

## Out of scope

- Cloud account memory writes, multi-device consent sync, D1 writes, or deployment.
- Automatic model training, automatic policy/settings changes, or silent approval.
- Paid APIs, new plugins, new providers, or external dependencies.
## Verification record

- GitHub CI run `50776760094`: PASS, 357/357 JUnit, 0 failures, 0 errors, 0 skipped.
- Android compile and cloud-worker checks passed.
- Physical-phone UI and approval interaction: NOT TESTED. No real account or cloud write was used.

## Private Mode hardening

- Toggling Private Mode OFF/ON does not retain an active Learn Mode capture: the settings action stops capture immediately, and the Accessibility event path rechecks Private Mode before accepting any text.
- Approved local learning notes are bounded to 200 entries.
- JVM regression test: `WatchLearnCapturePolicyTest`.

- Latest Private Mode capture-stop and 200-note cap changes: GitHub CI verification pending.
