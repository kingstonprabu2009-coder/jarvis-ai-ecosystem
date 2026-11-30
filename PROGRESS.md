# FINAL MASTER PROMPT — latest checkpoint (30 Nov 2026)

This section supersedes older delivery-order statements below. Current required order: **1 VOICE → 2 LIVE → 3 ORB → 4 EDITING → 5 SIMPLE UI → 6 COMMANDS → 7 CHAT → 8 BRAIN → 9 CLOUD**. Never launch or interact with the physical app screen; builds/tests run on the CI emulator only. Keep cloud deployment disabled unless explicitly authorized.

## Item 1 — VOICE single-engine correction (implementation prepared; CI pending)
- Removed the English-only Kitten TTS runtime and language-based voice router. `MultilingualSpeechTts` now normalizes every Tamil, Tanglish and English reply and sends it through the one selected Piper Rasa Male Medium engine.
- Added reviewed Tamil-script readings for common English terms, acronyms and named products/services; added regression tests for JARVIS and named entities. Visible transcript/subtitle text is not changed. The current English/Tanglish sample corpus fails CI if Latin words remain unnormalized.
- CI instrumentation now creates 10 Tamil, 10 English and 10 Tanglish WAVs through the same Piper engine. No alternate voice currently passes the Tamil + English same-voice gate, so no alternative is listed. Generated WAVs establish synthesis, not human intelligibility; POCO M3 listening/pronunciation remains `NEEDS-USER-TEST`.
- Run `46436781861` first failed because pre-existing Orb UI test hooks were not included in the voice commit. Run `46437408934` included the Orb hooks and compiled the Android APKs/tests, but a lexicon test caught uppercase `POCO` being spelled out by the acronym fallback before its reviewed name mapping. Fixed the precedence in `d0e8881`; CI run `46438565350` is validating that fix.
- Fixed `final-release-proof` dependencies so free-tier runs can verify the signed APK and local Piper proof even when optional Cloudflare deployment/remote latency jobs are skipped. The remote cloud latency benchmark remains optional and cloud deployment remains off.
- Commit `13e4850` (Chat history restore + attachment safety tests) has been pushed; its CI result is being checked. Voice correction is in the working tree and awaits its own commit/run.

## Item 2 — LIVE latency correction (implementation prepared; CI pending)
- Measured cause in source: the local streaming ASR already consumes 320-sample (20 ms) chunks and updates partial transcript text, but the app's external end-of-speech detector waited 3,000 ms after speech. This caused avoidable turn delay before the cloud request.
- Reduced trailing-silence endpoint from 3,000 ms to 700 ms; pauses shorter than 700 ms reset the timer, preserving natural mid-sentence pauses. sherpa-onnx endpoint rules are aligned to 700 ms. Finalization now appends 100 ms rather than 660 ms of synthetic silence before `inputFinished()`.
- Added measured fields for STT first partial, capture/end-of-speech, ASR finalization, first model token, full cloud RTT, Worker model time, first Piper audio and total turn-to-first-audio. Values are shown in the diagnostics UI; they are measurements, not claimed targets.
- Added a unit test proving a 600 ms pause is tolerated, resumed speech resets the timer, 699 ms does not close the utterance, and 700 ms does. Worker TypeScript typecheck and 11 Worker security tests pass locally; Android CI/emulator validation is pending.
- Added an authenticated Cloudflare Workers AI `stream:true` voice route, SSE delta/done/error events, shared Neuron reservation/settlement, and memory save after successful completion. Android now parses SSE, feeds sentence-boundary chunks to a single Piper speech queue, displays partial words/reply text, and speaks the first complete sentence while later tokens continue. Existing deployed Worker gets a buffered compatibility fallback on 404/405; cloud deploy remains disabled pending authorization. End-to-end streaming is not verified until the updated Worker is deployed and tested.
- A real continuous-turn/interrupt/background-service test and physical microphone latency test are also pending.

## Item 3 — ORB CI prerequisite (implementation committed separately; emulator proof pending)
- The existing emulator smoke test had begun calling orb frame-sample and 1/2/4/8 cluster debug hooks, but the matching `OrbView.kt` implementation was still uncommitted. This caused the first voice CI run to fail at `compileDebugAndroidTestKotlin` with unresolved `resetFrameSamples`, `debugFrameSamples` and `debugClusterCount` references; it was not a voice-source compile failure.
- Committing the matching implementation adds bounded frame-interval sampling, cached GLES shader locations, adaptive particle starting quality, relative pinch scaling and deterministic cluster-count/frame-sample hooks used by the emulator test.
- This is a CI/test prerequisite and ORB implementation increment, not proof of the complete requested orb. Full emulator re-test is pending; physical clipping/FPS and POCO M3 performance remain `NEEDS-USER-TEST`.

## Item 3 — ORB fullscreen/aspect correction (implementation prepared; CI pending)
- Changed the OpenGL surface from a centered square-sized view to a transparent full-size view. The GL surface keeps a transparent clear color and translucent pixel format; the orb itself is aspect-corrected in every shader so portrait/landscape viewports remain circular rather than stretched. A 0.78 normalized scale keeps particles/rings within safe margins.
- Added portrait, landscape and square viewport scale unit tests. The existing multi-touch split/merge/drag/pinch/twist/hold/burst and frame-sample hooks remain. Diagnostics now display FPS, ms/frame and a rolling 512-frame sample recording count with a reset action; this is performance-sample recording, not a screen-video recording. CI emulator screenshots/FPS proof are pending; no physical phone was touched.

## Item 4 — EDITING workbench increment (implementation prepared; CI pending)
- Editor CI run `46439905160` compiled debug and Android-test APKs; 51 unit tests ran with one failure because a JVM unit test invoked Android's stub `Uri.parse()`. Replaced that test with a pure parallel-track planner test; rerun pending.
- Meesho prompt now has `VIDEO CONFIGURATION` and per-product `SCENE` sections, Thunglish silent on-screen dialogue, medium-size graphics, one supplied price badge per product, SFX-only/no music/no voiceover, exact required caption and no aspect-ratio text in the generated prompt. It keeps `T-SHIRTS` normalization and does not invent product claims. User still taps Share manually.
- Added Media3 ExoPlayer hardware-decoded preview for the first selected clip; added multiple parallel SFX audio sequences (each starts at time zero), explicit transform keyframes with scale/X/Y interpolation and persistence, manual BPM-grid trim snapping, measured export elapsed time, and a manual Share chooser for the completed MediaStore video. Existing 1080p H.264/AAC export, speed ramps, HSL grade, static overlays, autosave and undo remain.
- Honest limits: one sequential video track only; audio-track offsets/volume automation are not yet editable; BPM snapping is manual and does not analyze the audio; preview is first-clip decode only and does not preview export effects. Transitions, masks/chroma key, background removal, tracking, stabilization, noise cleanup, timed captions, animated text, voice corrections and external editor control remain UNFINISHED. POCO M3 render speed/heat/quality require device testing.

## Item 5 — SIMPLE UI and Workspace increment (implementation prepared; CI pending)
- Removed the user-facing LIBRARY destination and its knowledge/source-choice screen. Bottom navigation now has one WORKSPACE entry containing Memory, Tasks and Files; Memory and Tasks are subpages, not separate top-level tabs. Files are copied into app-private `files/workspace`, capped at 25 MB each, and never uploaded automatically.
- Consolidated permission actions into one Permissions screen with Allow buttons for microphone/notifications and exact Android settings destinations for Accessibility and Modify System Settings. Status is read from Android and rechecked on resume; opening settings never marks access as granted.
- Chat link handling now rejects local/private URL literals and unsupported schemes on-device. The Worker adds public DNS A/AAAA checks through Cloudflare DNS, blocks redirects, restricts response type/size, and labels fetched page text as untrusted reference data in the model system prompt. Worker typecheck and 12 security tests pass locally. **Not deployed** (`deploy_cloud=false`); DNS lookup and fetch are separate operations, so DNS-rebinding pinning is not yet proven. Full link-fetch deployment is BLOCKED pending a verified network-pinning approach and explicit cloud-deploy authorization.

## Item 6 — COMMANDS safety/coverage increment (implementation prepared; CI pending)
- Added “leave/close/exit JARVIS app” as a safe Home action, spoken correction handling that replaces the previous step and re-runs whole-chain safety preflight, plus common “down/up” and “pause it” variants. Existing navigation, scrolling, tapping, volume, app open, media search/play, multi-step ordering, and STOP parsing remain.
- Screen-interacting actions now require the Accessibility service so the current window can be checked before app launch, navigation, search, playback or taps; without it, JARVIS asks the user to enable it instead of proceeding blindly. STOP and manual session shutdown cancel delayed media-key callbacks. Financial/restricted apps and credential/payment screens remain blocked; calls/sends/posts/deletes/purchases remain confirmation-required and are not auto-executed.
- Android CI and emulator proof pending. The app does not yet implement a user-confirmed external call/message/post/purchase executor; those actions remain safely unexecuted rather than pretending they were completed.

## Item 7 — CHAT reliability increment (implementation prepared; CI pending)
- Existing Chat already persists the last 100 local message pairs, has a `+` picker for photos/videos/files, requires explicit consent before selected content is sent, processes media locally (up to three silent video frames), and uses the AES-256-GCM Android Keystore API-key vault. Added PDF support by rendering at most three pages to compact previews; no raw PDF is stored or uploaded. Failed cloud/attachment requests now restore the prompt to the composer so the user can tap SEND to retry. The Chat header links to the encrypted key vault; references are labelled as references, not source choices.
- The earlier emulator run exposed that the test fixture used `file://` URIs while the processor only opened `content://` streams. Added explicit file-scheme stream and descriptor handling for internal/test files; rerun pending.
- API provider keys remain local-only and are not connected to provider APIs; no secret is printed or transmitted. PDFs/visual attachments cannot be fully scanned for sensitive text, so the explicit consent warning remains. CI validation pending.

## Item 8 — BRAIN automatic research and corrections (implementation prepared; CI pending)
- Chat now performs invisible on-demand research for allowlisted software-development topics using the curated official documentation index, official GitHub REST Search API and Hugging Face Hub API. Search results are filtered by the existing permissive SPDX license allowlist; at most four references are considered and at most two public pages are fetched. No repository archives or model weights are downloaded; page contents are not persisted. Research is intentionally not run in Live, preserving its low-latency path.
- Retrieved documentation/repository text is explicitly untrusted reference data in the system prompt. The Brain has no source-editing or shell tools, and the prompt forbids self-editing, third-party AI automation and commercial AI-output collection. Clear, safe user corrections (e.g. explicit “remember”, “from now on”, “I prefer”, “I meant” forms) are stored as separate editable `correction` memory records; credential/financial/restricted content is excluded. `SOURCES.md` documents sources and licence policy.
- Local Worker typecheck passes; security suite 14/14 passes. Cloud deploy and database changes remain disabled; live auto-research/correction persistence is pending CI and deployment authorization. User-link DNS-rebinding pinning remains a separate unresolved security blocker from Item 5.

## Item 9 — CLOUD operations increment (implementation prepared; CI pending)
- Neuron budget guard remains enforced per user and shared account. D1 migration `0007_cloud_admin_features.sql` adds redacted crash reports, admin audit events and a signed-release manifest table. All seven migrations applied successfully to a local SQLite validation database; backup SELECTs are valid.
- Added authenticated password change (verifies current password, rotates all sessions and returns a fresh session), opt-in crash-report upload (local redacted file until user taps Send; server rate/size limits and second-stage PII/credential/URL scrubbing), admin-only logical backup export (excludes emails, password hashes/salts, sessions, invite codes/hashes, reset tokens and raw action prompts), admin-only security audit and admin crash-log review.
- Added update-manifest publish/check endpoints. The server pins the existing APK signer SHA256 and accepts only HTTPS release hosts and 64-character APK hashes. The app only checks the manifest and opens the release page on user action; it does not download or install. No release distribution host is configured.
- Existing admin invite API is retained and now writes audit events; no real invite was generated. Forgot-password email delivery remains BLOCKED until a verified free-tier sender/domain is configured; no email or reset token was created or sent. R2 remains disabled; only Workers + D1 free-tier services are configured.
- Worker TypeScript check passes and security suite is 19/19; migrations and backup queries pass local SQLite validation. Android CI pending. Cloud deployment remains disabled (`deploy_cloud=false`).
- Cloud integration CI run `46444950714` caught Kotlin syntax errors from comma-separated local `val` declarations in the update checker; split them into valid declarations. No runtime behaviour or checks were weakened; rerun pending.

