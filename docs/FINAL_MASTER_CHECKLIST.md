# JARVIS Final Master Checklist

Purpose: one consolidated delivery checklist for the final APK. This is an audit baseline, not a claim that every item is implemented. “Code found” means source exists; it does not prove runtime correctness. “Not found” means the current source/manifest scan did not find the capability.

## Phase 1 — Stability and reliability
1. [PARTIAL] Startup, lifecycle, and crash recovery — crash reporting/startup instrumentation exist; full device proof pending.
2. [PARTIAL] Main UI/state architecture — Compose app exists; `MainActivity.kt` is ~3,000 lines and needs maintainability review.
3. [CODE FOUND] Bounded reconnect/backoff and session recovery — Gemini Live reconnect logic exists; device failure-matrix proof pending.
4. [CODE FOUND] Cloud fallback and bounded error responses — Worker tests cover fallback and 503 response structure.
5. [PARTIAL] Cancellation, duplicate-action prevention, and task resume — some gates/state logic exist; end-to-end proof pending.
6. [CODE FOUND] Resource/battery guard — background resource guard exists; real-device profiling pending.
7. [NOT VERIFIED] Offline/poor-network behavior — needs controlled network and process-lifecycle tests.

## Phase 2 — AI brain and intelligence
8. [CODE FOUND] GLM-4.7-Flash remains the primary Worker model — protected by a passing Worker test.
9. [CODE FOUND] Fast fallback policy — Worker has a 600 ms fallback path; production latency distribution not verified here.
10. [PARTIAL] Model/task routing — Worker and backend routing code exist; backend orchestrator inference adapter is not connected.
11. [PARTIAL] Long-term memory — local and cloud memory stores/endpoints exist; retention, isolation, and recall quality need verification.
12. [CODE FOUND] Task planning — planners exist; autonomous multi-step execution needs end-to-end proof.
13. [NOT FOUND] JARVIS APK runtime skill/agent registry — ChatGPT engineering skills do not ship inside the APK.
14. [PARTIAL] Self-check and result verification — backend self-check exists; action-level verification coverage is incomplete.

## Phase 3 — Live voice
15. [CODE FOUND] Direct Gemini Live client via Worker-issued session credentials.
16. [CODE FOUND] 16 kHz PCM microphone streaming and manual VAD signals.
17. [PARTIAL] Tamil/Tanglish/English recognition and Chennai-style voice response — language handling exists; real speech accuracy needs device samples.
18. [CODE FOUND] Barge-in and queued-audio clearing logic — automated Worker source test passes.
19. [NOT VERIFIED] Mic-end to first-audio target under 1.5 seconds — needs phone measurements.
20. [CODE FOUND] Reconnect/session diagnostics and timing counters.
21. [CONFLICT] Sherpa/local ASR implementation and native assets remain in the tree (~48 MB ASR assets plus ~51 MB `app/libs`); this conflicts with the agreed no-local-ASR scope and needs a safe removal plan.
22. [NOT VERIFIED] Continuous voice across screen-off, background, app-switch, network loss, and STOP — full device matrix pending.

## Phase 4 — Voice-driven phone control
23. [CODE FOUND] Android AccessibilityService semantic screen access.
24. [NOT FOUND] MediaProjection screenshot/screen-mirroring service in the current manifest/source scan.
25. [CODE FOUND] Voice command parsing/planning and chained commands.
26. [CODE FOUND] Safe tap, type, swipe, scroll, back, home, and app launch paths.
27. [PARTIAL] Observe → plan → act → verify — verified runner exists; broad app-by-app postcondition coverage pending.
28. [NOT FOUND] Virtual cursor visual feedback layer; no manual cursor control is intended.
29. [CODE FOUND] Financial/banking and credential-screen blocking policy.
30. [CODE FOUND] Confirmation gate for consequential external actions.
31. [NOT VERIFIED] Broad installed-app compatibility on current high-RAM iQOO devices.

