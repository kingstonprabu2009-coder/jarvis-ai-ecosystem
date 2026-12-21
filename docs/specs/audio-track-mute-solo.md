# Audio Track Mute / Solo Controls

**Status:** Approved by the user's project-wide instruction to proceed without per-spec approval.
**Branch:** `ui-auth-cloud-smoke`
**Scope:** Native local editor only; no new dependency, provider, plugin, cloud service, or external account.

## Goal

Give every imported SFX/music/voiceover audio track explicit MUTE and SOLO controls. The state must affect the exported mix, survive project save/load, and remain safe for old project files.

## Alternatives

Ten alternatives and their working models, UI/settings, failure behavior, and licence boundaries are recorded in `docs/AUDIO_MIX_MUTE_SOLO_ALTERNATIVES_2026-12-21.md`. GPL-family code is analysis-only. No upstream code will be copied.

## Requirements

1. Every audio track exposes MUTE and SOLO controls beside its existing gain/fade settings.
2. With no soloed tracks, every unmuted track is rendered.
3. With one or more soloed tracks, only soloed and unmuted tracks are rendered.
4. MUTE always wins over SOLO. A muted track never renders, even if its SOLO flag is also set.
5. Multiple soloed tracks are additive; do not silently switch to exclusive-solo behavior.
6. Track state is project data and persists in local edit-project save/render snapshots.
7. Older projects missing these fields load with both values false.
8. If the user mutes all tracks or solos only muted tracks, render silence for the SFX/music/voiceover layer; do not silently re-enable a track.
9. Headroom normalization is calculated only across audible tracks; track gain/fades remain unchanged.
10. The existing legacy SFX URI list still maps to its legacy track and defaults to unmuted/not-soloed.
11. UI clearly labels that MUTE/SOLO affect export mix; real-time audio preview is not claimed unless an existing preview path is proven.
12. No new permissions, network calls, background work, paid APIs, or automatic publishing.

## Implementation plan

- Extend `AudioTrack` with backward-compatible `muted` and `soloed` flags.
- Add a pure `AudioTrackPlanner.audibleTracks` selection policy.
- Use audible tracks for Media3 export and gain/headroom planning, but keep all tracks visible/editable in the UI.
- Persist flags in `EditProjectStore`; absent JSON keys default to false.
- Add MUTE / SOLO controls and a clear-solo action in the existing per-track editor card.
- Add JVM tests for no-solo, single/multiple-solo, mute-wins, all-muted, and headroom behavior.
- Compare code against this spec, run the feature's allowed GitHub CI budget, and record phone playback/export as NOT TESTED until user testing.

## Acceptance

- MUTE removes only that track from the final audio mix.
- SOLO isolates the selected track(s); additive solo is deterministic.
- MUTE overrides SOLO.
- Save/load and render snapshot preserve both flags; old projects remain audible by default.
- Export headroom is recalculated from audible tracks only.
- Existing tests remain intact; new JVM tests pass in GitHub CI.
- No APK build until all remaining project work is complete.