## Current truthful status
- VOICE: single-engine implementation committed; uppercase-name lexicon fix prepared, **CI pending**; POCO M3 listening `NEEDS-USER-TEST`.
- LIVE: implementation prepared locally; Android CI/emulator and updated Worker deployment/end-to-end proof pending. Physical microphone latency remains `NEEDS-USER-TEST`.
- ORB: PARTIAL; gestures and orb states have emulator proof, visual clipping/physical FPS need review.
- EDITING: PARTIAL; advanced effects and POCO M3 render-time proof remain.
- SIMPLE UI, COMMANDS, CHAT, BRAIN and CLOUD: PARTIAL/UNFINISHED per the detailed historical checkpoints below; do not promote without item-specific green tests and proof.

---

## Part 5 — knowledge, memory, tasks and prompt library checkpoint (30 Nov 2026)
- Added editable cloud memory entries: add, edit and delete through authenticated endpoints.
- Added a local offline task list with add/complete/delete and the ability to save planner steps as checklist items. Planner steps remain suggestions; no autonomous agent execution is claimed.
- Added a public knowledge library using official GitHub and Hugging Face public metadata APIs plus a curated official documentation index. Results are licence-filtered, host-allowlisted, safety-filtered and saved to D1 with source, licence and URL metadata. No private repositories, model weights or commercial AI outputs are collected.
- Cloud answers now return retrieved source citations; Chat displays source title, source type, licence and a user-tapped reference link.
- Added a local prompt/correction library for image and video prompts, with editable saved entries.
- Offline basics now include local tasks, saved prompts, deterministic commands and planner checklists. Local generative inference and autonomous multi-agent execution remain unimplemented and are not claimed.
- Added emulator coverage for task/prompt persistence, cloud memory add/edit/delete, and an authenticated knowledge search → save → reload → cited-answer flow. Worker TypeScript typecheck passes locally; Android compile/emulator verification is pending. Part 5 code is committed and pushed in `4ae2fa9` (`add public knowledge library and offline brain tools`); CI run `46383983439` is validating the Android build, cloud migration and eight emulator tests.

---

## Part 7 — editing workbench implementation checkpoint (30 Nov 2026)
- Replaced the previous one-button render path with a local edit workbench: multi-clip sequential video timeline, a separate SFX audio sequence, per-clip trim start/end milliseconds, global speed and a timestamp-based 1×→fast→slow→base speed ramp, 9:16/16:9 1080p output, HSL hue/saturation/lightness, per-clip product/title/category/price overlays, mute-source-audio default, local project autosave, and an in-memory 20-step undo stack.
- Added per-product supplied name/price/details fields and a Meesho prompt builder with `VIDEO CONFIGURATION` and `SCENE` blocks, silent Thunglish on-screen dialogue, no music/voice, SFX-only direction, supplied-data-only claims, `T-SHIRTS` category normalization, and the exact required caption. The user still manually shares to Instagram.
- Added unit tests for speed-ramp timing and Meesho prompt constraints, emulator persistence round-trip for edit-project settings, and a CI-only synthetic MP4/SFX input. A new emulator test now performs a real Media3 export and verifies 1080×1920 dimensions, duration and separate audio/video tracks; this proof is pending the next CI run.
- Exports are copied into the user-visible `Movies/JARVIS` media library on Android 10+; the CI export test verifies the MediaStore publish result as well as the MP4 tracks and dimensions.
- Part 7 remains PARTIAL: no beat-sync, transitions, masks/chroma key, background removal, motion tracking, stabilization, audio denoise, animated text/keyframe UI, multi-video compositing, voice corrections, live preview, or automatic app control. External creative-app integrations are not connected; no external credits are accessed or consumed.
- POCO M3 output target is 1080p with a 30fps maximum; encoder acceleration is device-selected. Export time, thermal load and visual quality remain `NEEDS-USER-TEST`.
- Part 7 base editor and related UI/safety fixes are committed and pushed as `3c75830` (`build 1080p reel editor and guard device actions`). CI run `46382142662` failed Android compilation on the unsupported 1.9-era speed builder method; the version-compatible correction is in the current working tree. CI run `46383983439` for commit `4ae2fa9` contains eight emulator tests, including synthetic 1080p export, MediaStore publication, cloud memory CRUD and knowledge-library integration. No Part 7 feature is marked DONE until green.

---

## Part 4 — safety boundary update (30 Nov 2026)
- Expanded the local app-control and chat safety policy to block additional restricted app-package and intent categories. The deterministic command parser, accessibility package guard, app launcher and Cloud Worker prompt gate all use the policy. Generic device actions remain available; protected screens and financial actions remain blocked.
- Added unit coverage for restricted package and intent rejection. This is a guardrail, not a claim that all third-party apps can be controlled or classified perfectly. Worker and backend checks passed in run `46382142662`; Android build failed before the emulator suite, so full verification remains pending.

---

## Part 6 — chat, attachments and encrypted key storage checkpoint (30 Nov 2026)
- Added a Chat `+` picker for photos, videos and files. Selected photos are downscaled/compressed in memory; videos produce up to three still frames (no audio); TXT/MD/CSV/JSON are parsed locally. PDF and other binary document extraction are not supported yet. A consent checkbox is required before any selected content is sent. Text attachments are preflight-blocked if they appear to contain passwords, OTPs, API keys or financial credentials.
- Extended the authenticated Worker request to analyze images/video frames with Cloudflare Workers AI `@cf/moondream/moondream3.1-9B-A2B`, then use the existing text model for the final answer. The Worker does not store attachment bytes in D1/R2 and attachment requests are excluded from automatic memory saving. The shared Neuron budget reserves/settles estimated vision tokens and reports `estimated_tokens` when any vision input is used. Official model and pricing references are in `SOURCES.md`; Workers Free includes 10,000 Neurons/day, no paid tier or unofficial endpoint is configured.
- Added a local Android Keystore AES-256-GCM API-key vault with save/read/delete and masked UI. Keys are not logged, sent to the Worker or used by a provider API yet. Emulator instrumentation now verifies a dummy test-only key round-trip, ciphertext-at-rest and deletion; no real key is included.
- Chat history remains local and can be disabled with Private mode. File bytes/URIs are not stored in chat history. Chat response streaming and PDF extraction remain unfinished.
- Part 6 code and source updates are committed and pushed as `e32d997` (`add consent-based chat attachments and encrypted key vault`). CI run `46379742911` completed FAILURE: Android build, unit/backend tests, Worker typecheck and deployment passed; emulator tests failed because the Live header changed from the exact `SESSION TRANSCRIPT` semantics label to `SESSION TRANSCRIPT · LOCAL HISTORY`, while four UI tests still waited for the exact old label. This single label mismatch caused the registration wait timeout and three immediate display assertions. The Live header is now split into exact `SESSION TRANSCRIPT` and separate `LOCAL HISTORY` labels; the API-vault selector was also updated to the new UI label. These fixes are committed in `3c75830`; run `46382142662` failed during Android compilation before UI tests could run, so the selectors are not yet re-verified.

---

## Part 1 — orb interaction implementation checkpoint (30 Nov 2026)
- Added pinch zoom (bounded 0.62×–1.55×), two-finger twist rotation, drag-to-spread, long-hold gathering, and release burst. Particle field transitions through 1/2/4/8 moving clusters; cluster centers orbit/wobble so they separate, float, and merge as the spread decays. Sphere and rings fade while split; all orb layers honor zoom. Existing morph shapes, rings, filaments, voice amplitude reaction, transparency and measured adaptive particle quality remain.
- Added an emulator instrumentation assertion for pinch/twist/cluster split/hold/release and a new `orb-interaction-split.png` proof artifact. This is not yet CI-verified. The physical POCO M3 frame rate remains `NEEDS-USER-TEST`.
- Part 1 remains PARTIAL: no separately-rendered collision physics or individual sphere meshes for each cluster, no independent multi-orb drag handles, and no device performance measurement yet. CI runs `46378375001` and `46378438446` failed on the same exact Live transcript-label mismatch; the fix is committed in `3c75830` and awaits re-test after the Android compile fix; run `46382142662` failed before emulator tests.
- Current Part 2/4 commits `12b8292` and `b9fafab` are pushed. Part 1 gesture code is committed as `ec57d94` and pushed; CI verification is pending.

---

## Part 4 — initial on-device action engine checkpoint (30 Nov 2026)
- Added and committed an offline deterministic command parser and AccessibilityService executor in `b9fafab` / `ec57d94`; additional app/intent safety checks are committed in `3c75830`. Commands include Back, Home, Recents, scroll up/down, move/swipe directions, tap a named visible label, read visible screen text locally, volume up/down/mute, brightness with Android's explicit Modify system settings permission, app launch by installed launcher label, Spotify/YouTube search, active-media play/pause, and STOP. Simple actions bypass cloud; screen text is never sent to cloud and is not saved in Live history.
- Multi-step parser handles `then`, `and`, Tanglish `panni`, and Tamil connectors; known pattern `Spotify open panni indha song play pannu` resolves to app launch + active-media play. App search uses Android launcher intent visibility, not QUERY_ALL_PACKAGES. Search results are opened, not falsely reported as auto-playing; playback depends on app/queue/account.
- Safety expanded: financial/banking/wallet/UPI app packages and intents are blocked; password, CVV, OTP, PIN and verification-code screens are blocked; call/send/message/post/delete/purchase/order/share commands are refused for manual confirmation. The app does not automatically perform those external actions.
- Settings now reports actual microphone/accessibility/modify-settings permission states and links to Android permission pages. Accessibility service still needs the user to enable it in Android Settings.
- Added unit tests for offline command parsing, multi-step order, STOP, wake-word absence, app/media patterns and confirmation-required actions. The parser and tests are committed; the new safety-boundary additions still need a green full CI run.
- Part 4 remains PARTIAL: the initial action engine is committed as `b9fafab` (included in `ec57d94` CI runs); the additional app/intent safety-policy checks are committed in `3c75830`, pending CI verification. No robust context target for `tap that`, no verified action-result loop for gestures, no general semantic planner/corrections across arbitrary tasks, no guarantee of playback in third-party apps, and no automated confirmation dialog.
- Part 2 incremental audio-focus resume and local Live history are in commit `12b8292` (pushed); CI runs `46378375001` and `46378438446` for the subsequent `ec57d94` branch state failed on the exact transcript-label selector mismatch, fixed in commit `3c75830`; run `46382142662` failed before emulator tests, so re-test is pending. Dedicated microphone foreground service/STOP notification is still unimplemented. If a phone call causes Activity `ON_STOP`, the existing background-stop rule may end the session before audio focus can resume; physical call/mic testing remains `NEEDS-USER-TEST`.
- Historical run `46375799204` for commit `42481db` later completed successfully. Newer Part 2/Part 4 changes are tracked separately in commits `12b8292`, `b9fafab`, `ec57d94` and `3c75830`; the current full workflow is pending the Media3 compatibility fix.

---

## Live-session continuation update — 30 Nov 2026
- Commit `42481db` fixes the CI release-proof artifact lookup. Evidence from run `46371831057` showed the report and WAV were present under a nested `emulator-chat-screenshots/` path; the final job incorrectly assumed a flattened artifact. New validation uses a unique recursive report lookup. Run `46375799204` is validating this correction (Android build currently in progress at last check; backend and Worker checks passed).
- Additional Part 2 changes now in the working tree: Android audio-focus handling pauses microphone capture on phone-call/other-audio interruptions; preserves an in-flight spoken reply and restarts it after focus returns; resumes listening when interruption occurs during capture; retries delayed focus grants; releases focus on STOP/tab exit. Live transcript/reply history is stored locally (last 100 turns) with a CLEAR control. The microphone permission explanation now accurately says local ASR is preferred and only recognized text goes to cloud. Added MIUI/POCO battery-saver guidance. These edits are not yet committed or CI-verified.
- Still not implemented: dedicated microphone foreground service with STOP notification; call interruption that backgrounds/stops the Activity can still trigger the existing explicit ON_STOP termination rule. Do not claim call-resume proof until emulator audio-focus instrumentation and a physical phone call test; physical mic/hearing remains `NEEDS-USER-TEST`.
- Existing proof: run `46371831057` emulator instrumentation `OK (6 tests)`, including 20 simulated session cycles, silence/noise gate unit tests, error recovery, STOP invalidation at each stage, local sherpa ASR 20-run test, Piper 20-run first-audio test, 30 language sample WAVs and a long reply WAV. The final workflow was red only because of the artifact path mismatch.

---

# JARVIS — active continuation checkpoint (30 Nov 2026)

