# JARVIS alternatives research

Updated: 2026-12-21
Scope: architecture and licensing survey for Android phone agents, JARVIS-like assistants, and editing/rendering. This is research, not a dependency approval or a claim that any upstream project was integrated. Check the exact revision and transitive licences again before copying code or shipping binaries.

## Decision summary

Keep JARVIS's existing Kotlin/Android app, GLM-4.7-Flash primary, direct Gemini Live Worker-proxied PCM voice, current Compose UI identity, safety gates, and media modules. Reuse concepts first; prefer isolated MIT/Apache-2.0 code only after file-level review and notice retention. Do not import another agent loop, model stack, account transport, or UI wholesale. No paid APIs/cloud credits are part of the Rs 0 target.

## Android phone agents and computer-use systems

| Project / reference | What it does | Licence / fit | Reuse decision |
|---|---|---|---|
| OpenAI Skydive (product) | Voice-led computer-use mode that continuously observes a desktop and issues UI actions. It is a product, not an open-source Android SDK. | Proprietary; platform/plan availability and API costs apply. Not a free embeddable dependency. | Learn from live observation, visible cursor/action feedback, task steering and STOP. Build a native Android implementation around AccessibilityService and explicit MediaProjection consent; do not depend on Skydive. |
| Joyride (`fundotinc/joyride`) | Experimental Android port of Skydive with screen/audio streaming, Accessibility controls, Quick Settings/widget entry and bounded sessions. | MIT. ARM64 + Android 13+ in current project notes; target phone is Android 12, so not a drop-in. It streams screen/audio to OpenAI and requires a ChatGPT account, incompatible with Rs 0/no paid API constraints. | Reuse only general lifecycle, foreground-session, explicit STOP, screen-generation invalidation and pointer-feedback ideas. Do not reuse its provider transport or Android-13-only assumptions. |
| Skyfall / “Free-fall” style agents | The names supplied do not resolve to one uniquely identifiable, authoritative public Android-agent repository in this research pass. Search results are ambiguous and may refer to unrelated projects. | Unknown until exact upstream repository and licence are identified. | No code reuse and no licence claim. Treat as unverified labels, not separate approved dependencies. |
| AppAgent (`TencentQQGYLab/AppAgent`) | Research framework for multimodal agents operating smartphone apps; combines visual observation, exploration/learned app knowledge and action planning. | MIT. Research-oriented Python framework; not a native Android runtime. | Reuse app-specific skill/knowledge structure and observe-plan-act loops. Rebuild the runtime in existing Kotlin; retain policy and postcondition checks outside model output. |
| Mobile-Agent (`X-PLUG/MobileAgent`) | Family of multimodal GUI/mobile agents for screen understanding and app interaction. | MIT. Research/framework code; model and execution setup are separate from a self-contained Android APK. | Study screenshot grounding, hierarchical task decomposition and recovery; no wholesale model/runtime import. |
| droidrun / Mobilerun (`droidrun/mobilerun`) | LLM-agnostic Android/iOS phone automation framework with accessibility/screenshot perception, planning, CLI/Python/MCP interfaces and tracing. | MIT for the framework. Hosted/cloud phone offerings are separate and may cost money. | Strong reference for typed device adapters, traces, planner/executor separation and compatibility matrices. Use local concepts only; do not add cloud phone dependencies. |
| UI-TARS Desktop (`bytedance/UI-TARS-desktop`) | Multimodal desktop/browser GUI agent with screenshot-based perception and mouse/keyboard operators. | Apache-2.0; repository is archived/read-only (as surfaced in current GitHub results). Desktop-first, not an Android Accessibility runtime. | Reuse generic visual grounding/evaluation ideas only. Do not add its desktop app or model requirements to Android. |
| AndroidWorld (`google-research/android_world`) | Reproducible Android emulator benchmark with 116 parameterized tasks across 20 apps and task-level success checks. | Apache-2.0. Benchmark requires emulator/ADB infrastructure, which is not authorized for this work session. | Reuse task specification, precondition/postcondition, randomized fixtures and durable success-signal design in JVM tests. Do not run emulator/ADB now. |
| Open-AutoGLM (`zai-org/Open-AutoGLM`) | Open phone-agent framework: screenshot -> vision model -> coordinate action -> repeat; its published runner uses ADB and external model service options. | Apache-2.0 repository metadata. The framework's runtime/model/service requirements are not a free on-device drop-in. | Reuse structured action schemas and explicit human takeover/confirmation concepts only. Reject its ADB control path for JARVIS; keep GLM-4.7-Flash primary and use the existing accessibility adapter. |
| Open-AutoGLM-Android (`xinzezhu/Open-AutoGLM-Android`) | Community Android Accessibility-based port using Compose, Retrofit/OkHttp and DataStore. | Repository README identifies MIT; separate community project, not the official Open-AutoGLM repository. | Review service lifecycle and UI patterns only; verify source provenance and every dependency before copying. |
| OpenPhoneUse (`joungminsung/OpenPhoneUse`) | Native Android phone-use agent with Accessibility/screenshot observation, typed tools, bounded agent loop and confirmations. | MIT according to repository licence. | High-value reference for bounded task loop, typed tool registry, steering and confirmation gate. Preserve JARVIS's existing modules. |
| OpenRing (`SunZhi-Will/OpenRing`) | Android agent architecture with ReAct coordination, UI-tree compaction, screenshot fallback, risk classification and cancellation registry. | MIT according to repository licence. | Reuse policy separation, cancellation and compact screen-observation concepts. |
| MagicPhone (`fazakis/magicphone`) | Android task agent with typed core, screen-stability checks, approvals and tool execution. | MIT OR Apache-2.0 (dual licence as reported by repository metadata). | Reuse platform-independent contracts, fresh-observation-before-action and stale-target rejection. |

