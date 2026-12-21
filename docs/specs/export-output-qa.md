# Post-Export Decode and Stream QA

**Status:** Implementation in source; GitHub CI verification pending. Device codec compatibility remains NOT TESTED.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM tests through GitHub CI only. No Termux Gradle, emulator, instrumentation, ADB or APK build.

## Goal

Strengthen the existing export finalization check so a file is not published merely because it has a non-zero size and plausible metadata. Verify the expected video/audio streams and decode a small bounded set of representative video frames.

## Alternatives inspected

See `docs/EXPORT_QA_ALTERNATIVES_2026-12-21.md`. Ten approaches were compared for source, working model, UI/settings, failure handling and licence: Android MediaMetadataRetriever, MediaExtractor/MediaCodec, Media3 Transformer, FFmpeg/ffprobe, GStreamer, MediaInfo, PyAV, DaVinci Resolve, Adobe Premiere Pro and Shotcut/Kdenlive. GPL-family and proprietary tools are analysis-only; no closed application was decompiled and no external code or binary is added.

## Requirements

1. Reuse the existing `verifyOutput` finalization path and `MediaExtractor` metadata scan.
2. Verify a video track exists and preserve existing width, height, duration and frame-rate checks.
3. Require an audio track when at least one audible SFX track is included in the composition. Source audio may legitimately be absent in silent source clips; when source audio is unmuted, report track presence but do not hard-fail solely because a source clip has no audio stream.
4. Decode representative scaled video frames at start, midpoint and near-end timestamps, deduplicating timestamps for very short clips. Release every bitmap and retriever on all paths.
5. Bound memory by using 64×36 samples on supported API levels; use a safe platform fallback where scaled decode is unavailable.
6. If no representative frame can be decoded, or an expected audio track is absent, fail verification and do not publish the file.
7. Report decoded sample count and audio-track presence in the export completion message.
8. Do not claim full-file decode, audio loudness, lip-sync, colour fidelity, visual correctness or device playback from these checks.
9. Preserve export cancellation, thermal/memory safety, journal recovery and source-file integrity.
10. No new dependency, native binary, external plugin, cloud upload, paid API, permission or account.

## Implementation plan

- Add a pure `ExportOutputQaPolicy` for expected-audio determination, bounded sample timestamps and validation decisions.
- Extend `VideoOutputCheck` with decoded sample count and audio-track presence.
- Decode samples with the existing `MediaMetadataRetriever`; recycle all bitmaps in `finally` paths.
- Reuse the `MediaExtractor` track scan and compare actual audio presence with the composition expectation.
- Add JVM tests for sample timestamps, short clips, optional audio, required audio and missing decoded samples.
- Verify in GitHub CI; actual device codec compatibility and export playback remain NOT TESTED until phone testing.

## Acceptance criteria

- Missing video track, absent expected audio track or zero decodable frame samples prevents publication.
- Muted/no-audio projects can still pass without an audio track.
- Short clips do not request duplicate sample timestamps.
- Existing export safety, journal and cancellation behavior remains intact.
- All JVM tests pass in CI. Full playback and audio quality remain NOT TESTED until ADB/phone testing.

## Out of scope

Full-file decoding, audio sample/loudness analysis, black-frame rejection, freeze detection, lip-sync, colour grading fidelity, cloud rendering and automatic repair.