## Current repository state
- Repo: `kingstonprabu2009-coder/jarvis-ai-ecosystem`, branch `ui-auth-cloud-smoke`.
- Latest pushed code HEAD is `4ae2fa9` (`add public knowledge library and offline brain tools`), following Part 7 base commit `3c75830`; the only subsequent changes should be explicit progress checkpoints.
- Previous proven baseline remains run `46350760356` / commit `a7db8a9`; subsequent branch commits include continuous voice/Tamil text changes and release signer setup.
- Current untracked private/debug directories and `cloud/worker/node_modules` are preserved. Do not stage them or use `git add .`.
- Release signer required: `2c4916a820317c8612198239970d2fc8a7c20eb80d6cdb4bef3f905bda3575cf`. Never create a new keystore.

## Latest CI checkpoint
- Most recent completed run `46379742911`, commit `e32d997`: Android build, unit/backend tests, Worker typecheck and Worker deployment passed. Emulator smoke failed four UI tests due the exact transcript-label mismatch described above; `final-release-proof` was skipped.
- Earlier run `46371831057` proved the 6-test emulator suite and signed APK build, but final release proof failed because the job expected a flattened benchmark path while the uploaded artifact retained a nested directory. The path lookup was corrected in commit `42481db`; run `46375799204` later passed all jobs including the permanent signer proof.
- Run `46382142662`, commit `3c75830`, failed in `:app:compileDebugKotlin`: `EditedMediaItem.Builder.setSpeed` is unavailable in the bundled Media3 1.5.1; the compiler also reported a closing-parenthesis error on that line. Worker typecheck, backend tests and deployment passed; emulator tests and release proof were skipped. The speed ramp now uses the older version-compatible API, and Part 5 adds knowledge/memory tests. CI `46383983439` is verifying the full eight-test suite.
- Termux has no `gradlew` wrapper in this repository, so Android compilation is verified by GitHub Actions. Do not install until the latest commit has a green full workflow and exact APK/signer hashes are published.

## Delivery order and item status
1. **Part 2 — LIVE (priority 1): PARTIAL / NEEDS MORE PROOF.** Existing implementation has no wake-word gate; continuous LISTENING → THINKING → SPEAKING → LISTENING loop; silence/noise gate; 2.2 s endpoint pause; speech is locally recognized and only transcript goes to cloud; TTS is chunked; STOP invalidates session callbacks; keep-screen-on; backgrounding stops session. Unit tests cover 20 simulated turns, low-noise rejection, recoverable error, long text pass-through and STOP in every stage. Emulator smoke covers START/STOP and background stop. Not yet proven: 20 real continuous live turns with inserted pauses, injected forced STT/network failure, actual STOP during each live stage, audio-focus/call resume, microphone foreground-service notification, and history persistence. Physical mic/hearing remains `NEEDS-USER-TEST`.
2. **Part 3 — VOICE: PARTIAL.** sherpa-onnx Tamil ASR 20-run emulator benchmark and Piper Rasa 20-run first-audio benchmark passed; 10 Tamil + 10 English + 10 Tanglish speech WAVs and long-reply WAV generated. Tanglish subtitles remain original; separate speech normalization exists. Needs pronunciation review for mixed English terms, abbreviations and number edge cases; no human hearing test.
3. **Part 4 — DO ANYTHING: UNFINISHED.** Accessibility service and safety gate exist, but broad natural-language action planner, action verification/recovery, volume/brightness/media playback and full settings state not yet implemented or tested. Never control banking/payment/password/OTP screens or expose private content to cloud.
4. **Part 1 — ORB: PARTIAL.** Emulator generated proof screenshots for 5 shapes and 6 states plus frame timing. Drag/zoom/twist/hold/multi-orb interactions and real voice reactivity are not fully implemented/verified.
5. **Part 6 — CHAT: PARTIAL.** Authenticated cloud chat, local history, consent-gated attachments and encrypted local API-key storage exist; PDF extraction, true response streaming and provider key use remain unfinished.
6. **Part 7 — EDITING: PARTIAL / CI PENDING.** Multi-clip timeline, SFX track, trims, speed ramps, HSL, per-product overlays, autosave/undo and 1080p MediaStore export are implemented; CI has not yet compiled the version-compatible speed-ramp correction. Advanced masks/tracking/beat-sync/stabilization/denoise/live preview and external creative-app integrations remain unfinished.
7. **Part 5 — BRAIN: PARTIAL / CI PENDING.** Editable cloud memory, local tasks, public GitHub/Hugging Face metadata and official-doc references, chat source citations and local prompt/correction library are implemented in the current working tree. Autonomous agents and local generative inference remain unimplemented.
8. **Part 8 — CLOUD/EXTRAS: PARTIAL.** Worker and D1 deployed; Neuron budget exists; R2 intentionally disabled; backup, password reset, complete admin/invites, updater, private crash logs, routines, widget and quick tile remain unfinished.

## Next exact steps
1. Run CI for the final-release-proof artifact path correction; if it fails, inspect only the failing step and fix from evidence.
2. When final proof is green, record run URL, commit, release artifact name, APK SHA256 and signer SHA256; require signer exact match above. Only then `adb install -r` (never launch the app).
3. Continue Part 2 LIVE: add testable audio interruption/recovery and history; do not claim physical microphone proof.
4. Continue Part 3 pronunciation fixes from WAV/report evidence; preserve original Tanglish subtitles and the same Piper voice.
5. Then Part 4 accessibility action planner, followed by Parts 1, 6, 7, 5 and 8.

---

# JARVIS Progress
## Current checkpoint
- Independent repository: kingstonprabu2009-coder/jarvis-ai-ecosystem (private, main).
- Package ID: com.kingston.jarvis.
- Source authored: Android Compose app, GLES orb/particle renderer, Media3 export path, local memory/planner, accessibility safety gate, voice model availability checks, Python FastAPI brain, SQLite invite/login/session/memory primitives, tests and GitHub Actions workflow.
- User constraint: NEVER build or test on phone/Termux. Termux used only to edit files and perform git operations. All build/test/APK operations occur in GitHub Actions.
- CI workflow: .github/workflows/ci-android.yml; push to main triggers cloud build/test and signed debug APK artifact.
- Pending: push source to private repository, inspect GitHub Actions logs, fix cloud build failures and rerun. APK signing uses per-run debug key; persistent release signing requires private signing key in GitHub Actions secrets.
- Scope not yet complete: advanced multi-layer video editor, on-device model inference, actual Shruti/Kuyil inference integration, hosted cloud sync/R2, complete account/profile UX, app update installer, final icon/logo asset integration, extensive accessibility workflows.
## Resume
Check GitHub Actions for latest commit, read failed logs, fix source and push again. Never run builds/tests locally.

## Cloud CI execution
- Initial push reached private repository main and triggered workflow run 46235460547.
- Source and logo files are being refined based on GitHub Actions feedback only. No Android/pytest build or test has been run on the phone.
- First cloud Android job passed: Gradle assembleDebug, Android unit tests, apksigner verification and APK artifact upload all succeeded on GitHub Actions run 46235460547.
- First cloud brain job failed during Python test collection because both core.py and core/ package existed; Python imported the empty package. Moved the core service exports into core/__init__.py. Retest in next Actions run.

## Continuation checkpoint — 29 Nov 2026
- Cloud run `46235831998` completed successfully: Python brain tests passed; Android `assembleDebug` and `testDebugUnitTest` passed; APK signature verification passed; APK and test report artifacts uploaded. Run URL: https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46235831998
- The first failed brain-test collection was fixed by exporting the core service from `backend/jarvis/core/__init__.py`; the rerun is green.
- Uploaded user logo now exists at `assets/kingston_logo.png` and `app/src/main/res/drawable-nodpi/kingston_logo.png`; custom vector app icon remains separate.
- Added `STEP0_RESEARCH.md` with current model, free-tier, Tamil STT/TTS, Media3 and GLES/AGSL research and caveats.
- Added owner/admin/user roles, a hard account cap of one owner plus ten invited accounts, scoped memory deletion, admin user listing and invite revocation endpoints.
- Added multi-clip sequential Media3 Composition export with per-segment trim points. Needs cloud CI validation after this checkpoint.
- Still incomplete: full advanced multi-track editor/effects/reference reconstruction; actual llama.cpp integration and GGUF model manager; actual Shruti/Kuyil inference; persistent voice call service and notifications; fully featured 3D volumetric orb/performance profiling; complete account flows and UI; backend deployment/Supabase/R2; phone-control action engine beyond safe text-target tap; auto-update; release-key signing. No claims of completion for these features.
- All compilation/tests continue to run only in GitHub Actions. Termux is used only for source edits and git operations.
- Added an explicit brain orchestrator that composes planner, model router, user-scoped memory, RAG search and self-check. It reports model_unavailable or model_adapter_unavailable rather than pretending to generate model output.
- Expanded Android safety policy coverage and added Android unit tests for bank/payment package blocks, transaction blocks and password-screen detection.
- Orb renderer updated with a translucent shader sphere, three differently tilted rotating rings, 1,800 GPU point particles and drag-to-rotate touch input. This is a more developed visual prototype, but still needs device profiling, gyroscope, voice amplitude, adaptive quality and richer holographic HUD.
- CI for commit cead56c caught a Media3 API mismatch: the multi-asset factory used in current docs is not present in the pinned 1.5.1 artifacts. Updated all Media3 modules to 1.11.1 to match the documented Composition API; awaiting cloud validation.
- Cloud CI showed the sequence factory method is still not exposed by the resolved Media3 artifact in this build. Replaced it with the documented EditedMediaItemSequence.Builder(list).build() API; next run will validate.
- CI for 1.11.1 confirmed it requires compileSdk 36 and AGP 8.9+; avoid that unnecessary toolchain jump. Official Media3 1.5.1 usage confirms the compatible API is EditedMediaItemSequence.Builder().addItems(items).build() and Composition.Builder(listOf(sequence)).build(). Reverted to Media3 1.5.1 and switched to this supported builder flow.
- Accessibility control now reads visible node text without screenshots, taps visible text nodes, scrolls, swipes within normalized screen bounds, types only into a focused non-password editable field, and supports safe Back/Home/open-app calls. It blocks banking/payment packages and any detected password/CVV screen. Simultaneous Volume Up + Volume Down is configured as a disableSelf kill switch. Cloud validation pending.
- Cloud run 46236294944 compiled the multi-clip Media3 timeline and Android app, but one new credential-screen unit test exposed that CVV was checked only in node text, not class names. Updated the guard to check both. Retest pending.
- Added a Colab LoRA training script and original small train/evaluation JSONL for Tamil responses, edit-plan JSON and safe phone action plans. The script reports before/after exact-match and valid-JSON rates and saves a local adapter without uploading it. It has not been executed; free Colab GPU availability is variable.
- Unified the Python safety package and tool-registry safety policy with the Android denylist and transaction-intent guard. Removed an obsolete duplicate module file that Python no longer imports.

## Verified checkpoint — 29 Nov 2026, commit 5f0b23f
- Latest verified GitHub Actions run: https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46236535754 (success).
- Backend: `19 passed in 0.92s`.
- Android: `:app:assembleDebug` and `:app:testDebugUnitTest` completed successfully (`BUILD SUCCESSFUL in 50s`). APK signature verification passed using APK Signature Scheme v2. APK and test-report artifacts uploaded.
- APK artifact ID: `15299619635` (`JARVIS-signed-debug-APK`); test report artifact ID: `15300352245`.
- APK is a CI-signed DEBUG build using the runner's debug signing key, not a persistent release key. Do not use it as a production update channel. A persistent signing key must be supplied through protected GitHub Actions secrets before release builds can support in-place updates.
- Current repository head at checkpoint: `5f0b23f Unify banking safety policy across brain and tool registry`; working tree clean.
- Phone/Termux were not used to build or run tests. All tests and APK creation occurred on GitHub Actions.

## Resume instructions
Type `continue` in ChatGPT. Continue from this file and inspect the latest GitHub Actions run before editing. Do not rerun builds or tests on the phone or in Termux.

## Still not complete
The current APK is a functional prototype, not the full commercial-grade assistant requested. Major remaining work: connect an actual local LLM inference runtime/model; real Tamil STT/TTS and persistent interruptible voice session; advanced multi-track video editing/effects/reference reconstruction and rendered sample benchmark; complete production-grade 3D orb/HUD with gyroscope/voice-reactive particles and FPS profiling; full account/profile/session/reset/email-verification UI; production cloud deployment with Supabase/R2; reliable full phone automation and app workflows; stable release keystore and signed release APK; secure auto-update installer. The Colab LoRA script and dataset are authored but training/evaluation have not been run.