### Phone-agent architecture JARVIS should build itself

- One task orchestrator; one active task per device; bounded step/time/token budgets; pause, steer and STOP.
- Accessibility-first immutable snapshots containing package/window/focus/geometry/revision; screenshot fallback only after explicit MediaProjection consent.
- Typed tool registry and independent policy gateway; never let model text call Android APIs directly.
- Hard blocked-package policy for banking, payments and finance; confirmations for send/publish/purchase/delete/account/security changes.
- Bind targets to snapshot generation; reject stale coordinates/nodes after app switch, rotation or screen change.
- Verify postconditions from a fresh observation. Dispatch accepted is not task success. Do not blindly replay uncertain actions.
- Visible cursor and action indicators are presentation only, not authorization. All actions cancellable and auditable.

## JARVIS-like open-source assistants

| Project | What it does | Licence / caveat | JARVIS decision |
|---|---|---|---|
| OpenJarvis (`open-jarvis/OpenJarvis`) | Personal AI for personal devices; local-first assistant/agent research and tooling. | Apache-2.0. Not a drop-in Android phone-control app. | Study local-first boundaries, runtime selection and privacy controls; retain JARVIS's current primary model. |
| Android Jarvis (`judejulius/jarvis`) | Android voice assistant with hands-free app workflows and cloud/local model options. | Current branch GPL-3.0-only; historical commits before `746f3a4` were MIT per repository notice. Sherpa-based speech components conflict with JARVIS voice constraints. | UX/feature reference only. No current-source copying into this app without accepting GPL obligations; do not import its speech stack. |
| JARVIS (`AnaaySampat/jarvis`) | Android accessibility voice assistant plus PC/TV integrations and free-tier model routing claims. | Licence not conclusively verified in this pass; treat as unknown. Free-tier service availability/terms can change. | Reference only until exact licence and provider costs are audited. No API dependency. |
| JARVIS Android Assistant (`aahmedtousique-lab/Jarvis-Android-Assistant`) | Kotlin/Compose voice assistant using Android intents, speech recognition and optional API integration. | MIT according to repository page. README examples include embedding API keys, which JARVIS must never copy. | Reuse only ordinary Android intent/UI patterns after source review; secrets stay server-side. |
| Jandal AI (`NickMonrad/kernel-ai-assistant`) | Local inference, memory and deterministic action routing for an on-device assistant. | Apache-2.0 according to repository notes; model licences are separate. | Study memory isolation and deterministic fast-path patterns only. Do not swap JARVIS to Gemma/Google AI. |

