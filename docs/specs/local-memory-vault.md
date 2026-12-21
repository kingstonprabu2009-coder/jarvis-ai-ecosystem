# Local Memory Vault — User-Entered, Private-Mode Aware

**Status:** Approved by user request for implementation without per-spec approval.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM unit tests through GitHub Actions only; no Termux Gradle, emulator, instrumentation, ADB or APK build.

## Goal
Provide cross-session local memory without connecting a real account, writing cloud memory, or silently collecting personal data.

## Alternatives inspected

The existing alternatives review covers local SharedPreferences, Android DataStore, Room/SQLite, encrypted preference storage, cloud memory and vector retrieval approaches, including persistence, UI/settings, failure handling and licensing. Existing `WatchLearnStore`, `TamilCorrectionMemory`, `ReferenceStyleLibrary`, `CloudBrainClient` memory UI and Private Mode settings were inspected. No upstream code or new dependency is copied.

## Requirements

1. Memory is entered manually by the user; no automatic capture from browser history, messages, contacts, screen content, audio or other personal sources.
2. Store entries only in app-private local preferences under a fixed `guest`/local namespace. Do not read account IDs, connect a new account, sync to cloud, or write D1.
3. Reject blank, oversized, email/phone, password, PIN, OTP, payment/account identifiers and unsafe URL-like content using the existing safety sanitizer.
4. Maximum 100 entries, 500 characters per entry, and automatic 180-day retention from creation. Prune expired entries on read/write.
5. Add, edit, delete and clear are explicit user actions. Show a confirmation before clearing all entries.
6. Private Mode blocks all memory mutations and blocks using local memory as generation context. Existing notes remain locally stored and read-only while Private Mode is active.
7. When Private Mode is OFF, manually entered local memory may be used only as local evidence for Reel Studio drafts. It is never sent to cloud models or used for model training, automatic settings changes or automatic actions.
8. Display a clear “LOCAL ONLY · NOT SYNCED” label and the retention limit.
9. Cloud memory, approved-device sync and cross-device consent sync remain unimplemented until separate permission for real accounts, deploy and D1 writes.

## Implementation plan

- Add pure `LocalMemoryPolicy` for sanitization, retention, entry limits and Private Mode gates.
- Add `LocalMemoryStore` with app-private SharedPreferences, fixed local namespace, bounded JSON and automatic expiry pruning.
- Replace the Memory tab's cloud-memory controls with a local-only Memory Vault UI.
- Remove cloud memory load/add/update/delete/export calls from the Memory tab path.
- Pass Private Mode to Reel Studio; use local memory only when Private Mode is OFF.
- Add JVM tests for PII rejection, TTL, limits, deduplication and Private Mode.
- Run approved GitHub CI and compare implementation with this spec.

## Acceptance criteria

- Manual entries persist across app restarts on the same installation.
- No account or cloud memory endpoint is called by the Memory tab.
- Private Mode prevents add/edit/delete/clear and prevents memory from influencing Reel Studio drafts.
- Unsafe or personal identifiers are rejected.
- Expired entries are pruned and at most 100 remain.
- Clear-all requires confirmation.
- JVM tests pass in CI. Physical-device persistence and UI interaction remain NOT TESTED until user testing.

## Permissions

- No new Android permission. No network, account, plugin or cloud access required.

## Out of scope / pending permission

- Cloud memory sync, approved-device pairing, multi-user profiles, remote backup, cloud consent sync, D1 writes and deployment.
- Encrypted-at-rest storage beyond Android's app-private sandbox; adding encryption dependencies requires separate review.

## Verification record

- Local-only store, explicit-entry UI, Private Mode gate and JVM policy tests implemented; GitHub CI verification pending.
- `AndroidManifest.xml` sets `android:allowBackup="false"`; the local memory preference file is not included in Android Auto Backup.
- Physical-device persistence, Private Mode interaction and restart behaviour: NOT TESTED.