## Cloud-first revision from user's CORE screenshot — 29 Nov 2026
- Read the current repository checkpoint and latest run 46236714811 before edits. That run is green: both Android and backend jobs passed, and APK artifact 15300502086 was uploaded.
- Screenshot review: old UI showed a clipped cyan rectangular glow, flat oval rings, nearly invisible particles, placeholder "NEURAL CORE" text and false local/secure status. Reworked the core layout to use a centered 1:1 square at 62% of available width, removed the placeholder, and replaced false local status with explicit cloud connection/session/model labels and real error states.
- Rebuilt the GLES orb renderer with a small translucent sphere, fresnel/core shading, a wireframe latitude/longitude lattice, five differently tilted/speeded rings, 5,600 GPU point particles, radial filaments, touch drag/pulse, accelerometer parallax, six color/state modes, frame-time/FPS readout and adaptive particle count. Voice-amplitude input hook exists but is not yet connected to microphone/VAD. This visual change is not yet verified on-device; ADB screenshot review remains pending.
- Added CloudBrainClient and a cloud-first Compose UI path. It checks /health, supports invite registration/login, calls /v1/brain/ask, labels the actual model route and displays explicit errors. It does not show a generated answer unless the cloud API returns one. Cloud URL must be configured in Settings after deployment.
- Added optional Qwen3.5-0.8B Q4_0 model download manager. The 563 MB model is downloaded only after tapping Download. Local inference is not integrated; its switch is deliberately disabled and OFF. No model was downloaded to the phone for training.
- Added Cloudflare Worker source for authenticated cloud brain API, D1 user/session/memory/action/knowledge storage, explicit Workers AI inference, safe financial-intent block, RAG ingestion endpoint and per-user R2 project storage. Worker uses @cf/zai-org/glm-4.7-flash; Cloudflare deployment is conditional on GitHub secrets and repository variable CLOUDFLARE_DEPLOY=true.
- Cloud Worker is not yet deployed. A real cloud-generated reply cannot be demonstrated until Cloudflare credentials/secrets are added, Actions deploys the Worker, the Worker URL is entered in app Settings, and the owner registers with the bootstrap invite.
- Added a Cloudflare Worker typecheck CI job and optional deployment job. All APK builds and tests remain GitHub Actions-only. ADB may be used only to install and visually inspect the resulting APK; no local build/test commands.
- Added R2 project list/upload/download/delete API routes. Cloudflare R2 is not yet deployed/connected to the app's media upload flow.
- Added data_pipeline collectors for chunked Hugging Face streaming, GitHub repository metadata, arXiv abstracts, Semantic Scholar abstracts, Pexels/Pixabay public video metadata and Kaggle public dataset metadata. Each source failure is recorded and skipped; clean/deduplicate/quality counts are printed; only RAG/SFT/eval cleaned outputs are uploaded by Colab. No raw/large datasets are committed.
- Added SOURCES.md and Colab notebook training/JARVIS_Cloud_Data_and_LoRA.ipynb. Notebook uses Colab Secrets, pushes private HF dataset jarvis-data and private model jarvis-brain-lora, and reports held-out before/after metrics only if a free GPU is assigned. It is not yet run.
- Current source seed SFT/eval set remains small and hand-authored. It is not enough for production-quality Tamil or editing skills; the notebook's measured pilot metrics must not be described as broad quality.
- Cloudflare Workers AI free quota: 10,000 Neurons/day; Workers Free: 100,000 requests/day, 10 ms CPU and 128 MB; D1 free: 5M rows read/day, 100K rows written/day and 500 MB per free DB; R2 free: 10 GB-month, 1M Class A, 10M Class B and free egress. HF Inference Providers currently lists no included Free user credits. Colab GPU is not guaranteed and free runtime maximum is 12 hours. Sources recorded in STEP0_RESEARCH.md and SOURCES.md.
- Still unfinished: Cloudflare deployment and real cloud response; full model routing and cloud LoRA adapter compatibility/serving; RAG pipeline ingestion at scale and embedding-based retrieval; local llama.cpp inference; real Tamil STT/TTS and live voice; mic amplitude/VAD connection; full multi-track editor/effects/reference matching and rendered sample benchmark; full account verification/reset/delete/session management; full R2 project sync from Android; Supabase integration (D1 selected for current cloud prototype); phone automation workflows and kill-switch testing; stable release keystore and auto-update; ADB visual comparison/screenshots and actual FPS numbers; LoRA training and measured before/after scores.
- User's updated source policy supersedes the earlier DATA_SOURCES.md license log. Replaced it with SOURCES.md containing only source names and links; no dataset license tracking is maintained in that file.
- R2 is now bound to the Cloudflare Worker and has authenticated per-user object list/PUT/GET/DELETE routes. The deploy script creates the jarvis-projects bucket if absent. Android project upload UI integration remains unfinished.
- The Colab notebook can optionally ingest cleaned RAG documents into the deployed Worker using JARVIS_CLOUD_BRAIN_URL and JARVIS_INGEST_TOKEN. These are Colab Secrets, not notebook literals.
- CI run 46238426827 built and signed the Android APK successfully, but the expanded brain test collection found a literal backslash-n before collect_kaggle in data_pipeline/pipeline.py. Fixed it. The Cloud Worker npm install also reported ETARGET for a guessed @cloudflare/workers-types version; switched to the current published package tag rather than pinning an unpublished date version. Retest pending.
- Cloud Worker typecheck on run 46238570564 caught a strict WebCrypto buffer type mismatch in random token encoding (Uint8Array passed to an ArrayBuffer helper). Converted the exact byte view to its bounded ArrayBuffer slice. Backend and pipeline tests passed in this run; Android build/signature/artifact steps also passed. Worker typecheck retest pending.

## Latest verified cloud CI checkpoint — 29 Nov 2026
- Commit: fa0a632e1e71de61a4ee7d3a846db401f2d182a3 (Fix WebCrypto token buffer type for Cloud Worker).
- GitHub Actions run 46238700769 completed with conclusion success: https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46238700769
- brain-tests: PASS, 22 passed in 1.42s (backend tests + data pipeline tests).
- cloud-worker-check: PASS, npm install --no-audit --no-fund and npm run typecheck completed successfully.
- android-build: PASS, gradle --no-daemon :app:assembleDebug :app:testDebugUnitTest; APK signature verification passed; signed debug APK artifact uploaded.
- APK artifact: JARVIS-signed-debug-APK, artifact ID 15301655239, 11,169,504 bytes, SHA-256 of artifact ZIP 06ce27f2976c95f251360ad2dd614bc9ac9a843bfd7bce97319f293be12cf7a3, expires 2027-02-27. Artifact URL: https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46238700769/artifacts/15301655239
- Test report artifact: ID 15301330966, URL https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46238700769/artifacts/15301330966
- deploy-cloud-brain: SKIPPED because repository variable CLOUDFLARE_DEPLOY is not set to true; gh secret list returned no configured repository secrets. No Cloudflare deployment, live brain endpoint, or live model reply exists yet.
- The APK is a signed DEBUG build, not a production release-signed APK. The debug signature verifies, but a stable owner-controlled release keystore and release signing workflow are unfinished.
- No ADB install or screenshot capture was performed in this checkpoint. No device-side build or tests were run. This leaves the requested orb screenshot/FPS visual verification unfinished.
- No Colab notebook run or model training was performed. The notebook's mandatory Colab Secrets are GITHUB_TOKEN and HF_TOKEN. Optional collection credentials: KAGGLE_USERNAME, KAGGLE_KEY, PEXELS_API_KEY, PIXABAY_API_KEY. After Worker deployment, set JARVIS_CLOUD_BRAIN_URL and JARVIS_INGEST_TOKEN in Colab Secrets to enable cloud RAG ingestion. Never paste token values into chat or commit them.
- To enable the existing Cloudflare deploy job, set GitHub repository variable CLOUDFLARE_DEPLOY=true and add GitHub Actions repository secrets CLOUDFLARE_API_TOKEN, CLOUDFLARE_ACCOUNT_ID, JARVIS_BOOTSTRAP_INVITE, JARVIS_INGEST_TOKEN. Use a scoped Cloudflare API token with Workers Scripts edit, Workers AI access, D1 edit, R2 storage edit and account read permissions. These are setup requirements, not evidence that deployment has succeeded.
- Remaining unfinished work: cloud deployment/live reply; production release signing/auto-update; full LoRA training and measured before/after evaluation; large-scale dataset collection/quality metrics; embedding RAG and model adapter serving; full video editor and reference recreation; local llama.cpp runtime; Tamil STT/TTS/live voice; mic amplitude/VAD integration; full auth lifecycle/admin/invites; Android R2 project sync; accessibility phone control/kill switch; ADB visual review and measured frame times; 10-user isolation/role coverage beyond the currently passing 22 tests.

## Follow-up documentation-only CI — 29 Nov 2026
- Commit 4be3143cac57175aefb4e08d692f5b24213c7d0d updated this checkpoint and README.
- Run 46238966228 completed SUCCESS: brain-tests passed (same 22-test suite), cloud-worker-check typecheck passed, Android assembleDebug + testDebugUnitTest passed, APK signature/hash verification passed, both artifacts uploaded. Deployment remains SKIPPED because CLOUDFLARE_DEPLOY=true and the four Cloudflare secrets have not been configured.
- Current artifact: JARVIS-signed-debug-APK ID 15301535514 (11,169,505 bytes; artifact ZIP SHA-256 0c4530ae5b1191ae3163e5cf8967d83210537cb1b27035b22d8ff2df336babb6), URL https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46238966228/artifacts/15301535514
- Current run: https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46238966228


## Cloud deployment attempt and permission checkpoint — 29 Nov 2026
- User confirmed the four GitHub Actions secret names and CLOUDFLARE_DEPLOY=true. Verified in repository metadata: all four secret names exist; the variable was initially absent from the repo Variables list. Set CLOUDFLARE_DEPLOY=true through GitHub CLI (value is non-secret).
- Latest run before deployment change: 46239142048 success for brain-tests, cloud-worker-check and Android build; deploy job skipped because the variable was not present at that time.
- New deployment attempt: run 46242006902, commit d75c2d9f898372ad981013177b24438accdf55fa. brain-tests passed; cloud-worker-check passed; Android build, unit tests, APK signature verification and artifact upload passed. deploy-cloud-brain failed before any resource creation at the first D1 API list call with Cloudflare Authentication error code 10000 for the D1 database endpoint. No secrets were printed. This proves the current API token lacks D1 endpoint authorization or is scoped to the wrong Cloudflare account. The deploy did not get far enough to create D1, R2 or Worker resources.
- New isolated resource names are configured to avoid touching the deleted jarvis-cloud-api Worker or unrelated resources: Worker jarvis-cloud-brain-v2-20261129, D1 jarvis-brain-v2-20261129, R2 bucket jarvis-projects-v2-20261129. The script only lists resources and creates/updates these exact names; it does not delete other resources.
- Cloudflare docs confirm D1 Edit is required for D1 write operations; Workers R2 Storage Edit is required for listing/creating the dedicated R2 bucket; and a new Worker requires Admin at the Workers product scope (not account-wide Admin). Workers Scripts Edit is also required for deploy/secret operations; add Account Settings Read for Wrangler account metadata if requested by the next error. Sources: https://developers.cloudflare.com/fundamentals/api/reference/permissions/ and https://developers.cloudflare.com/workers/authorization/.
- Required user action before retry: edit the Cloudflare API token currently stored as GitHub secret CLOUDFLARE_API_TOKEN; select Account > D1 > Edit; Account > Workers R2 Storage > Edit; Account > Workers Scripts > Edit; Account > Account Settings > Read; and Workers product scope > Admin so CI can create this new Worker. Replace the value of the existing GitHub secret with the updated token. Never paste the token into chat.
- Added an authenticated /internal/smoke-test route guarded by the existing ingest secret. Once deployed, CI deploy script calls /health and then this route to obtain one real Workers AI model response without consuming the one-time owner bootstrap invite. It returns only the model answer and route; no credentials. Deployment script prints the resulting JARVIS_CLOUD_BRAIN_URL only after Wrangler reports the workers.dev URL.
- Updated deployment to remove the unsupported migrations_dir top-level setting and pass --directory migrations to the D1 migration command.
- Workers AI model remains @cf/zai-org/glm-4.7-flash, which Cloudflare documents as multilingual and free-plan eligible; free allocation is 10,000 Neurons/day, resets 00:00 UTC. Sources: https://developers.cloudflare.com/workers-ai/models/glm-4.7-flash/ and https://developers.cloudflare.com/workers-ai/platform/pricing/.
- No Cloudflare resource has yet been created or deployed. No live URL or real model reply exists yet. Re-run deployment after the user replaces the token with the permissions above.


