# JARVIS Open-Source Competitor Audit

Date: 2026-12-19
Target: Android 12 / Redmi M2010J19CI
Purpose: Compare public Android-agent implementations with the existing JARVIS architecture. This is a pattern review, not a claim that every external project was exhaustively audited.

## Repositories inspected

| Project | License / maturity evidence | Useful design patterns | Do not copy / cautions |
|---|---|---|---|
| OpenRing | MIT; README says there are currently no committed app unit or instrumentation suites | Kotlin + Compose; Accessibility view-tree parser; compact UI tree; ReAct coordinator; tool dispatcher; explicit tool-risk classifier; cancellation registry; WorkManager scheduling; optional MediaProjection capture; sandboxed QuickJS skills | Its README explicitly says test suites are absent. Its coordinator supports a continuous mode with a very large round limit; JARVIS must keep hard step/time/model-call budgets. |
| Tappy Live | AGPL-3.0-only source headers; hackathon/demo-stage feature set | 16 kHz PCM + AudioRecord/AudioTrack; foreground Live service; indexed UI snapshots; wait-for-idle then re-observe; overlay boxes/cursor; voice pill STOP; assistant/Quick Settings summon paths; explicit MediaProjection foreground service | Do not transplant AGPL code into JARVIS. README itself lists robust multi-turn agent loop and app-specific smoke tests as remaining work. Use platform APIs and independently written implementation only. |
| Omni | Apache-2.0; README calls it experimental and requires a self-hosted Elixir/Phoenix backend and provider key | Kotlin Accessibility agent loop; screen-change detection; screenshot only on changed/first step; recent-action dedupe; bounded max steps; memory guidance; status flows | Backend/API-key/USB-forwarding architecture is not a drop-in fit for JARVIS's Cloudflare Worker route. Some recovery behavior is heuristic; JARVIS must verify every postcondition and never blindly auto-navigate out of a task. |

## JARVIS current source evidence

- Native Kotlin/Compose Android app, minSdk 26, targetSdk 35.
- Existing AccessibilityService reads UI labels and exposes guarded navigation, tap, typing and gesture operations. Snapshot refs include package, window, revision, fingerprint and monotonic capture time.
- AgentOrchestrator has bounded task budgets (24 steps, 32 model calls, 180 seconds by default), fresh-snapshot validation, single-use confirmation and cancellation generation. It is a local task runtime, not a model planner.
- DeviceActionExecutor uses typed verified outcomes; app launch, tap and media dispatch correctly remain unverified until foreground/UI/playback state is observed.
- YouTube multi-step path has explicit state checks and cancellation; CapCut has a dedicated visible-screen workflow.
- Live voice uses direct Gemini Live WebSocket after Worker-issued short-lived token, 16 kHz PCM input, a microphone foreground service, STOP notification, wake lock, reconnect state and diagnostics counters.
- Alarm intent, WorkManager reminders, local notes and media controls exist.
- Holographic dashboard cards and orb UI exist; the news/research surface is not yet proven to be a dedicated holographic news experience.
- Production manifest currently declares microphone foreground service and AccessibilityService only. No MediaProjection service, Accessibility overlay/cursor service, Quick Settings tile, or VoiceInteractionService declaration was found in this scan.
- Backend BrainOrchestrator.ask() still has no inference adapter: a configured route returns model_adapter_unavailable. This is separate from the Android app's Cloudflare Worker path.
- Current APK build has no Sherpa native libraries or ASR model assets. A Sherpa license notice remains in the APK; instrumentation APK retains the test-only Sherpa native dependencies/assets.

## Integration decisions

1. Keep GLM-4.7-Flash as the Worker primary. Keep Gemini Live as voice transport; do not replace the reasoning model or add a second uncontrolled planner.
2. Make the JARVIS policy gateway the final authority. Financial/banking/payment apps remain blocked; send/publish/delete/purchase/account-security actions require exact user confirmation.
3. Adopt the Observe -> compact/index -> one action -> wait for UI idle -> fresh Observe -> verify postcondition pattern. Never trust stale AccessibilityNodeInfo, node indexes, or coordinates.
4. Add optional screen-image observation only through Android's system MediaProjection consent and a visible foreground service. Accessibility remains the default lower-permission path.
5. Add an AccessibilityService-owned visual overlay/cursor with explicit STOP and accessible text states; do not request SYSTEM_ALERT_WINDOW if TYPE_ACCESSIBILITY_OVERLAY suffices.
6. Evaluate Quick Settings and Android assistant entry points as optional summon routes. They must launch the same existing session owner and STOP path; no hidden always-on microphone.
7. Keep bounded retries and duplicate-action guards. No infinite ReAct loop, unbounded continuous mode, or replay of uncertain external actions.
8. Reuse ideas, not code, from AGPL Tappy. MIT/Apache projects may permit code reuse only after file-level license and dependency review; the current implementation plan does not need copied source.

## Next implementation gates

- P0: Finish the feature-to-source-to-setting matrix for all user requirements; verify package safety, fresh screen snapshots, and true postconditions.
- P0: Implement optional MediaProjection consent flow and Accessibility overlay/cursor, then add unit/instrumentation coverage for denial, revoke, STOP, app switch, process death and Android 12 compatibility.
- P0: Close the general app-control Observe/Act/Verify loop without expanding financial app scope.
- P1: Integrate a bounded model/tool planner with the existing Worker brain route; do not mistake the backend FastAPI planner stub for working inference.
- P1: Finish news/research hologram surface and connect it to existing metadata-only search/provenance pipeline.
- P1: Add Quick Settings/assistant summon only after session ownership and lifecycle tests.
- P2: Run user-led Redmi functional tests, collect diagnostics, fix defects, and only then create the release/final APK.

## Build evidence at audit time

- Branch: ui-auth-cloud-smoke; HEAD: 31d48a4.
- Gradle :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest: BUILD SUCCESSFUL; 243 JVM tests, 0 failures/errors/skips.
- Debug APK: 175 MiB; SHA-256: 705f740f76c2fe565a89002bb3f90d297c502f9f7f22eac59be6caae17ea2225.
- AndroidTest APK: 163 MiB; SHA-256: 1617db02c5828dba46b8c911629b0139f119caa038b3f188d7cece813b6dd4b6.
- git diff --check: PASS.
- Production APK contains no Sherpa native libraries or ASR model assets; the remaining Sherpa license notice is not an ASR runtime payload.
- No physical Redmi functional test, install acceptance, voice latency acceptance, or full feature acceptance is claimed.
- No commit, push, deployment, or production D1 write was performed.

## Implementation update — 2026-12-19 (cursor feedback)

- Added a JARVIS-owned transient cursor overlay using Android `TYPE_ACCESSIBILITY_OVERLAY`; it does not request `SYSTEM_ALERT_WINDOW`.
- Wired cursor feedback to fresh-snapshot tap, generic visible-label tap, CapCut visible-label tap, safe text entry, and swipe operations. Overlay is removed on AccessibilityService interruption/destruction.
- This is a source change only. It has NOT been compiled or included in the 175 MiB APK above; that APK predates this cursor implementation.
- Static `git diff --check` passed after the source edit. Runtime overlay rendering, OEM behavior, screen coordinates/insets, and lifecycle must be verified on Redmi Android 12.
- MediaProjection screenshot observation, Quick Settings tile, VoiceInteractionService summon, and a complete model-driven general-app tool loop remain not implemented / not verified.
