# Audio Track Fade-In / Fade-Out Controls

**Status:** Approved by user request for implementation without per-spec approval.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM unit tests through GitHub Actions only; no Termux Gradle, emulator, instrumentation, ADB or APK build.

## Goal
Add audible per-track/per-clip fade-in and fade-out to the existing Media3 SFX audio-track mixer.

## Alternatives inspected

The existing alternatives review in `docs/research/remaining-features-alternatives-2026-12-21.md` covers Media3 Transformer, FFmpeg, Remotion, Kdenlive, DaVinci Resolve and other editing pipelines, including processing model, source/licence, UI/settings and failure handling. Existing `AudioTrack`, `AudioTrackPlanner`, `VideoEditor` and `EditProjectStore` were inspected. Use the current Media3 `AudioProcessor` pipeline only; no copied upstream code and no new dependency.

## Requirements

1. Add per-audio-track fade-in and fade-out controls, each bounded to 0–5000 ms.
2. Apply the envelope independently to every clip in the audio track during Media3 export.
3. Support PCM 16-bit and PCM float; unsupported audio formats fail safely rather than silently claiming a fade was applied.
4. If source duration metadata is unavailable, fade-in still applies and fade-out is skipped with a clear render warning.
5. Preserve existing track gain and `AudioTrackPlanner.safeMixGains` headroom normalization.
6. Persist fade settings in the edit project; old project files default to zero fades.
7. No auto-ducking or loudness-normalization claim. Those remain separate gaps.
8. No new permissions, network, cloud, paid API or external plugin.

## Implementation plan

- Add pure `AudioEnvelopePlanner` for bounded fade timing and gain curves.
- Add a Media3 `AudioProcessor` that multiplies PCM samples by the envelope using frame time.
- Add `fadeInMs` / `fadeOutMs` to `AudioTrack` with backward-compatible defaults.
- Persist settings in `EditProjectStore`.
- Add per-track fade sliders and clear duration/volume labels in the editor UI.
- Add JVM tests for fade curves and bounds.
- Run approved GitHub CI and compare implementation with this spec.

## Acceptance criteria

- Fade sliders update the saved project.
- Export applies fade-in/out to each selected audio clip while preserving track gain/headroom.
- Old projects load with no fade.
- Unsupported format/duration metadata failures are reported honestly.
- JVM tests pass in CI. Actual audible output and phone export remain NOT TESTED until user testing.

## Permissions

- Existing user-selected audio document access only. No new permission.

## Out of scope

- Automatic speech/music ducking, LUFS loudness normalization, noise reduction, voice isolation and beat detection.

## Verification record

- Per-track fade controls, persisted settings, Media3 PCM envelope processor and JVM tests implemented; GitHub CI verification pending.
- Actual audible output, metadata edge cases and physical-phone export: NOT TESTED.

## Verification record

- Per-track/per-clip fade controls, PCM envelope processor, persistence and JVM tests implemented; GitHub CI verification pending. Actual audible output and phone export remain NOT TESTED.