## User's 29 Nov cloud-first deployment and UI/voice requirements — status
- Part A — Cloud deployment first: attempted in Actions run 46242006902. Backend tests, Worker typecheck and Android build/signature/artifacts passed. Deployment failed before creating resources due Cloudflare API error 10000 at D1 list. Waiting on corrected token permission and replacement of the existing CLOUDFLARE_API_TOKEN GitHub Secret. Deployment script now uses only new named resources and includes real health + model-inference smoke tests. No URL/reply can be reported before a successful deployment.
- Part B — Orb geometry: existing renderer is 5,600 GPU particles, sphere, lattice, five rings and filaments; current user screenshot still shows orb too small at roughly 25% of screen width, and particles not sufficiently visible. Planned target is 60% width, no rectangular panel, bright layered shells and surface filaments. Device visual verification is still unfinished.
- Part C — Orb animation: renderer currently has idle/listening/thinking/speaking/working/error modes, but voice amplitude is not wired into microphone/VAD; speaking burst/trails/shockwave, listening inward flow, working task-panel streams, eased transitions and per-state frame-time verification remain unfinished.
- Part D — Authentication: added a dedicated initial LOGIN tab for signed-out users instead of exposing the sign-in form only inside Settings. Signed-out status is now explicit and does not become RECONNECTING / ERROR merely because no token exists. Invite registration and login call real Worker endpoints. Forgot/reset password, email verification, profile editing/photo, active-session listing/revocation, delete account, export data and polished owner admin UI remain unfinished.
- Part E — Voice/chat tasks: current chat sends authenticated cloud requests; task planner/action log primitives exist. Live voice capture, transcript with You/JARVIS partial lines, common task planner, voice/chat source tags, cancel/retry and independent histories remain unfinished.
- Part F — Memory: per-user D1 memory and knowledge retrieval exist; user-scoped GET/POST/DELETE endpoints exist. Automatic extraction from every task, edit/pin/search/pause/export UI and robust sensitive-data redaction remain unfinished. Passwords, tokens, keys and financial data must never be persisted as memories.
- Part G — Settings: endpoint, account, optional local model download/delete and safety status are present. Full settings taxonomy, encrypted API option storage, voice selection, notifications, permission manager, privacy, battery saver, animation controls, update controls and full model/voice identity display remain unfinished.
- ADB state: wireless ADB device localhost:5555 is connected; installed package com.kingston.jarvis reports version 1.0.0, versionCode 1, targetSdk 35. No new APK has been installed during this continuation. ADB must be used only for installing the GitHub Actions artifact and capturing the app screen/recording; no personal messages, contacts, photos or files may be accessed. Do not open banking/payment apps.
- The dedicated LOGIN screen source edit and explicit signed-out state are in the local commit being prepared; it has not been built by Actions or visually verified on-device yet. No build/test was run in Termux.
- Required verification after permission correction: successful Actions deploy, capture workers.dev URL, health response, actual authenticated model smoke-test response; then build APK on Actions, install that exact artifact with ADB, capture login screen, all orb states and voice recording, and record frame-time values. Never label a state or feature complete without captured evidence.


### Cloudflare permission update — retry notes
- User confirmed the existing CLOUDFLARE_API_TOKEN was edited in place; Workers product Admin, D1 Edit and R2 Edit were added, and the GitHub Secret remains unchanged.
- Actions run 46242763510 advanced past the prior Authentication error [code: 10000] but failed because Wrangler v4 rejected the deploy script's unsupported --json option (exact error: Unknown argument: json). This was a CLI compatibility error, not a missing permission.
- Reworked provisioning to use Wrangler's human-readable D1/R2 list/create commands and removed the invalid migrations_dir config field. The commands target only jarvis-brain-v2-20261129, jarvis-projects-v2-20261129 and jarvis-cloud-brain-v2-20261129.
- Next action: commit/push and trigger Actions with deploy_cloud=true. If Cloudflare rejects a call, preserve the exact API error code/message to identify the remaining permission.


### R2 activation finding and cloud-brain fallback
- Actions run 46243092261: backend tests and Worker typecheck passed; the D1 list/create stage succeeded; deployment then failed at the R2 bucket list with exact Cloudflare error: `Please enable R2 through the Cloudflare Dashboard. [code: 10042]`.
- This is an account entitlement/subscription activation issue, not a token permission issue. Cloudflare docs classify 10042 as NotEntitled and say an R2 subscription is required. Dashboard path: Storage & databases > R2 > Overview > complete the R2 subscription checkout. Cloudflare documents included free monthly usage, with usage billed monthly.
- To avoid blocking the rest of the brain deployment, R2 project-storage binding has been made optional for this first cloud rollout. The Worker returns a clear 503 for project-storage routes until R2 is activated. No other Cloudflare resources are modified. Re-enable the dedicated R2 bucket binding only after the user activates R2.


### Cloud Worker published; health verification follow-up
- Actions run 46243242611: brain tests, Worker typecheck and Android signed APK build all passed. Cloudflare D1 database jarvis-brain-v2-20261129 was found/created, migration 0001_initial.sql applied successfully, both Worker secrets were uploaded successfully, and Worker jarvis-cloud-brain-v2-20261129 was published at https://jarvis-cloud-brain-v2-20261129.kingstonprabu2009.workers.dev (version 98e5cfa2-b5f4-4204-a1df-99ec8d16790f).
- The post-deploy health request returned HTTP 404 immediately after publishing (curl exit 22). This is not a token permission error. Health endpoint now also supports GET /, and deployment smoke checks wait for propagation and retry transient edge errors.
- R2 remains unavailable until its account subscription activation; project storage endpoints return an explicit 503 in the interim.


### Cloud model inference diagnostic
- Actions run 46243416109: deployment succeeded and GET /health returned HTTP 200 with provider Cloudflare Workers AI and model @cf/zai-org/glm-4.7-flash. The authenticated /internal/smoke-test then returned HTTP 503 after the Worker caught an inference exception. This is not a Cloudflare token-permission failure; the Worker is deployed and health is healthy, but model inference has not been proven.
- Added a bounded, redacted upstream error field to the smoke-test response and changed the CI smoke step to print the real JSON response and HTTP status before failing. No bearer token or secret is included in the output.
- Cloudflare's current model documentation lists GLM-4.7-Flash as a supported hosted multilingual reasoning/function-calling model. The Workers AI Free plan allocation is 10,000 Neurons/day; exceeding that allowance causes requests to fail. See official Cloudflare model and pricing docs.


### User directive: R2 permanently optional / off by default
- User will not add a Cloudflare payment method. Keep R2 disabled. No R2 bucket is created and no existing Cloudflare resource is modified. `JARVIS_R2_ENABLED=false` is now explicit in Worker vars; project endpoints return 503 while disabled and require both an explicit true flag and a binding to enable.
- Actions run 46243595897: Cloud Worker and D1 deployment succeeded, migrations already applied, secrets were uploaded from GitHub Secrets, and health returned HTTP 200. The final model smoke test returned HTTP 503 with upstream diagnostic `empty_model_response`. This is a model output/decoding issue, not an R2 or Cloudflare permission issue.
- Changed model call to use a larger output budget and low reasoning effort, and expanded response decoding to support string and text-array content. Empty responses now report only output field names and finish reason (not prompts, credentials, or raw response content).
- Supabase Storage candidate researched: Free plan currently lists 1 GB storage, 5 GB cached egress, 5 GB egress, 50 MB max upload size, 50,000 MAU, and two active projects; free projects pause after one week inactivity. Free tier is $0. Whether a payment card is required during signup is not explicitly guaranteed by the cited pricing docs; do not claim card-free until verified at signup.


### GLM response diagnostic from Actions run 46243773202
- Worker published successfully with D1 and `JARVIS_R2_ENABLED=false`; GET /health returned HTTP 200. Model call returned an OpenAI-compatible response envelope with `id, object, created, model, choices, usage`, but `choices[0].message.content` was empty. No model reply has been claimed.
- Cloudflare's own provider examples document `chat_template_kwargs: { enable_thinking: false }` and `reasoning_effort: null` as explicit thinking-disable controls. Applied both to avoid the reasoning channel consuming the smoke-test output budget. Next CI run will expose finish_reason/usage/content length only if output remains empty.


### Source/progress file-link correction
- Actions run 46243919513 exposed a typecheck failure after a working-tree hard link caused appending progress notes to also append Markdown into `cloud/worker/src/index.ts`. Exact CI error began `src/index.ts(152,180): error TS1434` and cascaded through lines 155-157.
- Restored the Worker source from the prior Git commit and atomically replaced the two paths to separate them. Reapplied the thinking-disable change to the TypeScript source only. The next Actions run will validate the correction; no local builds or tests were run.


### Cloud brain deployment verified — Actions run 46244050837
- Final GitHub Actions conclusion: SUCCESS. Run URL: https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46244050837
- Jobs passed: `brain-tests` (pytest), `cloud-worker-check` (TypeScript typecheck), `deploy-cloud-brain` (D1 migration/deploy/health/model smoke test), and `android-build` (Gradle build + unit tests + APK signature verification + artifact uploads).
- Worker: `jarvis-cloud-brain-v2-20261129`; URL: https://jarvis-cloud-brain-v2-20261129.kingstonprabu2009.workers.dev; deployed version `bef6e9cd-0b5d-4d5d-aedd-af1ef39edb13`.
- D1: `jarvis-brain-v2-20261129`; migrations already applied successfully. Worker bindings include D1 and Workers AI. R2 feature flag is explicitly `JARVIS_R2_ENABLED=false`; no R2 bucket was created and no old Cloudflare resource was changed.
- Real Workers AI smoke test returned HTTP 200: `{"status":"ok","answer":"JARVIS cloud brain online.","route":{"provider":"Cloudflare Workers AI","model":"@cf/zai-org/glm-4.7-flash"},"self_check":{"success":true,"check":"non-empty model response"}}`.
- The previous source typecheck failure was caused by hard-linked `PROGRESS.md` and `cloud/worker/src/index.ts`; the two files have been atomically separated. Future progress edits must preserve distinct files/inodes.

### No-card project/video storage candidate
- Recommended for later integration: Filebase S3-compatible storage. Official signup docs state no credit card required; free tier: 5 GB storage, 5 GB monthly bandwidth, 1 bucket, 1 access-key pair, all API endpoints. Official pricing docs also list 1 million Class A and 10 million Class B operations monthly; free tier becomes read-only if storage/bandwidth is exceeded.
- Official docs: https://filebase.com/docs/get-started/sign-up and https://filebase.com/docs/account/pricing
- Supabase Free is an alternative for app metadata, not ideal for raw video: 1 GB file storage, 5 GB egress + 5 GB cached egress, 50 MB max upload size, 50,000 MAU, two active projects, projects pause after one week inactivity. Signup card requirement was not confirmed in its pricing docs, so Filebase is the better documented no-card candidate.
- Supabase docs: https://supabase.com/pricing and https://supabase.com/docs/guides/storage/uploads/file-limits
- Storage provider has not been connected yet; mark integration UNFINISHED until the user creates the account and supplies credentials through GitHub Secrets (never chat).
## Continuation checkpoint — Actions run 46245920596
- Latest run: https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46245920596 — SUCCESS.
- Exact CI results: backend + pipeline tests: 22 passed in 1.37s; Cloud Worker npm install and TypeScript typecheck passed; Android Gradle build: BUILD SUCCESSFUL in 43s; APK Signature Scheme v2 verification true; APK and test-report artifacts uploaded.
- Cloud deploy succeeded using only dedicated Worker jarvis-cloud-brain-v2-20261129 and D1 jarvis-brain-v2-20261129. R2 remains explicitly disabled; no R2 resource created. Live URL: https://jarvis-cloud-brain-v2-20261129.kingstonprabu2009.workers.dev
- Health returned HTTP 200 with provider cloudflare_workers_ai and model @cf/zai-org/glm-4.7-flash. Authenticated model smoke test returned HTTP 200 and real answer JARVIS cloud brain online. with self_check.success=true.
- Live quality probes (all HTTP 200; measured end-to-end from Actions):
  - Tamil via GLM-4.7-Flash: worker 8,480 ms; total 8.848 s. Reply: நான் உங்கள் கேள்விகளுக்கு விரைவாக பதிலளிக்கிறேன், குறியீட்டை எளிதாக விளக்குகிறேன், மேலும் உங்களுக்கு தேவையான தகவல்களை வழங்குகிறேன்.
  - Tanglish via GLM-4.7-Flash: worker 18,848 ms; total 19.367 s. Reply began Naan ungalukku questions-ku answer solla, coding explain panna, video edit plan create panna... then expanded into a repetitive list. Quality poor; do not route Tanglish to GLM by default.
  - Tamil via @cf/aisingapore/gemma-sea-lion-v4-27b-it: worker 1,044 ms; total 1.413 s. Reply: வணக்கம்! நான் உங்களுக்குத் தேவையான தகவல்களைத் தேடித் தரவும், கேள்விகளுக்குப் பதில் சொல்லவும் முடியும். மேலும், உங்களுடைய வேலைகளைச் சுலபமாக்கப் பலவிதமான ஆலோசனைகளையும் வழங்க முடியும்.
  - Tanglish via @cf/google/gemma-4-26b-a4b-it: worker 1,435 ms; total 1.957 s. Reply: Vanakkam! Ungalukku questions-ku answer solla, coding help panna, illa vera edhavadhu planning panna naan help pannuven. Neenga edhu kettaalum naan ungalukku accurate-ah badhil solluven. Best measured Tanglish result; route Tanglish to Gemma 4.
  - Tanglish via SEA-LION: worker 1,262 ms; total 1.769 s. Reply: Vanakkam! Naan ungalukku questions-ku answer panna, oru story solla help pannuren. Plus, ungalukku idea-s generate panna, content create panna mattum help panna ready-a irukken!
  - Edit-plan JSON via Gemma 4: worker 5,034 ms; total 5.396 s. Parseable JSON with 3 clips [0-5, 5-10, 10-15], middle smooth_zoom, final fade_out [13-15], opening REEL title [0-1], validation.valid=true.
  - Edit-plan JSON via GLM-4.7-Flash: worker 12,557 ms; total 12.922 s. Parseable JSON but incorrectly returned four clip intervals and fade [11-15]. Prefer Gemma 4; strict semantic validation still needed.
