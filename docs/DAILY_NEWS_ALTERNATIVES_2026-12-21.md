# Daily News / RSS Alternatives Review — 2026-12-21

Purpose: source, working model, UI/settings, and documented failure behavior were inspected before continuing the local Daily News implementation. This was source/documentation review only; none of these products was installed or run on the target phone.

## Alternatives inspected

| # | Alternative / source | Licence / access | Working model | UI and settings observed | Failure handling / limits |
|---|---|---|---|---|---|
| 1 | [Feeder](https://github.com/spacecowboy/Feeder) and [F-Droid listing](https://f-droid.org/packages/com.nononsenseapps.feeder/) | GPL-3.0-only | Native Android RSS/Atom/JSONFeed reader; local storage, background sync and offline reading. | Material UI, notifications, OPML import/export, feed list and article reader. | Release notes report bug/performance fixes; README does not define a per-feed retry contract. GPL: analysis only; no code reuse. |
| 2 | [Read You](https://github.com/ReadYouApp/ReadYou) | GPL-3.0 | Native Jetpack Compose RSS reader; feed subscription and article sync. | Material You UI, feed groups, unread/starred filters, search, localization, OPML import/export and update notifications. | Nightly builds are explicitly described as potentially unstable; no source reuse because GPL. |
| 3 | [Capy Reader](https://github.com/jocmp/capyreader) and [F-Droid release notes](https://f-droid.org/packages/com.capyreader.app/) | GPL-3.0-only | Android reader with local feeds or optional Feedbin/FreshRSS/Miniflux backends. | Refresh/notification controls under Settings > General > Refresh; selectable feeds, article search, full-content mode, dark mode, OPML. | Public release notes identify and fix navigation crashes and notification/browser-setting defects; vendor-specific background scheduling can delay refresh. GPL: analysis only. |
| 4 | [FreshRSS](https://github.com/FreshRSS/FreshRSS) and [manual](https://freshrss.github.io/FreshRSS/en/) | AGPL-3.0 | Self-hosted server aggregator; RSS/Atom, WebSub, API and CLI. | Responsive web interface, categories, filters/search, themes, extensions, OPML import/export and server config. | Server logs and configuration support diagnosis; feed date vs receive-time distinction can affect ordering. Requires hosting/browser and is not selected. AGPL: analysis only. |
| 5 | [Miniflux](https://github.com/miniflux/v2) [polling configuration](https://miniflux.app/miniflux.1.html) | Apache-2.0 (repository licence) | Self-hosted feed polling worker; round-robin or entry-frequency scheduler, bounded batch and per-host concurrency. | Configurable polling interval, host concurrency, API keys and clients; settings are primarily server configuration/API. | Parsing error limit can stop polling a feed after repeated failures; documented issue notes no sophisticated exponential backoff. No server deployment or dependency added. |
| 6 | [Tiny Tiny RSS](https://github.com/tt-rss/tt-rss) | GPL-3.0 | Self-hosted web RSS/Atom aggregator with update daemon, API and plugins. | Folder hierarchy, filters, themes, OPML, keyboard shortcuts and article view. | Feed deduplication and filters are built in; installation docs warn self-built deployment may be best-effort. GPL: analysis only. |
| 7 | [NewsBlur](https://github.com/samuelclay/NewsBlur) and [FAQ](https://www.newsblur.com/faq) | MIT source; hosted free tier is limited | RSS reader with real-time story updates, optional hosted or self-hosted operation, user-trained story filters. | Feed subscriptions, original-site view, training/highlight/hide, search and cross-device apps. | Feed update failures/recovery details are not fully specified in the inspected public FAQ; hosted free tier limits subscriptions. No hosted account or learning integration used. |
| 8 | [RSS Guard](https://github.com/martinrotter/rssguard) and [docs](https://rssguard.readthedocs.io/en/stable/downloads.html) | GPL-3.0 | Desktop feed reader for RSS/Atom/JSON and multiple web feed services. | Reader, feed/service configuration, selectable web/text article viewer and desktop settings. | Docs distinguish a lighter text viewer when the web viewer is unsuitable and recommend trusted release sources; not an Android runtime fit. GPL: analysis only. |
| 9 | [RSSHub](https://github.com/DIYgod/RSSHub) | AGPL-3.0 | Server-side route generator that converts supported public sources into RSS; not a reader. | Route documentation and deploy/configuration surfaces; broad route catalog. | Route availability and source-site changes can break individual routes; it adds an unnecessary server dependency for the allowlisted RSS feeds. AGPL: analysis only. |
| 10 | [Inoreader Rules](https://www.inoreader.com/features/rules) | Proprietary hosted service; some rules are Pro/Team gated | Hosted feed automation applies triggers/conditions/actions to new items. | Rule builder supports folders/feeds, keyword/language/URL conditions, tags, read-later, notifications and forwarding. | Rules and actions are plan-gated; relies on an external account/service, so it is not selected. No account or integration used. |

## Decision for JARVIS

- Keep the native, local-first Android implementation; do not add a feed-reader SDK, hosted aggregator, account, plugin, or paid API.
- Fetch only allowlisted, public, unauthenticated RSS endpoints. Never fetch login pages, browser history, private feeds, or personal data.
- Use WorkManager constraints for network type, battery-not-low, charging and idle conditions; Android documents that constraints defer work until suitable conditions and stop/retry a worker if constraints become unmet.
- A single feed failure must not suppress other feeds. Bound response bytes, timeouts, item count and retry attempts; retain last-known items and record a neutral status.
- Do not open a browser or foreground UI during collection. Source links are user-invoked only.
- Keep collection separate from memory/learning/settings. No page text is an instruction; only explicit app policy and user settings govern execution.
- Use a silent, low-priority notification to avoid interrupting active phone use. Digest stays available in-app/hologram when notifications are disabled.
- Preserve the current 14-day retention and 200-item cap; deduplicate by canonical URL.

## Inspection boundary

This is not a live install, phone test, or proof of vendor behavior on JARVIS's target device. GPL/AGPL projects were inspected only; no code was copied, modified, linked, or added as a dependency. Apache/MIT labels are recorded from the cited upstream repository/listing and must be rechecked at an exact commit before any future reuse. No new dependency is approved by this review.

## Sources

- Feeder: https://f-droid.org/packages/com.nononsenseapps.feeder/
- Read You: https://f-droid.org/en/packages/me.ash.reader/
- Capy Reader: https://f-droid.org/en/packages/com.capyreader.app/
- FreshRSS: https://github.com/FreshRSS/FreshRSS
- Miniflux: https://miniflux.app/miniflux.1.html
- Tiny Tiny RSS: https://tt-rss.org/
- NewsBlur: https://www.newsblur.com/faq
- RSS Guard: https://rssguard.readthedocs.io/en/stable/downloads.html
- RSSHub: https://github.com/DIYgod/RSSHub
- Inoreader: https://www.inoreader.com/features/rules
- Android WorkManager constraints: https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work