## Editing and media toolchain

| Tool | What it does | Licence | JARVIS decision |
|---|---|---|---|
| FFmpeg | Media demux/mux, transcode, filters, audio/video processing and export. | Default LGPL-2.1-or-later; optional GPL components change obligations. Build configuration and bundled codec licences matter. | Use only a reviewed LGPL-compatible build/configuration with notices and replaceable-library compliance. Audit codecs individually; never assume every FFmpeg build is LGPL. |
| AndroidX Media3 Transformer | Android-native media export/transformation, clipping, cropping and effects; hardware MediaCodec + OpenGL pipeline. | Apache-2.0. Android API 23+ per Android documentation. | Preferred native export foundation; keep the current VideoExportRuntime and integrate through an adapter rather than duplicating pipelines. |
| OpenGL ES / GLSL | GPU rendering API and shader language for custom effects, transitions and compositing. | Khronos specifications/headers are governed by Khronos terms; shader source authored by JARVIS can use the project's chosen licence. Device drivers are vendor components. | Build an executable, typed, validated shader/effect graph with bounded memory/time, deterministic fallback and CPU-safe behavior. Do not treat “OpenGL shader graph” as a ready-made editor. |
| Natron | Desktop node-based compositor for VFX/compositing and OpenFX plugins. | GPL-2.0-or-later source; distributed binaries may include GPL-3.0/LGPL/Apache components. Desktop C++/Qt, not Android-native. | Study node graph UX and effect dependency model; do not embed/copy GPL code into the Android app without an explicit licence decision. |
| Blender | 3D creation, compositing, animation and node-based workflows. | GPL. | Use as an external reference/workflow, not an embedded closed-source Android dependency. |
| Kdenlive / MLT | Full desktop non-linear editor, timeline, audio/video effects and subtitles. | Kdenlive GPL-3.0; MLT and plugins have their own licences. | Study timeline, mixer and project concepts. Do not port its GPL code into JARVIS by default. |
| Frei0r / LADSPA | Effect plugins used in desktop video/audio pipelines. | Individual plugin licences vary; Frei0r commonly GPL-family, LADSPA API has its own licence. | Treat every plugin as a separate licence and ABI review; no blanket compatibility assumption. |

### Editing architecture JARVIS should build itself

- Project model with stable asset IDs, rational timebase, clip ranges, tracks, transforms, captions, transitions and audio automation.
- Non-destructive command history with undo/redo, autosave snapshots, crash recovery and schema migrations.
- Editing Brain emits typed edit operations; deterministic validator checks bounds, media references and timing before mutation.
- Audio mixer with track gain, keyframes, fades, pan, ducking and clipping prevention; real-time preview must match export within documented tolerance.
- Executable VFX graph with typed node ports, cycle detection, parameter bounds, versioned nodes, GPU resource budgets and CPU fallback.
- Isolated render worker with cancellation, progress, temp output, atomic finalization and recovery after process death.
- Export verification by probing output duration, dimensions, frame rate, audio streams and decodability; “export started” is not success.
- App compatibility matrix records app/version/device, supported intents, UI selectors, expected postconditions, confidence and last verification date. CapCut/YouTube/Instagram actions must be revalidated after app updates.

## JARVIS integration boundary

Reuse the current `AgentOrchestrator`, `AgentToolRegistry`, `ScreenSnapshotContract`, `AgentPolicyGateway`, `JarvisAccessibilityService`, `DeviceActionExecutor`, `ScreenCaptureService`, `JarvisCursorOverlay`, `GeminiLiveVoiceClient`, `CapCutEditBrain`, `VideoEditProject`, `VideoExportRuntime` and current UI. First extend/test these modules; do not create parallel implementations.

No dependency or upstream code was added by this research. “Licence-compatible” means a candidate licence appears permissive; it does not replace a full source, dependency, model-weight, dataset, patent, trademark and binary-notice audit. Recheck upstream licence at the exact commit selected for reuse.

## Research references

