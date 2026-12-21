# Post-Gain Audio Peak and RMS Meter

**Status:** Implementation in source; GitHub CI verification pending. Device audio playback remains NOT TESTED.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM tests through GitHub CI only. No Termux Gradle, emulator, instrumentation, ADB or APK build.

## Goal

Report honest per-track pre-mix sample peak and RMS after track gain and fade processing, without changing the PCM passed to the encoder.

## Alternatives inspected

See `docs/AUDIO_LEVEL_METER_ALTERNATIVES_2026-12-21.md`. Ten approaches were compared for source, working model, UI/settings, failure handling and licence: FFmpeg astats/ebur128, GStreamer level, Audacity, Ardour, DaVinci Resolve Fairlight, Adobe Premiere Pro, REAPER, AndroidX Media3 AudioProcessor, Kdenlive and Shotcut. GPL-family tools are analysis-only; proprietary apps were not decompiled. No source code is copied and no new dependency is added.

## Requirements

1. Add a pass-through `AudioProcessor` for PCM 16-bit and float; copy input samples unchanged into a reusable output buffer so downstream buffer reuse cannot corrupt output.
2. Attach the meter after per-track gain and fade processors so readings describe the actual processed SFX/source-audio path.
3. Collect sample count, absolute sample peak and RMS per track; compute dBFS with a finite floor for silence.
4. Aggregate clip readings by track name; aggregate RMS weighted by sample count and peak as the maximum observed sample peak.
5. Report a near-clipping warning when sample peak reaches the configured conservative threshold (0.99), but never change gain automatically.
6. Label results **sample peak/RMS dBFS**. Never label them LUFS, integrated loudness, loudness range or true peak.
7. Handle mono through 7.1 channel counts, PCM format changes, empty buffers, flush/reset and EOS without changing media output.
8. If a track has no decoded samples, report meter unavailable rather than zero-level audio.
9. Keep results ephemeral and local; no new dependency, permission, network, account, plugin or paid API.
10. Preserve existing mute/solo, gain, pan, fades, export verification and source-media safety.

## Implementation plan

- Add pure `AudioLevelMath` helpers for sample peak/RMS and dBFS conversion.
- Add `AudioLevelMeterProcessor` as a zero-copy pass-through Media3 processor.
- Register one meter per included source-audio segment and SFX clip after gain/fade processors.
- Aggregate per-track metrics in the export completion callback and append a concise report to the existing export status.
- Add JVM tests for PCM16/float, silence, channel alignment, pass-through identity, aggregation and near-clipping threshold.
- Verify through GitHub CI; actual device audio output and subjective listening remain NOT TESTED until phone testing.

## Acceptance criteria

- Output samples are bit-identical before/after the meter processor.
- Peak/RMS and dBFS values match deterministic test buffers.
- Multiple clips aggregate by track correctly; silence is finite and clearly labelled.
- The report does not claim LUFS or true peak and never auto-normalizes.
- All JVM tests pass in CI. Device playback and actual perceived loudness remain NOT TESTED until phone testing.
