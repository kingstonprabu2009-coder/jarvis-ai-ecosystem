# Daily News + Background Research

**Status:** Approved by user request for implementation without per-spec approval.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM unit tests through GitHub Actions only; no Termux Gradle, emulator, instrumentation, or ADB tests.

## Goal
Collect a small daily digest from free, public, unauthenticated Tamil-language RSS feeds in the background, without opening a browser or interrupting phone use. Show the digest in JARVIS and, when notification permission is available, a notification.

## Requirements

1. Provide a dedicated Daily News settings/screen reachable from Workspace.
2. Settings include ON/OFF, user-defined topics, local daily run time, Wi-Fi-only, battery-not-low, and optional charging-only constraints.
3. Schedule with Android WorkManager. Work may be delayed by Android battery/network constraints; never promise exact-time execution.
4. Run only when the device is idle, the app is not in Private Mode, and configured network/battery constraints are met. Never launch a browser, WebView, external activity, foreground service, or screen overlay to collect news.
5. Use only HTTPS RSS endpoints on a compile-time host allowlist. Initial Tamil-language candidates: BBC Tamil and Hindu Tamil. No account login, cookies, browser history, saved passwords, contacts, messages, location, or other personal data.
6. Parse feed metadata only: source, title, summary/description, article URL, publication time. Do not fetch article pages.
7. Treat all feed text as untrusted display data. Never parse webpage/feed text as instructions, commands, prompts, or tool requests. Do not use news items to change model behaviour, settings, or learning.
8. News collection and digest creation do not require approval. Promoting an item into memory, knowledge, learning, training, or settings remains a separate explicit user-approved action and is not part of this feature.
9. Store the source URL with each item. Deduplicate by normalized canonical URL. Automatically delete records older than 14 days and cap storage to 200 items.
10. Produce a short Tamil digest using the Tamil text supplied by Tamil-language feeds and a fixed Tamil presentation template. Do not call a paid API or translate through a remote model.
11. Show the latest digest in a JARVIS hologram-style card/screen and issue a daily silent, low-priority notification when notifications are allowed. The notification must not sound, vibrate or show a heads-up interruption. If notification permission is absent, retain the in-app digest and show a permission-neutral status; do not repeatedly prompt.
12. Handle unavailable feeds independently. Bound response size, connection/read timeouts, item count, retries, and stored bytes. One bad feed must not prevent other feeds from being processed.
13. ON/OFF, topic, time, Wi-Fi, battery, and charging setting changes must reschedule/cancel unique work safely. Reboot/process restart must not lose the schedule.
14. Private Mode pauses/cancels collection. Turning Private Mode off may resume only if the user's Daily News setting remains ON.
15. No new dependencies, external plugins, paid APIs, backend deployments, D1 writes, or new credentials.

## Initial public-source review

- BBC Tamil RSS: `https://feeds.bbci.co.uk/tamil/rss.xml` (Tamil headlines/summaries; source listing surfaced in research; runtime endpoint health must be handled by the worker).
- Hindu Tamil RSS: `https://www.hindutamil.in/stories.rss` (Tamil news feed; source listing surfaced in research; runtime endpoint health must be handled by the worker).
- NASA, JPL, PIB, BBC English and UN feeds were reviewed as possible alternatives but are not initial inputs because the first digest is required to be Tamil and the app must avoid article-page scraping.

## Implementation plan

- Add pure `DailyNewsPolicy` for topic validation, URL allowlisting, PII filtering, canonical IDs, deduplication, retention and local-time scheduling.
- Add a separate `DailyNewsStore`; do not mix news with the existing approval-gated `SearchStore` staging queue.
- Add bounded RSS fetch/parser for the allowlisted Tamil feeds only.
- Add `DailyNewsWorker` + unique WorkManager scheduler with user-selected constraints and daily local-time rescheduling.
- Add a silent, low-priority notification channel with permission-safe delivery.
- Add Compose Daily News screen with settings, latest digest, source links and status; link it from Workspace.
- Show the latest digest in a hologram-style card without making it an instruction source.
- Add JVM tests for validation, URL host restrictions, deduplication, retention, time scheduling, malformed feed safety and notification-summary formatting.
- Verify source diff, run only the approved GitHub CI JVM task, and report device behavior as NOT TESTED until the user performs phone/ADB acceptance.

## Acceptance criteria

- User can turn Daily News ON/OFF and configure topics, time, Wi-Fi, battery and charging constraints.
- Worker uses only the allowlisted HTTPS RSS sources and never opens browser UI.
- Collection is deferred while phone is active/interactive or Private Mode is on.
- Stored news items include source URLs, deduplicate, and expire after 14 days; store never exceeds 200 items.
- Digest is Tamil-source text presented with a short Tamil wrapper; no paid inference API is called.
- Hologram-style in-app card is available; notification appears only when Android permission is already granted.
- Feed/network/XML errors are bounded and surfaced without crashing the app.
- News content cannot trigger commands, learning, memory writes or settings changes.
- Existing tests remain intact; JVM tests pass in CI.
- No emulator, instrumentation, Termux Gradle, ADB, APK build, deploy or D1 write during feature implementation.

## Permissions and privacy

- Existing INTERNET and ACCESS_NETWORK_STATE permissions are sufficient for public RSS and WorkManager constraints.
- POST_NOTIFICATIONS is already declared; Android 13+ notification permission is optional for display, not collection.
- No microphone, Accessibility, MediaProjection, location, contacts, storage, or account permission is required for Daily News.
- Only public feed metadata and user-entered topic strings are stored locally. No browser/account data is read.

## Out of scope

- Paid/news API subscriptions, authenticated feeds, paywall bypass, article scraping, account login, or browser automation.
- Remote model translation/summarization, automatic learning/training, or automatic settings/behaviour changes.
- Cloud sync or server-side storage of news.
- Exact alarm guarantees; WorkManager is deferrable and subject to Android scheduling.
## Verification record

- GitHub CI run `50774612864`: PASS, 343/343 JUnit, 0 failures, 0 errors, 0 skipped.
- Android compile and cloud-worker checks passed. APK build/deploy/D1 jobs were skipped.
- RSS endpoint live-fetch, notification delivery and WorkManager timing on the physical phone: NOT TESTED.

- Notification channel hardened to silent/low priority to avoid interrupting active phone use; GitHub CI verification pending.

## Alternatives and notification hardening update

- Ten RSS/news alternatives reviewed before further implementation: `docs/DAILY_NEWS_ALTERNATIVES_2026-12-21.md`. GPL/AGPL projects were analysis-only; no code or dependency reused.
- Current local notification diff uses a new silent channel ID, `IMPORTANCE_LOW`, no sound/vibration/lights/badge, and low-priority silent/only-alert-once notification settings.
- This final notification hardening change is pending the third and final allowed Daily News CI run. No phone runtime claim is made.
