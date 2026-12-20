# FIGMA JARVIS — Phase 2 Audit Update
Date: 2026-12-20
Branch observed: ui-auth-cloud-smoke
HEAD observed: 499d2ff
Status: PARTIAL — initial source-backed inventory refreshed; detailed policy/data-flow review remains.

## 1. Repository safety snapshot
- Repository path: /data/data/com.termux/files/home/jarvis
- Branch: ui-auth-cloud-smoke (tracking origin/ui-auth-cloud-smoke)
- HEAD: 499d2ff — feat(task-runner): add durable SQLite task queue and recovery tests
- Working tree: extensive pre-existing modified and untracked files, including .gitignore, app control code, backend files, Worker files, CI evidence folders, and documentation.
- No existing dirty file was edited by this audit. No reset, clean, stash, commit, push, deployment, or D1 operation was run.
- Protected .gitignore, .ci-* artifacts, and dirty Worker edits remain untouched.

## 2. Build and module inventory
- Android Gradle project includes one Gradle module: :app.
- Android application: Kotlin + Jetpack Compose.
- app/build.gradle.kts observed: compileSdk 35, minSdk 26, targetSdk 35, Java/Kotlin target 17, Compose BOM 2024.12.01.
- Backend has separate Python project metadata: backend/pyproject.toml and backend/requirements.txt.
- Cloud Worker has its own package.json and wrangler.toml.
- CI workflow files present: ci-android.yml, gemini-live-bench.yml, jarvis-daily-data-collector.yml, publish-remote-content.yml.
- Test-file inventory from filesystem: 80 Android test/instrumentation files, 5 backend test files, 3 Worker test-like files. Counts are file counts, not proof that tests pass.

## 3. Android source map (initial)
- UI/navigation: app/src/main/java/com/kingston/jarvis/ui/
- Agent runtime: app/src/main/java/com/kingston/jarvis/agent/
- Device control/accessibility: app/src/main/java/com/kingston/jarvis/control/
- Voice: app/src/main/java/com/kingston/jarvis/voice/
- Safety/policy: app/src/main/java/com/kingston/jarvis/safety/
- Security: app/src/main/java/com/kingston/jarvis/security/
- Brain/search/media/workspace: corresponding brain/, search/, media/, workspace/ packages.
- Primary navigation currently exposes LIVE, CHAT, VOICE, WORKSPACE.
- Android manifest declares a launcher MainActivity, a non-exported microphone foreground service, and a non-exported AccessibilityService protected by BIND_ACCESSIBILITY_SERVICE.

## 4. Voice path evidence
- GeminiLiveVoiceClient obtains a short-lived token through the configured endpoint and then uses a direct Gemini WebSocket.
- The inspected source sends PCM as audio/pcm;rate=16000.
- Mic input queue is bounded at 250 pending messages; overflow drops oldest queued PCM messages and records diagnostics.
- This confirms source-level design only. End-to-end phone latency, interruption, reconnect, screen-off and Tamil/Tanglish quality still require current device evidence.

## 5. Permission and security review flags
- AndroidManifest.xml currently declares INTERNET, REQUEST_INSTALL_PACKAGES, READ_CONTACTS, RECORD_AUDIO, MODIFY_AUDIO_SETTINGS, POST_NOTIFICATIONS, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MICROPHONE, WAKE_LOCK, WRITE_SETTINGS and network-state access.
- READ_CONTACTS, REQUEST_INSTALL_PACKAGES and WRITE_SETTINGS need explicit feature justification, least-privilege review, and user-facing permission-flow tests before release.
- Accessibility package blocking, exact-action confirmation, and postcondition verification were not fully traced in this pass. They remain open audit items; do not infer that the policy is complete from the manifest.
- No secrets were printed or intentionally inspected.

## 6. CI / release review flags
- Workflow inventory confirms separate Android CI, Gemini Live benchmark, daily data collection, and remote-content publishing workflows.
- The Android CI workflow contains build/test, emulator evidence, and release-proof logic; a full job-by-job trigger and mutation audit remains outstanding.
- No workflow was dispatched. No build, test, benchmark, APK signing, deploy, rollback, or database write was run in this audit.

## 7. Findings and next checks
1. Preserve the current dirty working tree; do not run destructive Git cleanup commands.
2. Complete source tracing for financial-app deny rules, approval binding, Accessibility action freshness, STOP/cancellation, and action postconditions.
3. Map Worker routes to Android callers and backend routes; verify authentication, tenant/user scoping, secrets, and data retention.
4. Review dependency licenses and exact versions, including locally bundled AARs, before proposing reuse or changes.
5. Inspect CI triggers and every write-capable workflow path before any workflow dispatch.
6. Keep app source changes blocked until the complete Figma design/prototype receives explicit approval at G5.

## 8. Honest verification status
- Branch/HEAD/worktree inspection: PASS (read-only snapshot).
- Module/build configuration inventory: PASS (source inspection).
- Initial Android source and manifest inspection: PASS (partial).
- Full security/data-flow/permission audit: PARTIAL / NOT COMPLETE.
- Build and tests: NOT RUN.
- Real-device verification: NOT RUN.
- Figma design/prototype: NOT STARTED.
- App source changes: NONE in this audit.
- Commit/push/deploy/release: NONE.

This report is an incremental audit note, not a claim that Phase 2 or governance gate G2 is complete.


## 9. Additional safety-path trace (2026-12-20)
- SafetyPolicy.kt contains an explicit denylist of major banking/payment package IDs and financial-intent detection. It also checks password/OTP/PIN-like screens and generic browser/WebView text.
- AgentPolicyGateway rejects financial/restricted intents and blocked packages before execution. AgentActionPolicy maps FINANCIAL to BLOCK and external-send/purchase/destructive/security risks to confirmation.
- AgentOrchestrator checks screen snapshot package/window/fingerprint/revision/time freshness (5-second maximum), and stores a pending/approved proposal for single-use consumption.
- STOP/cancel paths increment a generation and clear pending approvals.
- **Open verification risk:** ActionProposal currently contains toolName, risk, snapshot and targetNodeId, but no explicit action-argument payload. The source comment says approval is bound to the exact proposal; confirm downstream dispatch cannot substitute different arguments after approval.
- **Observed incomplete postcondition:** DeviceActionExecutor reports that a successful tap means Android accepted the tap, while the resulting screen state is “not yet verified.” Treat tap as dispatched, not completed, until a fresh post-action observation verifies the expected result.
- Package denylist and text heuristics are defense-in-depth, not a guarantee that every financial app or embedded payment surface is recognized. Keep fail-closed behavior and add regression cases for unfamiliar bank apps/WebViews.
- These are source-review findings only. No tests were run and no code was changed.
