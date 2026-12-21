# Audio Track Mute / Solo Controls

**Status:** Implemented in source; GitHub CI verification pending.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM tests through GitHub CI only. No Termux Gradle, emulator, instrumentation, ADB or APK build.

## Alternatives inspected

Ten alternatives and their source, working model, UI/settings, failure handling and licence boundary are recorded in `docs/AUDIO_MIX_MUTE_SOLO_ALTERNATIVES_2026-12-21.md`. No proprietary application was decompiled. GPL-family source remains analysis-only unless separately approved.

Decision: retain the existing native Media3 audio sequence and project model; no dependency or external plugin.

## Requirements

1. Each SFX/audio track exposes independent Mute and Solo toggles.
2. Mute always wins, including when the same track is soloed.
3. If one or more tracks are soloed, only unmuted soloed tracks are included in export; multiple solo tracks are additive.
4. If no track is soloed, every unmuted track is included.
5. Master headroom normalization is calculated only across audible tracks.
6. Persist mute/solo state in the local edit project. Legacy projects default both flags to false.
7. Removing a track or restoring an older project must not leave stale solo state; provide a clear-all-solo action.
8. If all tracks are muted or only muted tracks are soloed, the exported audio layer is silent; do not silently re-enable a track.
9. No automatic preview-audio parity claim: current preview does not mix SFX tracks. UI must clearly state that these switches affect export audio until preview mixing is implemented.
10. Original audio/media files remain unchanged; no network, cloud, paid API, new permission or external plugin.
11. Banking and credential protections remain unchanged.

## Implementation plan

- Retain the existing `AudioTrack.muted` / `soloed` fields and pure `AudioTrackPlanner.audibleTracks` policy.
- Wire explicit MUTE/UNMUTE and SOLO/UNSOLO controls in each track card.
- Keep project persistence and export filtering in the existing store/export path.
- Add or retain JVM tests for no-solo, multi-solo, mute precedence, muted-solo, all-muted and audible-only headroom.
- Provide a clear-all-solo action without deleting or detaching any track.

## Acceptance criteria

- UI toggles update the corresponding track only and save through the existing project update path.
- Export includes only audible tracks and normalizes headroom from those tracks.
- Mute wins over Solo; multiple solo tracks play together.
- Legacy projects load with both flags false.
- JVM tests pass in CI. Physical-phone editor interaction and audible export remain NOT TESTED until user testing.

## Verification record

- Model flags, JSON persistence, audible-track export filtering, audible-only headroom, MUTE/SOLO UI and CLEAR SOLO action are implemented in source.
- JVM tests cover no-solo, additive multi-solo, mute precedence, muted-solo, all-muted and audible-only headroom.
- SFX preview audio mixing remains NOT IMPLEMENTED; UI states that the switches affect export only.
- GitHub CI verification for this change: PENDING.
- Physical-phone interaction and audible export: NOT TESTED.
