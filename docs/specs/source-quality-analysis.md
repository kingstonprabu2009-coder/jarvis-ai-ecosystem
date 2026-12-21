# Local Source Quality Analysis — Blur and Repeated-Frame Review

**Status:** Implementation in source; GitHub CI verification pending. Phone performance and candidate quality remain NOT TESTED.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM tests through GitHub CI only. No Termux Gradle, emulator, instrumentation, ADB or APK build.

## Goal

Extend the existing local source-analysis report with conservative blur-risk and repeated-frame candidates. Results are advisory; the app must never delete, trim, reorder or publish source media automatically.

## Alternatives inspected

See `docs/SOURCE_QUALITY_ANALYSIS_ALTERNATIVES_2026-12-21.md`. Ten alternatives were compared for source, working model, UI/settings, failure handling and licence: Android MediaMetadataRetriever, FFmpeg, PySceneDetect, OpenCV focus metrics, GStreamer, DaVinci Resolve, Kdenlive, Shotcut, Blender VSE and MoviePy. GPL-family tools are analysis-only; proprietary apps were not decompiled. No code is copied and no new dependency/runtime is added.

## Requirements

1. Reuse the existing decoded/scaled frames in `ReferenceVideoAnalyzer`; do not add a second full decode pass.
2. Compute a bounded Laplacian-variance sharpness score from grayscale/luma pixels. Compare a frame against the clip's own score distribution; do not apply one universal threshold across all media.
3. Compute a 64-bit difference hash from the same sampled luma frame and compare adjacent timestamps for repeated-frame candidates.
4. Report timestamp, duration/range, score and confidence for each candidate. Distinguish `BLUR_RISK` from `REPEATED_FRAME_CANDIDATE`.
5. Low-texture scenes, darkness, noise, compression, static shots, fades and camera movement can create false positives. Show these limitations in the UI and retain manual review.
6. Never automatically delete, trim, split, reorder, alter or export a source based on a quality flag.
7. Keep analysis local, bounded and cancellable; reuse the existing profile cache and preserve old cache compatibility with empty quality flags.
8. No new dependency, native binary, external plugin, account, permission, network call, cloud upload or paid API.
9. Preserve existing scene detection, BPM analysis, captions, motion analysis and project data.
10. Banking/credential safety policies remain unchanged.

## Implementation plan

- Extend `VideoFrameSignature` with sharpness score and perceptual hash, keeping defaults for existing tests/callers.
- Add pure `FrameQualityAnalyzer` functions for Laplacian variance, dHash and adjacent-frame candidate grouping.
- Add `VideoQualityFlag` and a backward-compatible `qualityFlags` field to `VideoStyleProfile`; serialize/cache it with a version bump and tolerate older cache entries.
- Add a small review section in the existing Analyze Source UI showing candidates and explicit confidence/limitations.
- Add JVM tests for sharp vs flat synthetic frames, identical/near-identical hashes, threshold bounds, empty input and legacy profile decoding.
- Verify against this spec, run the feature's allowed GitHub CI budget, and record real-device decoder/performance checks as NOT TESTED until phone testing.

## Acceptance criteria

- Sharpness and duplicate candidates are deterministic for fixed test frames.
- Low-texture/static content is not described as confirmed blur or duplicate footage.
- Existing scene/BPM results and cached profiles remain compatible.
- Analysis stays local and bounded; source files are unchanged.
- All JVM tests pass in CI. Actual phone analysis speed, heat, memory and candidate quality remain NOT TESTED until device testing.

## Out of scope

Automatic correction/deletion, optical-flow stabilization, object tracking, OCR/transcription, AI upscaling, deblurring, cloud analysis and render-worker processing.