## Phase 5 — Cloud, security, and multi-user
32. [CODE FOUND] Cloud login/register/session handling in the Android client and Worker.
33. [PARTIAL] 3–4 member family/team limit — role/invite controls exist; exact enforcement and isolation need review.
34. [CODE FOUND] Role checks and admin/user separation in backend/Worker paths.
35. [CODE FOUND] Secure API-key storage boundary; Gemini key must remain server-side.
36. [CODE FOUND] Usage/account monitoring endpoints and client views.
37. [PARTIAL] Backup/export and recovery paths exist; restore drill and encryption review pending.
38. [PARTIAL] Crash/security audit endpoints exist; privacy review and data-minimization verification pending.

## Phase 6 — Search and productivity
39. [CODE FOUND] Search repository and search voice-intent paths.
40. [PARTIAL] Research/source presentation — knowledge/search data paths exist; source-quality and UI verification pending.
41. [CODE FOUND] Alarm intent support.
42. [CODE FOUND] Timer intent support.
43. [PARTIAL] WorkManager-backed persistent reminder scheduling and undo cancellation added; Android build/device delivery verification pending.
44. [NOT FOUND] Google Calendar integration in the current Android source scan.
45. [CODE FOUND] Workspace file/folder selection and persistence paths.

## Phase 7 — Professional UI and hologram
46. [PARTIAL] Compose UI, orb, and dashboard components exist; complete design-system review pending.
47. [CODE FOUND] Live listening/thinking/speaking UI components exist; all state transitions need device QA.
48. [CODE FOUND] Animated orb visualization exists.
49. [NOT FOUND] Android floating hologram overlay service/permission flow in current source/manifest scan.
50. [PARTIAL] Settings and permission flows exist; coverage and consistency review pending.
51. [PARTIAL] Loading, empty, error, offline, and permission-denied states need a complete screen-by-screen audit.
52. [NOT VERIFIED] High-refresh/high-RAM device animation performance and accessibility.

## Phase 8 — Creator intelligence and video editing
53. [PARTIAL] Reels/content brain components exist; live trend research and daily non-repeating calendar need verification.
54. [PARTIAL] Script/prompt/reference-style helpers exist; storyboard-to-final workflow not verified end-to-end.
55. [CODE FOUND] Media toolchain inspection/routing exists in backend; installed-tool availability and licensing still need validation.
56. [CODE FOUND] Android video project/timeline/editor/export code exists.
57. [CODE FOUND] Overlay tracks, captions, transitions, and motion-graphic code exist; rendering QA pending.
58. [NOT VERIFIED] Google Flow/ComfyUI/Blender/Remotion/HyperFrames integrations — must be validated individually; do not add LTX.
59. [NOT VERIFIED] GPU-on-demand policy, quota protection, and final quality-check pipeline.

## Phase 9 — QA and final release
60. [CODE FOUND] Android unit-test suite exists; execution is restricted to approved GitHub CI.
61. [PASS] Worker typecheck passed in the current local audit.
62. [PASS] Worker tests: 11/11 passed after correcting one stale buffer-size assertion from 1,200 to the current 4,800-byte production floor; no test was removed or weakened.
63. [PASS] Backend pytest suite: 26 passed, including Tamil/Tanglish financial-command blocking regression coverage.
64. [NOT RUN] Android build/unit tests, emulator tests, and real-device acceptance tests — no CI was triggered and no local Gradle build was run.
65. [NOT RUN] Final signed APK, checksum, install/upgrade test, rollback proof, and release handoff.

## Current execution constraints
- Preserve branch `ui-auth-cloud-smoke` and all existing dirty/untracked user work.
- Do not edit `.gitignore`, `.ci-*`, or existing dirty Worker source without explicit approval.
- Do not delete or weaken tests.
- Keep GLM-4.7-Flash as primary; keep Gemini API credentials server-side.
- Banking/payment apps remain blocked.
- No push, CI, deployment, or APK build without explicit approval.
- LTX is excluded.