- Router changes: Tamil/Tanglish specialist route SEA-LION; Tanglish route Gemma 4; edit-plan route Gemma 4. Included in successful run.
- APK artifact JARVIS-signed-debug-APK, ID 15303084667, size 11,178,311 bytes. URL: https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46245920596/artifacts/15303084667 . Test report artifact ID 15304240076.
- Downloaded exact Actions APK and installed over ADB on localhost:5555. pm path confirmed com.kingston.jarvis; dumpsys showed MainActivity resumed. Captured verification/screens/jarvis-core.png (160,934 bytes). Screenshot not yet visually reviewed against all orb criteria. No banking/payment app opened; no personal messages/photos/contacts/files read.
- APK remains CI-signed DEBUG using ephemeral runner key, not production release signing. Stable release signing and secure in-place updates unfinished.
- Still unfinished: visual screenshot review and all orb states/voice amplitude/frame-time measurements; real STT/TTS and interruptible live voice; complete multi-track editor/effects/reference reconstruction; full account lifecycle/admin UI; automatic memory extraction/controls; scaled RAG and adapter serving; llama.cpp local inference; accessibility workflows/kill switch tests; optional media storage; LoRA Colab training and evaluation; release signing/auto-update. Do not mark these complete.

## Continuation checkpoint — Android HTTP/chat separation, 29 Nov 2026
- Root cause of app chat exception confirmed directly in `app/src/main/java/com/kingston/jarvis/brain/CloudBrainClient.kt`: `request()` opened `c.outputStream` and wrote the body before setting `Authorization`. Opening outputStream implicitly connects `HttpURLConnection`; subsequent `setRequestProperty` throws `Cannot set request property after connection is made`. This was app-side request ordering, not a Cloudflare/Worker failure.
- Fixed request ordering: configure request method/timeouts/cache, Accept, Content-Type, and Authorization before any I/O; set fixed content length before opening outputStream; then write body and read response. No token/password values are logged.
- Split app navigation into CORE, LIVE, CHAT, EDIT, VOICE, MEMORY, TASKS, SETTINGS. CHAT now has its own scrollable bubble conversation and local history (last 100 pairs) and uses the same authenticated `/v1/brain/ask` endpoint. The cloud Worker already auto-saves eligible user/assistant interactions to per-user D1 memory; sensitive prompts are excluded by Worker-side filtering. CHAT updates TASKS with source=Chat, request, progress state, and the actual plan returned by the Worker. CORE retains orb and routes to LIVE/CHAT.
- LIVE is a distinct screen with You/JARVIS transcript placeholders and explicitly reports that microphone streaming, Tamil STT/TTS, interruption, and spoken replies are not connected. It does not fabricate transcripts or audio. Live voice is UNFINISHED.
- Orb particles were moved to radial shells outside the sphere (radius 1.04–1.46), and particle halo/point brightness increased. Existing renderer still uses up to 5,600 particles, 5 rings, wireframe/filaments, sensor tilt, touch drag, and state color changes. Actual on-device visual verification, state-specific frame-time measurements, and voice-amplitude reactivity remain UNFINISHED.
- Commit `6f8eabb`: HTTP header ordering fix, CHAT/LIVE separation, independent local chat history, TASKS source/progress/plan display, outer particle shells. Actions run 46249891731 SUCCESS; artifacts uploaded. Commit `3683844`: consume actual cloud planner `plan.steps` in TASKS. Actions run 46250226395 SUCCESS. Backend tests, Worker typecheck, Android Gradle build/unit tests, APK v2 signature verification and artifacts all passed. Final APK artifact ID 15304949724; URL https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46250226395/artifacts/15304949724. Green run URL https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46250226395.
- Existing physical-device package `com.kingston.jarvis` was deliberately NOT uninstalled or cleared. Attempting `adb install -r` for artifact from run 46249891731 failed with `INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package com.kingston.jarvis signatures do not match previously installed version`. The CI debug APK is signed with an ephemeral runner debug key, so each run may have a different cert. Existing app data/session was preserved. Do not uninstall/clear the user's app to force install. A stable persistent signing key is not configured; do not create/store a signing secret without explicit user authorization.
- Because the new APK could not safely update the existing install, the new build has NOT been installed or exercised via UIAutomator/ADB. No real AI reply in the updated Android app has been captured; no screenshots or screen recording of the new build are available yet. The existing installed app was left intact. Cloud `/health` was checked and returned HTTP 200; this does not substitute for an authenticated real AI chat test.
- No banking/payment apps were opened. No user contacts, messages, photos, personal files, app-private preferences, tokens, or passwords were read.
- Remaining UNFINISHED: real authenticated AI reply via the updated app and ADB screenshots/screen recording; install/update path needs stable signing without compromising existing app data; Live microphone/STT/TTS/interrupt; separate Live history and source-tagged Live tasks; auto-learning/preference extraction and memory management UI; full settings sections (voice/language/model/notifications/permissions/theme/animation/battery/sounds/privacy/export/delete/API options); orb per-state animation/frame metrics and device visual check; full editor/style library; local model inference; stable production signing and auto-update.

## 2026-11-29 continuation checkpoint — settings, public Tamil RAG, cloud evaluation

- Commit `c206340`: added top-bar Settings gear and a full settings screen covering Account, Voice, Language, Model, Memory, Notifications, Permissions, Theme, Animation, Battery saver, Sounds/Haptics, Auto-update, Privacy, About and masked API Options. Several controls are explicitly preference-only until their underlying integrations are implemented.
- Commits `86a34ed` and `d09e251`: added explicit Android TTS settings handoff; Kuyil is never silently replaced. The Android TTS action is `android.settings.TTS_SETTINGS`.
- Commit `21c5db9`: corpus ingestion is now an explicit one-time workflow input (default false) to prevent duplicate ingestion and repeated Neuron use.
- Commit `c206340`: added GitHub Actions public corpus collector and cloud quality probes. `SOURCES.md` records source URLs and licenses. No model-generated training data was used; obvious email, phone, URL and social-handle patterns are filtered.
- Successful data run `46251343509`: scanned 5,433 Mozhi Tamil rows and 12,561 Tanglish rows; accepted 5,000 and 12,000 sentences; produced 1,058 RAG chunks plus 20 raw language-example documents; ingestion and 3 cloud probes succeeded. `model_generated_data=0`.
- Cloud quality results: Tamil script HTTP 200, 1,833 ms end-to-end / 1,510 ms Worker model time; Tanglish HTTP 200, 5,660 / 5,499 ms; edit-plan JSON HTTP 200, 3,771 / 3,604 ms. All 3 format checks passed. Existing upstream quota/429 handling remains intact.
- Latest successful Android CI run after the TTS settings fix: `46251706716`; APK artifact `JARVIS-signed-debug-APK`. APK SHA-256: `47bbeafab7c6a60866162dcb25cec9eb7d92d90d57d9efe43673f74cabfbf0a4`. Signer is the ephemeral Android Debug certificate (SHA-256 `e7a25a8238eb39196c4b852465c6ce1df11517170aaaf425a2d516e46db149a5`), not a permanent release signer.
- Permanent signing remains blocked: attempts to write the generated JKS/passwords with `gh secret set` were blocked by the execution safety gate. The temporary JKS and password files were immediately deleted. No signing secret was created. Do not uninstall the installed app until a permanent signer is configured; the existing app/session is preserved.
- ADB install, updated-app chat reply, screenshots and recording remain unverified because the new debug APK signer cannot update the currently installed package. No real email, bootstrap invite or user credentials were used.
- Device TTS inventory: Google TTS package is installed; Tamil voice availability was not confirmed. Kuyil male/female models are not integrated or installed in JARVIS and remain Unavailable. Shruti Tamil runtime is not integrated; real microphone STT test remains unfinished. No Google/alternate voice substitution occurred.
- Remaining: permanent release keystore + release CI signing; install signed APK and re-login; real ADB chat screenshot/recording; Shruti Android integration and real mic test; Kuyil runtime/voice availability and speech tests; wire Settings controls to actual app features; verify orb animation/performance and full Settings UI on-device.


## Part 5 / Part 7 CI repair checkpoint — 30 Nov 2026
- Rechecked branch state before continuing: `ui-auth-cloud-smoke`, HEAD `8b64bf5`; latest completed workflow was `46383983439` for `4ae2fa9`.
- Run `46383983439`: backend tests, Worker typecheck/deploy and Tanglish RAG cleanup passed. Android compile failed in `MainActivity.kt` around the cloud-memory SAVE EDIT / DELETE button lambdas (missing Compose content argument and cascading parser errors). Emulator and release-proof jobs were skipped.
- Rewrote both button handlers into explicit multiline Compose lambdas to remove the ambiguous brace nesting. This is a compile repair only; no app launch, phone UI interaction, APK install or new keystore operation was performed.
- Preserved the existing uncommitted `cloud/worker/src/index.ts` knowledge-search allowlist changes and all private/debug/untracked artifact directories; they are not included in this repair commit.
- Next: push the targeted `MainActivity.kt` + `PROGRESS.md` fix, inspect the resulting CI run, and address any newly exposed failure without repeating already-green jobs unnecessarily.

## Part 5 — public knowledge search safety filter checkpoint — 30 Nov 2026
- Tightened public GitHub/Hugging Face knowledge discovery to software-development and JARVIS-relevant topics only; unrelated or safety-blocked query strings are rejected before external requests.
- Hugging Face results are now additionally restricted to an explicit supported ML/software pipeline allowlist (speech, text, vision and feature extraction). Existing SPDX allowlist, HTTPS host restrictions and blocked-topic checks remain in force.
- No private repository/model access, model-weight downloads, commercial AI output collection, or paid API tier was introduced.
- Worker TypeScript typecheck passed locally against the existing installed dependencies before committing this policy-only change. The Android repair CI run `46388368826` is concurrently validating the memory UI compile fix.


## Part 7 — per-clip camera motion presets checkpoint — 30 Nov 2026
- Added deterministic per-clip slow zoom-in, slow zoom-out, pan-left and pan-right keyframes, applied with Media3 `MatrixTransformation` during export. Presets cycle from each clip's editor control and are persisted in the local edit-project autosave.
- Added unit coverage for start/end interpolation, pan midpoint and unknown-preset fallback; emulator project persistence fixture now includes a non-default preset. CI verification is pending.
- Official Media3 Composition documentation explicitly lists crossfading video/audio tracks as unsupported for Compositions. Crossfade transitions therefore remain UNFINISHED rather than being represented by a misleading toggle: https://developer.android.com/media/media3/transformer/composition
- CI runs `46388368826` (memory Compose repair) and `46388849998` (plus knowledge-search policy) are running independently; this camera-motion commit requires its own CI run.


