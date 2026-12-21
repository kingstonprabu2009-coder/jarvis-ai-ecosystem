# Per-Track Stereo Balance

**Status:** Implemented in source; GitHub CI verification pending.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM tests through GitHub CI only. No Termux Gradle, emulator, instrumentation, ADB or APK build.

## Alternatives inspected

Ten editor/audio alternatives and their operating models, UI/settings, failure handling and licence boundaries are documented in `docs/AUDIO_MIX_MUTE_SOLO_ALTERNATIVES_2026-12-21.md`: Kdenlive, Ardour, DaVinci Resolve Fairlight, Shotcut, Audacity, OpenShot, Blender, FFmpeg, AndroidX Media3 and CapCut. Public manuals/API/source documentation were reviewed. GPL-family projects are analysis-only; proprietary apps were not decompiled. No upstream code or new dependency is used.

## Goal

Add a local per-track stereo balance control to the existing audio-track editor and Media3 export path.

## Requirements

1. Each audio track has a persisted `pan` value bounded to -1.0 (left) through +1.0 (right), default 0.0 (center).
2. Mono sources remain centered because a single channel has no left/right balance.
3. Stereo and multichannel sources adjust only the first two front channels; center, LFE and surround channels remain unchanged.
4. Apply balance together with existing gain, mute/solo filtering and fade processing in the same Media3 channel-mixing processor.
5. Old project files without a `pan` field load centered; invalid/non-finite values normalize to center.
6. UI shows LEFT / CENTER / RIGHT and explicitly states balance affects export; SFX preview mixing is not claimed.
7. No new dependency, permission, network, cloud service, plugin, paid API or automatic publishing.
8. Preserve original media and all banking/credential protections.

## Implementation plan

- Retain the existing `AudioTrack.pan` field and `AudioTrackPlanner.normalizedPan` / `balanceCoefficients` helpers if they pass review.
- Persist the bounded value in `EditProjectStore`; default old projects to center.
- Apply balance in the existing `ChannelMixingAudioProcessor` matrix alongside track gain.
- Keep the per-track balance slider in the existing editor card.
- JVM tests cover clamp/non-finite values, mono center, stereo left/right extremes and multichannel channel preservation.
- Source wiring applies the balance matrix in the existing Media3 processor alongside gain, fades and mute/solo filtering.
- GitHub CI verification for this change: PENDING; phone playback remains NOT TESTED until user testing.

## Acceptance criteria

- Left/right balance changes the exported first two channels deterministically.
- Mono remains centered; other multichannel channels are not attenuated by balance.
- Project save/load preserves the value and legacy projects default to center.
- Gain, mute/solo and fades continue to work together.
- JVM tests pass in CI; actual audible balance on device remains NOT TESTED.