- Joyride: https://github.com/fundotinc/joyride and https://github.com/fundotinc/joyride/releases
- OpenAI computer use: https://developers.openai.com/api/docs/guides/tools-computer-use
- AppAgent: https://github.com/TencentQQGYLab/AppAgent
- Mobile-Agent: https://github.com/X-PLUG/MobileAgent
- droidrun: https://github.com/droidrun/mobilerun
- UI-TARS Desktop: https://github.com/bytedance/UI-TARS-desktop
- AndroidWorld: https://github.com/google-research/android_world
- Open-AutoGLM: https://github.com/zai-org/Open-AutoGLM
- Open-AutoGLM Android port: https://github.com/xinzezhu/Open-AutoGLM-Android
- OpenPhoneUse: https://github.com/joungminsung/OpenPhoneUse
- OpenRing: https://github.com/SunZhi-Will/OpenRing
- MagicPhone: https://github.com/fazakis/magicphone
- OpenJarvis: https://github.com/open-jarvis/OpenJarvis
- Android Jarvis: https://github.com/judejulius/jarvis
- FFmpeg legal: https://ffmpeg.org/legal.html
- Media3 Transformer: https://developer.android.com/media/media3/transformer
- Natron: https://github.com/NatronGitHub/Natron
- Blender: https://www.blender.org/
- Kdenlive: https://github.com/KDE/kdenlive


## Fifteen-step roadmap alternatives matrix

The roadmap has 15 delivery steps. The table below maps 2–3 concrete alternatives to every step. Licence labels refer to the upstream project/API documentation as inspected; re-check the exact pinned commit and transitive assets before copying code. "Chosen" means the current JARVIS direction, not approval to import third-party source.