## Part 8 — initial cloud security audit hardening checkpoint — 30 Nov 2026
- Static scan of tracked source found no literal API-key/password/token patterns or private-key headers. Android manifest confirms `allowBackup=false`, `usesCleartextTraffic=false`, and the AccessibilityService is not exported. No app launch, screen access, private user files or credentials were inspected.
- Audit found permissive wildcard CORS fallback. Replaced it with exact-origin matching against optional `JARVIS_ALLOWED_ORIGIN`; unmatched browser preflights receive 403, and native Android requests (no Origin header) continue without CORS headers.
- Audit also found an owner-email literal in the tracked Worker config and a source fallback. Removed the tracked value and fallback; owner bootstrap now requires an explicitly configured `JARVIS_OWNER_EMAIL` and otherwise stays disabled. Existing owner sessions are role-based and are not changed by this edit. The email value is intentionally not reproduced in this report.
- Worker TypeScript typecheck and full CI deployment/emulator verification are pending. This is an initial audit pass, not a claim that the complete security audit is finished.


## Part 7 camera-motion compile repair — 30 Nov 2026
- CI run `46389392460` exposed two compile issues in the new per-clip motion UI: `MainActivity` lacked the `ClipMotionPlanner` import, and the display-only character replacement expression caused a Kotlin overload/type mismatch. Added the explicit import and display the stable preset identifier directly.
- Backend tests, Worker typecheck/deployment and Tanglish cleanup passed in `46389392460`; Android compilation failed before emulator/release proof. The fix is committed separately and requires a new full CI run.


## Part 8 — auth rate limiting and security regression tests — 30 Nov 2026
- Added D1-backed per-source-IP-hash auth throttling: login is capped at 10 attempts per 15-minute window; registration at 5 per hour. The Worker stores only a keyed SHA-256 hash derived with the existing Worker secret, never the raw client IP. Expired windows are pruned during requests and rate-limited responses include `Retry-After`.
- Added migration `0005_auth_rate_limits.sql` and static security regression checks for exact-origin CORS, no hardcoded owner-email fallback, auth throttling and preservation of the existing safety gate. CI brain-tests now runs these checks.
- This is an initial security-hardening slice; comprehensive penetration testing, abuse simulation and full role/tenant isolation review remain UNFINISHED.

## Part 4 — device action safety enforcement — 30 Nov 2026
- Commit `799722d` adds a shared pre-execution check over parsed device-action targets. Protected financial/restricted targets are blocked before app launch, media search or screen taps; sensitive actions return a confirmation-required response. STOP remains immediate.
- Existing `SafetyPolicyTest` already covers blocked app packages, restricted intent strings, financial actions and password/OTP screen detection; no new category names or search instructions were added.
- The first commit contains the executor guard only; no test-file changes were made because the existing safety tests already cover the policy predicates. Full Android CI verification is pending.

## English speech and multilingual routing — 30 Nov 2026
- Research selected KittenTTS Nano 0.8 int8 for English male speech: Apache-2.0 model, 15M parameters, 24.4 MB ONNX weights. Official sherpa-onnx Android model export archive SHA-256 is pinned in CI; weights are downloaded by CI only, not committed to Git. Speaker ID 0 (`expr-voice-2-m`) is selected.
- Piper Lessac is excluded because the associated Blizzard 2013 dataset agreement is research-only and excludes commercial speech-technology use. Piper Ryan is excluded because its model card cites CC-BY-NC-SA 4.0 data.
- Added `KittenEnglishTts`, `SpeechLanguageRouter` and `MultilingualSpeechTts`. Live replies route English to Kitten male voice and Tamil-script / known Tanglish tokens to the existing Piper Rasa male voice. Display subtitles remain unchanged. `app-ku` splits into English `app` plus Tamil suffix `க்கு`; brackets, URLs and emoji are omitted from speech.
- CI downloads and SHA-verifies the English model for app and instrumentation builds. Emulator coverage generates 10 English-only and 10 mixed-language WAV samples, plus existing Tamil samples; unit tests cover language routing, abbreviations, time, names, suffixes and text cleanup.
- Fixed Media3 export thread confinement by dispatching `VideoEditor.exportProject` to the main application looper before building/starting `Transformer`.
- English/Tanglish recognition accuracy and actual phone playback remain `NEEDS-USER-TEST`. No training run was performed or claimed.


## CI failure triage and English ASR proof — 30 Nov 2026
- Run `46391237106` completed with Android build, Worker checks and backend tests green; emulator job failed in three existing checks. Evidence: `test07` reported Media3 Transformer wrong-thread access; `VideoEditor.exportProject` now marshals builder/start to the application main looper. `test01` and `test08` exposed empty cloud answers.
- Root cause in Worker inference parsing: the chat route used nullish coalescing, so an empty-string `response` masked a populated `result.response` / `output_text` field. Added a shared first-non-empty model-output extractor and a regression test; the internal smoke/quality probe and normal chat now use it.
- Model card research confirms the pinned Tiny Malaysian streaming transducer supports English, Tamil, Malay, Mandarin and code-switching, but emits no language label. Added CI transcription checks for 10 English and 10 mixed-language generated WAVs, with English anchor coverage recorded and checked.
- `npm run typecheck`, Worker security tests (5 passed) and `git diff --check` passed locally. Android compilation, model-load, sample WAVs, ASR anchor scores and the Media3 fix are pending the next CI run.

## Cloud deploy self-test rate-limit isolation fix — 30 Nov 2026
- Run `46394211090` downloaded the Kitten model successfully and completed Worker typecheck/brain tests. Cloud deployment reached the live Worker and `/health` returned `status=ok`, but the temporary auth self-test failed because its second invalid-invite registration received HTTP 429 instead of the expected 403.
- Evidence showed the self-test's synthetic `CF-Connecting-IP` header was not a reliable isolated identity in the Worker runtime; repeated CI probes shared the `unknown` rate-limit bucket. Added a trusted, in-process `internalTestIp` argument used only by the internal self-test. Real external requests still derive identity only from Cloudflare's `CF-Connecting-IP` header. The test cleans its synthetic hash row afterward.
- This fixes CI test isolation without weakening production rate limits. Worker typecheck and the regression test passed locally (7 tests); live deployment verification is pending rerun.

## Free-tier searchable open-source research index — 30 Nov 2026
- Added D1 migration `0006_open_source_research_index.sql` with eight idempotent, metadata-only public source records: KittenTTS, multilingual ASR, sherpa-onnx, Piper Rasa, Media3 Transformer, OpenCV candidate, Lottie candidate and Android AccessibilityService docs. Each record has an HTTPS URL, source category and licence/terms label.
- Existing `knowledge` insert trigger indexes the records in FTS5. No model weights, datasets, scraped pages, private information or generated commercial AI outputs are stored. OpenCV and Lottie are indexed as optional candidates only, not claimed as integrated.
- Added an SQLite migration test verifying the eight records, allowed licence labels, short metadata size, FTS searchability and idempotent re-application. Worker typecheck and 8 research/security tests passed locally; live D1 deployment verification is pending.

## Live voice loop and no-wake-word regression coverage — 30 Nov 2026
- Added JVM tests that verify `Jarvis` alone and `Jarvis, hello there` are not consumed as local wake-word commands; those utterances continue to the normal brain path.
- Added 20-cycle LISTENING → THINKING → SPEAKING → RECOVERING session coverage, STOP invalidation from every stage, transient-error recovery, and silence/noise VAD threshold tests. Existing emulator tests still generate a long-reply WAV and benchmark 20 ASR runs.
- These are deterministic state/policy tests, not a substitute for physical microphone testing. Real POCO M3 microphone pickup and hearing quality remain `NEEDS-USER-TEST`.

## Background Live service and pause/noise handling — 30 Nov 2026
- Added `LiveVoiceForegroundService` with Android microphone foreground-service type, a persistent visible notification and a STOP action. The service is started only after microphone permission and notification permission; each permission prompt is requested once, with Settings guidance after denial.
- Live no longer resets when switching to Settings or another tab. When notification permission is available, backgrounding keeps the session active; when it is unavailable, Live remains foreground-only and stops on background. Xiaomi/MIUI Autostart and No restrictions guidance is shown in Settings.
- Added a process-wide session bridge so notification STOP reaches the active session, including while its Activity is stopped. If the Activity is disposed during a session, its capture/ASR/TTS resources are released when STOP arrives.
- Raised end-of-speech silence tolerance to 3 seconds, shared one detector between local-ASR and WAV fallback, and changed WAV fallback to keep only a short pre-roll plus real speech. Silence/noise before speech never triggers an upload; no turn/session duration cap was added.
- Added tests for 20 continuous state cycles, STOP from LISTENING/THINKING/SPEAKING/RECOVERING, forced transient-error recovery, silence/noise rejection, 3-second pause handling, ordinary-speech treatment of `Jarvis`, and background-service notification STOP. CI verification is pending. Physical POCO M3 microphone pickup and hearing quality remain `NEEDS-USER-TEST`.

## English voice CI failure investigation and fixes — 30 Nov 2026
- CI run [46395573811](https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46395573811) passed Android compilation and Worker deployment but exposed five emulator assertions. The English TTS failure was traced to the actual API contract: sherpa-onnx 2.0.3 ignores Kitten `dataDir`; Kitten needs a lexicon or pre-phonemized codepoints. The app supplied neither, so generation returned an empty waveform.
- Fixed Kitten English by using the already-pinned Piper phonemizer to produce `GenerationConfig.phonemeCodepoints`, with a shared process-wide initializer for Tamil Rasa and English Kitten. Speaker ID 0 remains the male `expr-voice-2-m`. Removed the unused Kitten archive `espeak-ng-data` directory from the APK build to reduce bundled data.
- The chat smoke test now checks that a non-empty assistant reply is actually rendered, rather than requiring an LLM to reproduce exact wording. The video smoke test now evaluates displayed portrait dimensions using rotation metadata and copies the encoded MP4 before the assertion for diagnosis. Knowledge retrieval now orders FTS matches by BM25; the citation smoke query targets the unique saved source title.
- Local Worker TypeScript typecheck completed without errors and the Worker security/retrieval regression tests passed (`9 passed`). No local Android Gradle wrapper is present, so Android compilation and emulator verification must be done by CI. These changes are not release-approved until the next CI run is green.

## Follow-up after CI 46395573811 — 30 Nov 2026
- Confirmed the prior emulator run used pre-fix code. The five failures were: chat test expected exact model wording; Kitten generated an empty waveform; English/mixed ASR sample files were consequently absent; video test asserted encoded orientation without reading rotation metadata; and the RAG answer did not return its saved public source citation.
- Updated chat smoke testing to assert an actual non-empty assistant bubble rather than exact model wording. Added a bounded parameterized title/content fallback when FTS returns no rows, so newly saved public sources remain retrievable/citable; Worker security/RAG tests now pass (10 tests), and TypeScript typecheck passes.
- Updated the video export smoke test to record encoded dimensions and rotation and assert the displayed portrait dimensions; next emulator run will confirm whether Media3 emits a rotation tag or whether the exporter itself needs adjustment.
- The English/mixed sample generator now produces 10 English WAVs and 10 mixed Tamil/English WAVs after the Kitten TTS model has passed a non-empty waveform check. ASR test consumes those exact files and reports English and mixed anchor-word coverage separately.
- Android compile and emulator verification are still pending for these uncommitted fixes. No release approval or phone-side testing is claimed.

- CI run [46405008020](https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46405008020) compiled app main code successfully but caught a Compose test API mismatch (`SemanticsConfiguration.getOrNull` is unavailable in the pinned test library). Replaced it with the supported semantics-key operator; rerunning CI after this compile-only correction. Worker and brain tests passed.

- CI run [46405516625](https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46405516625) confirmed the new voice path: all 10 English and 10 mixed WAVs were generated, ASR passed 9/10 English and 9/10 mixed anchor checks, 20-run Tamil ASR benchmark passed, and the portrait video export passed with encoded 1920×1080 + rotation 90° = displayed 1080×1920. Five remaining emulator failures cascaded from registration never leaving the login view; cloud-memory test then had no authenticated token. The login layout applied IME insets both at the root and again inside the scrolling login form. Removed the duplicate inner inset and made the CI test scroll the invite button into view, assert it is visible/enabled, and save before/after screenshots so the registration result is diagnosable.

