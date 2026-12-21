# Remaining JARVIS Features — Alternatives Inspection

Date: 2026-12-21
Branch: `ui-auth-cloud-smoke`
Method: public documentation, repository README/setup, and selected source/test files. This is source-level inspection, not installation or runtime testing on the user's phone. No upstream code or dependencies are copied by this research note.

| # | Alternative / source | Working model inspected | UI / settings inspected | Bug and failure handling inspected | JARVIS decision |
|---|---|---|---|---|---|
| 1 | Android WorkManager — [persistent work](https://developer.android.com/develop/background-work/background-tasks/persistent) | Deferred/periodic work persists across process restart and reboot; constraints include unmetered network, battery-not-low and charging; supports retry/backoff and unique work. | WorkRequest constraints, tags, unique scheduling and cancellation. | Retry/backoff and constraint deferral; work can be delayed, so exact-time promises are invalid. | Use existing WorkManager; no extra scheduler dependency. |
| 2 | OpenPhoneUse — [source](https://github.com/joungminsung/OpenPhoneUse) | Native Accessibility phone agent with typed run/step events, cancellation and retry resets. | Permission onboarding and explicit Deny/Allow confirmation UI. | Confirmation snapshots, cancellation and retry resets; secure screenshots may be unavailable. | Keep JARVIS native Accessibility and approval gates. |
| 3 | OpenRing — [source](https://github.com/SunZhi-Will/OpenRing) | Accessibility tree tools, screenshot fallback, UI-tree compaction and optional model integrations. | Local-first controls, scripts/schedules and model settings. | Bounded parse retries, typed action errors and sensitive-node redaction; broad EditText filtering can hide ordinary inputs. | Use fresh screen snapshots and typed failure results; don't import its model/provider. |
| 4 | MagicPhone — [source](https://github.com/fazakis/magicphone) | Native Accessibility service, typed tools and supervised task runtime. | Compose settings, app policy and default approvals. | Screen-off pauses agent, hides controls, stops speech and clears approvals; reconnect recovery is covered by upstream tests (not run here). | Preserve visible STOP, per-app policies and recovery states. |
| 5 | Joyride — [source](https://github.com/fundotinc/joyride) | Foreground phone agent with Accessibility, screen/audio stream and bounded session. | Quick Settings tile, home widget and visible active/stop state. | Reconnect deadline and automatic session end documented; Android 13+ and provider-bound streaming make it unsuitable as a JARVIS dependency. | Keep JARVIS session controls local; no screen/audio provider streaming. |
| 6 | UI-TARS Desktop — [source](https://github.com/bytedance/UI-TARS-desktop) | Desktop screenshot perception and mouse/keyboard operators. | Runtime settings, tool timing and event-stream diagnostics. | Capture fallback and permission checks visible in source; desktop-only. | Borrow diagnostics concepts, not its desktop runtime. |
| 7 | ComfyUI — [official docs](https://docs.comfy.org/) and [developer API](https://docs.comfy.org/development/overview) | Node-graph workflows; local/server/cloud execution; application can call a deployed workflow API. | Node editor, workflow interface, model/custom-node management and API usage/limits. | Official docs include troubleshooting and deployment guidance; hosted GPU/API usage may incur cost. | Existing local/on-demand workflow boundary only; no cloud API, GPU job or new provider without explicit permission. |
| 8 | Remotion — [Studio](https://convert.remotion.dev/docs/your-first-video) and [rendering](https://www.remotion.dev/docs/render) | Programmatic video compositions, interactive preview and CLI/server rendering. | Studio preview, timeline/editor starter, render dialog/CLI selection. | Render docs explain non-interactive CLI failures and available composition reporting; separate server-rendering path. | Reference for preview/render state separation; no new runtime dependency added. |
| 9 | Kdenlive — [timeline](https://docs.kdenlive.org/en/user_interface/timeline.html), [proxy settings](https://docs.kdenlive.org/en/project_and_asset_management/project_settings/proxy_settings.html), [export](https://docs.kdenlive.org/en/exporting.html) | Multi-track timeline, proxy clips, project profiles and final render. | Timeline tracks/ruler/toolbar; per-project proxy settings and profiles; output preset/location. | Proxy generation and export status visible; GPL project, so source is analysis-only unless the user explicitly approves GPL obligations. | Rebuild the needed concepts in existing Kotlin/Media3; no GPL code copy. |
| 10 | DaVinci Resolve — [proxy/cache workflow](https://docs.imaster.org/davinci-resolve-21-manual/part-2-setup-and-workflows/ch.-8-improving-performance%2C-proxies%2C-and-the-render-cache) | Proxy media, optimized media and render cache are distinct playback optimization layers. | Playback render-cache modes and delivery proxy selection. | Cache invalidation on edit and missing-media indicators documented. Proprietary software; docs-only inspection. | Add explicit proxy/cache state and output-source verification to JARVIS editor. |

## Public RSS candidates reviewed for Daily News

| Source | Public feed evidence | Use decision |
|---|---|---|
| BBC Tamil | [RSS feed listing](https://www.arcadiagames.net/discover/b14d195f3b/bbctamil-com) identifies `https://feeds.bbci.co.uk/tamil/rss.xml`. | Initial candidate; Tamil-language headlines/summaries. |
| Hindu Tamil | [RSS feed listing](https://feeder.co/discover/742ba76b2d/hindutamil-in) identifies `https://www.hindutamil.in/stories.rss`. | Initial candidate; Tamil-language headlines/summaries. |
| PIB | [Official RSS page](https://www.pib.gov.in/ViewRss.aspx?lang=1&reg=1). | Reviewed; not initial digest source because Tamil summary requirement and language/feed mapping need further verification. |
| NASA | [Official RSS page](https://www.nasa.gov/rss-feeds/). | Reviewed; English-language feed, not initial Tamil digest source. |
| JPL | [Official RSS page](https://www.jpl.nasa.gov/rss/). | Reviewed; English-language feed, not initial Tamil digest source. |
| UN News | [Public feed listing](https://feeder.co/discover/ab2a28f36f/news-un-org-en). | Reviewed; English-language feed, not initial Tamil digest source. |
| BBC Technology | [BBC technology RSS endpoint](https://feeds.bbci.co.uk/news/technology/rss.xml). | Reviewed; English-language feed, not initial Tamil digest source. |
| BBC World | [BBC world RSS endpoint](https://feeds.bbci.co.uk/news/world/rss.xml). | Reviewed; English-language feed, not initial Tamil digest source. |
| The Hindu Tamil Nadu | [Feed directory](https://feeder.co/knowledge-base/rss-content/the-hindu-rss-feeds/). | Reviewed; public RSS candidate, not enabled until exact Tamil text and endpoint behaviour are verified. |
| NASA Technology | [NASA RSS directory](https://www.nasa.gov/rss-feeds/). | Reviewed; English-language feed, not initial Tamil digest source. |

**Verification limitation:** RSS endpoints were not reliably renderable through the web reader during this inspection. Source directories and official feed pages identify the endpoints; the app must still validate HTTP status, content type, final host, XML shape and size at runtime. A feed is not called “working” until a real fetch succeeds in the worker/phone test.

## Licensing and reuse rule

- No source code from the alternatives above was copied or modified.
- MIT/Apache candidates may be considered only after exact-revision and transitive-dependency review; retain required copyright and licence notices if code is ever reused.
- Kdenlive/Blender/Natron and other GPL-family sources remain analysis-only unless the user explicitly approves the licence obligations.
- Proprietary products are reference-only; no decompilation or private API automation.
- No new dependency, plugin, paid API, cloud GPU, or external account is introduced by this research.