| Step | Candidate alternatives (what they do; licence) | Chosen for JARVIS / why |
|---|---|---|
| 1. Full repository audit | [MobSF](https://github.com/MobSF/Mobile-Security-Framework-MobSF) — Android static/dynamic security analysis; GPL-3.0. [Trivy](https://github.com/aquasecurity/trivy) — dependency, image and filesystem vulnerability scanning; Apache-2.0. [Syft](https://github.com/anchore/syft) — SBOM generation; Apache-2.0. | Keep the existing file-backed risk register and CI evidence; use Syft/Trivy as optional audit tools, not runtime dependencies. MobSF is useful for a separate authorised APK security review but its GPL licence makes code reuse irrelevant. |
| 2. Reliability and bug fixes | [AndroidX WorkManager](https://github.com/androidx/androidx) — persistent deferrable work; Apache-2.0. [Resilience4j](https://github.com/resilience4j/resilience4j) — retry, circuit-breaker and rate-limit patterns; Apache-2.0. [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines) — structured cancellation and async primitives; Apache-2.0. | Keep native WorkManager + coroutines already in the app; use bounded retry/circuit-breaker ideas only where a network boundary needs them. Avoid parallel task runtimes. |
| 3. Performance optimization | [AndroidX Macrobenchmark](https://github.com/androidx/androidx) — startup/frame/benchmark instrumentation; Apache-2.0. [Perfetto](https://github.com/google/perfetto) — system tracing and performance analysis; Apache-2.0. [AndroidX Baseline Profiles](https://developer.android.com/topic/performance/baselineprofiles) — startup/runtime profile optimization; Apache-2.0. | Use Macrobenchmark and Perfetto for reproducible Android measurements; retain JARVIS-owned latency logs for Gemini Live and action timing. No optimization without baseline evidence. |
| 4. Brain architecture | [LangGraph](https://github.com/langchain-ai/langgraph) — stateful graph-based agent orchestration; MIT. [Haystack](https://github.com/deepset-ai/haystack) — modular RAG and agent pipelines; Apache-2.0. [Open Interpreter](https://github.com/OpenInterpreter/open-interpreter) — natural-language interface to local tools; AGPL-3.0. | Keep the current JARVIS orchestrator and typed tool/policy boundary. Study LangGraph/Haystack for state/checkpoint and retrieval patterns; reject wholesale replacement and avoid AGPL code import. |
| 5. Intelligence and decision engine | [LangChain4j](https://github.com/langchain4j/langchain4j) — Java/Kotlin-friendly model/tool abstractions; Apache-2.0. [Semantic Kernel](https://github.com/microsoft/semantic-kernel) — model orchestration and plugins; MIT. [llama.cpp](https://github.com/ggml-org/llama.cpp) — local model inference runtime; MIT (model weights have separate licences). | Keep GLM-4.7-Flash as primary and existing Worker adapter. Reuse typed adapter and uncertainty patterns only; do not add another model runtime or paid provider. |
| 6. Memory and context | [AndroidX Room](https://developer.android.com/training/data-storage/room) — typed SQLite persistence; Apache-2.0. [SQLDelight](https://github.com/sqldelight/sqldelight) — multiplatform typed SQL; Apache-2.0. [SQLite](https://www.sqlite.org/copyright.html) — embedded relational storage; public domain. | Keep the current user-scoped memory API and storage design until privacy/consent/restore tests are complete. Room/SQLite are suitable native persistence references; do not add a second memory store. |
| 7. Knowledge learning and agents | [Haystack](https://github.com/deepset-ai/haystack) — ingestion, retrieval and provenance-oriented pipelines; Apache-2.0. [Apache Tika](https://github.com/apache/tika) — document/media metadata and text extraction; Apache-2.0. [LangGraph](https://github.com/langchain-ai/langgraph) — bounded agent workflows and checkpoints; MIT. | Keep knowledge staging, source/licence/hash checks and explicit user approval. Reuse extraction/retrieval concepts only; never train automatically or bypass approval. |
| 8. Continuous live voice | [Gemini Live API](https://ai.google.dev/gemini-api/docs/live) — real-time bidirectional audio session; service terms apply, not an open-source library. [OpenVoiceOS](https://github.com/OpenVoiceOS/ovos-core) — modular voice-assistant architecture; Apache-2.0. [Rhasspy](https://github.com/rhasspy/rhasspy) — offline voice-assistant toolkit; MIT, archived. | Keep direct Gemini Live PCM through the existing Worker proxy. OVOS/Rhasspy are architecture references only; do not import Piper, Sherpa, Rasa or another ASR/TTS stack. |
| 9. Screen observation and cursor feedback | [AndroidX Compose](https://github.com/androidx/androidx) — native declarative UI and Canvas; Apache-2.0. [MediaProjection API](https://developer.android.com/media/grow/media-projection) — OS-mediated screen capture with user consent; Android platform API. [Skydoves/PowerSpinner](https://github.com/skydoves/PowerSpinner) — Android UI component patterns; Apache-2.0. | Keep JARVIS Accessibility snapshots and cursor overlay; add MediaProjection only behind the system consent flow. No permission bypass and no extra overlay framework is required. |
| 10. Safe phone automation | [DroidRun](https://github.com/jdot-dev/droidrun) — multi-app mobile agent with accessibility/screenshot actions; MIT. [AppAgent](https://github.com/TencentQQGYLab/AppAgent) — research framework for multimodal smartphone interaction; MIT. [OpenPhoneUse](https://github.com/joungminsung/OpenPhoneUse) — native Android phone-use agent with typed tools and approvals; MIT. | Keep the existing native AccessibilityService, policy gate and postcondition contracts. Reuse DroidRun/OpenPhoneUse ideas for typed actions, tracing and confirmation; do not transplant a second agent loop. Skyfall and Free-fall were not found as uniquely identifiable authoritative open-source repositories; no licence or reuse claim. |
| 11. Cloud, authentication and security | [Keycloak](https://github.com/keycloak/keycloak) — identity and access management; Apache-2.0. [Ory Hydra](https://github.com/ory/hydra) — OAuth2/OIDC server; Apache-2.0. [Cloudflare Workers](https://github.com/cloudflare/workers-sdk) — Worker tooling/runtime integration; MIT for the SDK, while hosted service terms are separate. | Keep the current Worker session/auth boundary and server-only secrets. Do not self-host a new identity server for this mobile app unless a concrete gap and operational plan justify it. |
| 12. Calendar, alarms and reminders | [Android AlarmManager](https://developer.android.com/reference/android/app/AlarmManager) — OS alarm scheduling; Android platform API. [Android Calendar Provider](https://developer.android.com/identity/providers/calendar-provider) — CalendarContract access; Android platform API. [AndroidX WorkManager](https://github.com/androidx/androidx) — persistent background work; Apache-2.0. | Keep native AlarmClock/CalendarContract intents and WorkManager reminders. Add direct calendar sync only with explicit account permission and verified delivery/cancellation tests. |
| 13. Internet, research and coding | [Haystack](https://github.com/deepset-ai/haystack) — search/retrieval pipelines; Apache-2.0. [LangGraph](https://github.com/langchain-ai/langgraph) — research workflows with state/checkpoints; MIT. [OpenHands](https://github.com/All-Hands-AI/OpenHands) — software-engineering agent runtime; MIT. | Keep JARVIS source allowlists, citations and untrusted-content isolation. Study LangGraph/OpenHands workflow boundaries; do not grant arbitrary shell or repository write access to model output. |
| 14. Plugins and integrations | [MCP Kotlin SDK](https://github.com/modelcontextprotocol/kotlin-sdk) — Kotlin MCP client/server SDK; Apache-2.0 for current SDK code (check legacy modules separately). [Spring AI](https://github.com/spring-projects/spring-ai) — Java AI integrations and tool calling; Apache-2.0. [LangChain4j](https://github.com/langchain4j/langchain4j) — Java tool/model integrations; Apache-2.0. | Keep the current scoped consent ledger and tool registry. Prefer official MCP Kotlin SDK only if native MCP support is required; every tool remains scoped, revocable and auditable. |
| 15. UI, hologram and final QA | [Jetpack Compose](https://github.com/androidx/androidx) — Android UI toolkit; Apache-2.0. [Lottie Android](https://github.com/airbnb/lottie-android) — vector motion animation; Apache-2.0. [Google Filament](https://github.com/google/filament) — real-time 3D rendering engine; Apache-2.0. | Keep current Compose/Canvas HUD and orb. Use Lottie only for lightweight authored motion; consider Filament only if a measured 3D requirement cannot be met by existing rendering. Prioritize accessibility, UI state coverage, dead-button sweep and device acceptance over visual dependencies. |

### Cross-cutting Editing Brain alternatives (not an extra roadmap step)

Editing is tracked as a cross-cutting product workstream inside the existing 15-step roadmap, not as a 16th step.

| Candidate | What it does | Licence | Decision |
|---|---|---|---|
| [Media3 Transformer](https://developer.android.com/media/media3/transformer) | Android-native composition, effects, clipping and export. | Apache-2.0. | Chosen native export foundation; fix and verify the current 1.11.1 integration. |
| [FFmpeg](https://github.com/FFmpeg/FFmpeg) / [FFmpegKit](https://github.com/arthenica/ffmpeg-kit) | Codec, mux/demux, filter and transcode toolchain; FFmpeg default LGPL-2.1-or-later with optional GPL components. FFmpegKit is retired/archived; its configured binary licence depends on build options. | LGPL/GPL mix; FFmpegKit source/build configuration must be reviewed. | Do not add retired FFmpegKit as a new dependency. Consider a reviewed FFmpeg build only for a demonstrated codec/filter gap. |
| [Kdenlive / MLT](https://github.com/KDE/kdenlive) | Desktop NLE and multitrack media framework. | Kdenlive GPL-3.0; MLT/plugin licences vary. | Study timeline/mixer concepts only; no GPL code transplant. |
| [Natron](https://github.com/NatronGitHub/Natron) / [Blender](https://github.com/blender/blender) | Node compositing/VFX and 3D/animation workflows. | GPL-family. | Reference for graph UX and compositing concepts; keep JARVIS-owned Android effects. |
| [MoviePy](https://github.com/Zulko/moviepy) / [OpenShot](https://github.com/OpenShot/openshot-qt) | Python video editing automation and desktop NLE. | MoviePy MIT; OpenShot GPL-3.0. | MoviePy is a possible test/fixture-generation tool outside the APK; OpenShot is reference-only. |
| [Whisper](https://github.com/openai/whisper) | Speech recognition and timestamped transcription for captions. | MIT code; model assets have separate terms. | Optional offline caption research only; do not silently replace the direct Gemini Live voice architecture or add a paid API. |
| [Remotion](https://github.com/remotion-dev/remotion) | Programmatic video composition in React. | Source-available licence with commercial restrictions for some use; not OSI open source. | Not selected for Android-native editing; use as a composition DSL reference only. |

### Explicit exclusions and licence notes

- Skyfall and Free-fall: **not found** as uniquely identifiable authoritative open-source Android-agent repositories in this research. Their names are not treated as separate candidates, and no licence is asserted.
- Joyride: [fundotinc/joyride](https://github.com/fundotinc/joyride), MIT; experimental Android port/reference. It depends on a provider transport and Android-version assumptions that are not a fit for JARVIS's no-paid-provider/Android 12 target.
- [DroidBot](https://github.com/honeynet/droidbot): Android UI testing/input exploration and UI-graph generation; licence must be confirmed from the exact upstream revision before reuse. Test reference only.
- [Open-AutoGLM](https://github.com/zai-org/Open-AutoGLM): Apache-2.0 repository; screenshot/model/ADB-oriented runner. Do not transplant its ADB path into JARVIS.
- [Open-AutoGLM-Android](https://github.com/xinzezhu/Open-AutoGLM-Android): community Android Accessibility port; repository README states MIT. Verify provenance and dependency licences before reuse.
- [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform): Apache-2.0; JARVIS already uses Android Jetpack Compose, so migration is not selected.
- [Malarm](https://github.com/adriablo/malarm): native Kotlin alarm scheduler reference; licence not confirmed in this pass, so no source reuse.
- Every upstream licence must be checked at the exact revision, including bundled assets, model weights, datasets, codecs and transitive dependencies. This document is not legal advice and does not approve copying code.
## Section B implementation decision record (2026-12-21)

### B1 — unified orchestration
- Alternatives reviewed: [LangGraph](https://github.com/langchain-ai/langgraph) (MIT; graph/state/checkpoint orchestration), [Haystack](https://github.com/deepset-ai/haystack) (Apache-2.0; retrieval/tool pipelines), and [Semantic Kernel](https://github.com/microsoft/semantic-kernel) (MIT; plugin and model orchestration).
- Chosen: preserve the current Python `BrainOrchestrator`, typed specialist plans, server-side Cloudflare Workers AI adapter and pinned `glm-4.7-flash`. These libraries are reference-only; no third-party agent framework is added to the runtime because JARVIS already has policy gates, tests and scoped tool registry.

### B2 — memory consent, export and restore
- Alternatives reviewed: [Room](https://developer.android.com/training/data-storage/room) (Apache-2.0; typed SQLite persistence), [SQLDelight](https://github.com/sqldelight/sqldelight) (Apache-2.0; typed SQL APIs), and [SQLite](https://www.sqlite.org/copyright.html) (public domain; embedded database).
- Chosen: retain the existing user-scoped SQLite `BrainDB`; add an explicit opt-in consent record, owner-scoped JSON export/restore, bounded import, and idempotent restore receipts. No new dependency and no third-party source reuse.

### B3 — bounded fallback and cancellation
- Alternatives reviewed: [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines) (Apache-2.0; structured cancellation), [Resilience4j](https://github.com/resilience4j/resilience4j) (Apache-2.0; retry/circuit-breaker patterns), and [LangGraph](https://github.com/langchain-ai/langgraph) (MIT; checkpointed state transitions).
- Chosen: retain native coroutine cancellation and the existing bounded self-check/retry policies. Do not silently switch away from `glm-4.7-flash`; report provider unavailability explicitly. No extra retry framework dependency.

### B4 — durable task checkpoints
- Alternatives reviewed: [AndroidX WorkManager](https://github.com/androidx/androidx) (Apache-2.0; Android persistent work), [SQLite](https://www.sqlite.org/copyright.html) (public domain; transactional checkpoint store), and [LangGraph](https://github.com/langchain-ai/langgraph) (MIT; state checkpoint concepts).
- Chosen: retain the existing SQLite `TaskStore` and WorkManager for Android scheduling. Any connection to live phone actions must preserve single-use confirmations, cancellation, bounded retries and per-step postcondition verification; a backend checkpoint is not proof that a phone action completed.