### 2026-11-30 — Chat safety gate and cloud-send smoke correction
- CI run 46407926288 proved registration succeeded and seven of eight emulator tests passed, but the cloud-chat smoke timed out while the draft remained in the composer.
- Root cause: the generic device-action gate treated ordinary chat wording containing “send”/“message” as an unconfirmed external action, so the informational chat prompt was never submitted.
- Added a dedicated `SafetyPolicy.authorizeChat` path: conversational chat still blocks financial and restricted intents, while external-action confirmation remains enforced by the device-action path.
- Added a draft-field test tag and emulator assertions proving SEND clears the composer and creates a pending/assistant message before waiting for the cloud response; expanded the response wait to match the client's 120-second network read timeout.
- Validation pending in the next Android unit + emulator CI run; no phone UI was opened.

### 2026-11-30 — Chat SEND proof assertion and action-isolation regressions
- CI run `46411825598` completed with 7/8 emulator tests passing. The only failure was a Compose semantics assertion: after SEND, the field's `EditableText` was empty, but the placeholder was still exposed in the node's `Text` property. The assertion incorrectly compared all text (including placeholder) to an empty string.
- Changed the emulator check to inspect `SemanticsProperties.EditableText` directly, then verify the user bubble, pending assistant state and final non-empty cloud assistant reply; separate screenshots are saved for pending and final reply.
- Added a focused regression test showing ordinary chat text and model reply text about sending messages remain displayable as chat, while both still fail the device-action authorization gate and the parser marks a send command `CONFIRM_REQUIRED`. The same test rechecks UPI blocking, PhonePe package blocking, password/OTP screen protection.
- This confirms policy separation at unit level; the emulator test must still prove the authenticated cloud reply and screenshot. Validation pending next CI run. No phone app launch or UI interaction was performed.

- CI run `46414522317` caught a pinned Compose test-library API mismatch: `SemanticsConfiguration.getOrNull` is unavailable in this version. The app and JVM test code compiled; Android instrumentation compilation stopped at that accessor. Replaced it with the supported semantics-key operator `node.config[SemanticsProperties.EditableText]`. Rerun required before emulator validation.

### 2026-11-30 — Emulator proof artifact packaging correction
- CI run `46415042130` executed all 8 instrumentation tests successfully (`OK (8 tests)`), including `test01TemporaryInviteAccountLogsInAndGetsRealCloudReply`; the shell job nevertheless failed after instrumentation because its proof-file gate required `video-edit-export-1080p.mp4`, while the artifact upload allowlist omitted `*.mp4`. The video test report independently recorded a successful 1,181,179-byte export, encoded 1920×1080 with 90° rotation and displayed 1080×1920.
- Added `*.mp4` to the emulator proof artifact allowlist so the already-required exported file is actually retained and downloadable.
- Added `chat-cloud-reply.txt` containing the exact non-empty assistant bubble text from the authenticated cloud reply, and made the smoke script require that report. This supplements—not replaces—the strict checks for cleared editable composer, visible user message, and actual assistant reply. No assertion was weakened.
- Run `46415042130` is not release-green: emulator instrumentation itself passed 8/8, but artifact packaging gate failed. Safety test and release-signature proofs remain pending the next complete run.

### CI 46418477935 — emulator test-only viewport assertion correction — 30 Nov 2026
- Android build, signing, brain tests and Worker typecheck all passed. Seven of eight emulator tests passed, including `test03BackgroundServicePersistsAndNotificationCanStopIt`: the foreground Live service remained active after backgrounding and its notification STOP action ended the session.
- The sole failure was unrelated to Live: `test02LiveIsLandingAndSettingsShowsBuildMetadata` failed at line 121 because a build-metadata text node below the fold was required to be `assertIsDisplayed()` immediately after `performScrollTo()` on the emulator's viewport. The About section itself was visible and the metadata is rendered from `BuildConfig`.
- Corrected the test to verify a positive BuildConfig version code and the rendered `versionCode <actual>` semantics node after scroll, without the flaky viewport visibility requirement. No product behavior or Live assertions were weakened. Full rerun required.

### CI 46421271099 — voice-sample proof filename mismatch correction — 30 Nov 2026
- Android build/signing, Worker checks and brain tests passed. All 8 emulator instrumentation tests passed (`OK (8 tests)`), including the real cloud chat reply and `test03BackgroundServicePersistsAndNotificationCanStopIt` for Live background persistence and notification STOP.
- The emulator shell proof gate still failed after instrumentation. Artifact inspection showed the generator writes 10 files each named `voice-tamil-01..10.wav`, `voice-english-01..10.wav`, and `voice-mixed-01..10.wav`; the smoke script incorrectly expected the third group to use the nonexistent `voice-tanglish-*` prefix. The CSV explicitly labels that group `mixed` and confirms `Piper Rasa + Kitten English` routing.
- Corrected only the proof allowlist to require the actual `mixed` prefix. No tests, generated samples, or product assertions were skipped or weakened. Full CI rerun required.

### A6 item 2 — LIVE emulator verification and release artifact proof — 30 Nov 2026
- CI run [46424503013](https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46424503013) completed SUCCESS on commit `0f2f21dc73d39ae04e64a7082c95eb4ba68e0348`. Brain tests, Android build/unit tests, release signing, Cloud Worker typecheck, Tanglish RAG cleanup and Android emulator tests passed. All 8 instrumentation tests passed: `test01TemporaryInviteAccountLogsInAndGetsRealCloudReply`, `test02LiveIsLandingAndSettingsShowsBuildMetadata`, `test03BackgroundServicePersistsAndNotificationCanStopIt`, `test04OrbRendersEveryShapeAndVoiceState`, `test05TamilEnglishAndMixedVoicesGenerateSampleAudio`, `test06SherpaTamilStreamingAsrTranscribesAndBenchmarks20Runs`, `test07VideoEditorExports1080pWithSfxAndOverlays`, and `test08KnowledgeLibrarySearchSaveAndCitedAnswer`.
- LIVE item 2 is now CI-emulator verified: the background foreground-service persistence and notification STOP test passed. The existing service, process-wide session bridge, continuous listening state machine, no-wake-word routing and 20-turn/STOP/error/silence unit tests are committed in earlier commits `7657229` and `1f5c049`. Physical POCO M3 microphone pickup, MIUI background restrictions and real speaker quality remain `NEEDS-USER-TEST`.
- Chat proof: `chat-cloud-reply.txt` contains exactly: `Yes, I have received the cloud test message.` The final screenshot `chat-cloud-ai-reply.png` shows the user prompt and the actual non-empty cloud assistant bubble. See the `JARVIS-emulator-proof` artifact linked in the run.
- Video proof: MP4 exists in the same artifact (1,181,179 bytes); report shows encoded 1920×1080 with 90° rotation, displayed 1080×1920, H.264/AAC, 1,538 ms, one video and one audio track. MP4 SHA256: `1c4ca64d82ebef409157ecc87633623581583b9c1e6241cc01265f1ed1bdde65`.
- Safety unit tests: `SafetyPolicyTest` 7/7 PASS (`blocksRestrictedAppAndSearchRequests`, `chatCannotTriggerDeviceActionsAndDeviceActionsStillRequireConfirmation`, `blocksIndianPaymentApps`, `permitsNonFinancialMediaActions`, `chatAllowsOrdinaryConversationAboutSendingMessagesButKeepsSafetyBlocks`, `identifiesCredentialScreens`, `blocksFinancialActions`); `VoiceSessionGateTest` 7/7 PASS (STOP invalidation at every stage, transient-error recovery, 20 turns, silence/noise rejection, long-reply handling, 3-second pause, speech gate); `DeviceCommandParserTest` 5/5 PASS (sensitive/financial block, offline navigation, ordered multi-step, no-wake-word voice/media parsing, STOP/permissions).
- Release APK artifact: [JARVIS-release-APK](https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46424503013/artifacts/15380068723). APK SHA256 `aea429e7d97a886c544b5ae0135483f8b091dd2236e75f21fe50a47ceeff31b8`. `apksigner verify --verbose` passed (v2 and v3 signatures true); signer SHA256 exactly matches the permanent certificate `2c4916a820317c8612198239970d2fc8a7c20eb80d6cdb4bef3f905bda3575cf`.
- Emulator proof artifact: [JARVIS-emulator-proof](https://github.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/actions/runs/46424503013/artifacts/15382631325). The optional `final-release-proof` and `voice-latency-bench` jobs were skipped because Cloud deployment was explicitly kept disabled (`deploy_cloud=false`); APK signature and both hashes were independently verified from the downloaded artifact. No Cloud deployment, physical phone launch, or phone UI interaction was performed.
- Next A6 delivery-order item is 3 — VOICE. Inspection found multilingual Tamil/English routing and mixed `app-ku` handling already present and covered by tests, but a user-adjustable speech-speed slider is not yet wired to either offline TTS engine; implement that next and verify in CI.

### A6 item 3 — VOICE adjustable speed implementation — 30 Nov 2026
- Added a persistent on-device `Speech speed` slider to the VOICE tab, with a safe 0.75×–1.25× range and 1.00× default.
- Wired the same selected rate into both Piper Rasa Tamil and Kitten English `GenerationConfig.speed`, including mixed Tamil/English speech and the Tamil voice test button. Preference is stored in local SharedPreferences only.
- Added pure JVM tests for default, range clamping and valid values; extended the emulator orb/voice smoke test to open VOICE and verify the speed slider is displayed. Android CI verification is pending.

### A6 item 4 — DEVICE ACTION EXECUTION safety hardening — local, CI pending — 30 Nov 2026
- Added protected-screen detection from accessibility class, visible text and content descriptions, not just app package names. This blocks banking/payment/UPI/card/IFSC and password/PIN/CVV/OTP pages even when rendered in a generic browser/WebView.
- Added one shared preflight before every device action, including system-setting actions. TAP, SCROLL and TYPE now re-check that the resulting window remains safe before reporting success.
- Added a whole-chain safety gate: if any step needs confirmation, the complete chain is rejected before a preceding safe-looking step can execute; blocked steps reject the chain, while STOP immediately stops the Live session.
- Added JVM tests for browser-rendered payment/credential screens and whole-chain ALLOW/BLOCKED/CONFIRM_REQUIRED/STOP decisions. Local changes are not pushed until the active VOICE CI run completes.

### CI 46428584163 — VOICE speed slider and orb smoke verification — 30 Nov 2026
- Run completed SUCCESS on commit `57432ef18464b24ced87955a3159b5b2c7ecebaf`; brain tests, Cloud Worker typecheck, Android build/unit tests, Tanglish cleanup and emulator tests all passed. All 8 instrumentation tests passed (`OK (8 tests)`).
- `test04OrbRendersEveryShapeAndVoiceState` now opens VOICE and asserts the persistent `Speech speed` label and `speech-speed-slider` control are displayed before continuing the orb shape/state/gesture checks. This verifies the UI is present; the underlying Piper Rasa Tamil and Kitten English engines both consume the persisted 0.75×–1.25× setting.
- `test03BackgroundServicePersistsAndNotificationCanStopIt` also passed again. No physical-phone microphone or speaker test is claimed. Cloud deployment remained disabled.
- Run proof artifacts: `JARVIS-emulator-proof` ID `15384503530`, `JARVIS-release-APK` ID `15382717691`, `JARVIS-test-reports` ID `15382652861`.
- A6 item 3 — VOICE — is CI verified. A6 item 4 device-action safety hardening is committed locally as `aadca16` and remains unpushed until this run completed; it is now eligible for the next CI run.

### A6 item 1 — ORB interaction and render smoke verification — 30 Nov 2026
- CI run `46428584163` passed `test04OrbRendersEveryShapeAndVoiceState`: all five orb shapes and six voice states rendered, frame timing samples were collected, and synthetic multitouch gestures verified pinch zoom/split, twist rotation, long-hold gather and release burst. The same test now also confirms the VOICE speed slider is visible.
- This is emulator evidence; POCO M3 sustained frame-rate/performance remains `NEEDS-USER-TEST`.

### A6 item 6 — CHAT history and attachment regression coverage — local, CI pending — 30 Nov 2026
- Extended the existing cloud-chat smoke test to verify the actual user prompt and cloud assistant reply persist across Activity recreation and are restored in the CHAT history.
- Added attachment processor checks for a selected photo, a real CI video producing up to three still frames, supported TXT extraction, and rejection of credential-bearing text before upload. Existing explicit consent, size limits and no-private-data guidance remain unchanged.
- These are test-only additions to existing instrumentation methods; the required test count remains eight. Android CI verification is pending; no files are uploaded during these local checks.
