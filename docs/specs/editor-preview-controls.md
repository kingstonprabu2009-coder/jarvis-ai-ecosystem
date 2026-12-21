# Precision Editor Preview Controls

**Status:** Implemented in source; GitHub CI verification pending.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM tests through GitHub CI only; no Termux Gradle, emulator, instrumentation or APK until all requested work is complete.

## Goal

Make the existing Media3 multi-clip preview precise enough for frame-accurate review without replacing the current editor/player or introducing a second playback runtime.

## Existing source baseline

- `HardwareVideoTimelinePreview` owns one ExoPlayer and a `PlayerView` for the ordered main clips.
- Player position is observed and fed into the clip editor as the split playhead.
- Existing clip-level trim, split, reorder, captions, motion graphics and transitions are already present.
- Current preview relies mainly on the default PlayerView controls; there is no explicit JARVIS frame-step/scrub contract or safe-area guide toggle.
- SFX tracks are rendered by the export path but are not mixed into the current preview player. Do not claim preview audio parity until that gap is addressed.

## Alternatives inspected

Use the source-level comparisons in `docs/ALTERNATIVES.md`, `docs/research/remaining-features-alternatives-2026-12-21.md`, and `docs/JARVIS_PRO_EDITOR_VFX_SKILL_LIBRARY.md`. The ten-plus inspected candidates include AndroidX Media3/ExoPlayer, FFmpeg, Remotion Studio, Kdenlive/MLT, DaVinci Resolve, Natron, Blender, MoviePy, ComfyUI and OpenGL ES/GLSL. Review covered source/docs, working model, timeline/preview UI, settings, render/cache or failure handling, and licence. This is not hands-on runtime testing. No proprietary app is decompiled; GPL-family code remains analysis-only without explicit licence approval.

## Requirements

1. Add explicit play/pause and scrub controls for the current clip while preserving the existing PlayerView controller.
2. Add previous-frame and next-frame controls using a configurable frame-rate basis; default to 30 fps until source metadata provides a verified rate.
3. Clamp seeks to the active clip's valid clipped duration and reject unknown/invalid positions.
4. Keep the split playhead synchronized with the actual player position; seek and frame-step must update the existing split target.
5. Add a safe-area overlay toggle for portrait and landscape composition guides. Guides are preview-only and must never be included in export.
6. Expose current clip index, source position and total/clip duration when known. Unknown duration must be shown as unknown, not fabricated.
7. Handle player buffering, error, empty timeline, source replacement and disposal without stale callbacks or leaked player instances.
8. Keep all operations local. No new dependency, permission, account, plugin, paid API or cloud processing.
9. Do not claim SFX preview, waveform display, audio mute/solo parity, proxy rendering or exact frame accuracy until implemented and separately verified.
10. Preserve banking/credential blocks and all existing app safety gates unchanged.

## Implementation plan

- Add a pure preview-seek/frame-step policy with bounded input and JVM tests.
- Wire Compose controls to the existing ExoPlayer instance; do not create another player.
- Add preview-only safe-area guides with an explicit toggle.
- Keep split action bound to the observed playhead and active clip.
- Add tests for zero/unknown duration, clipping boundaries, frame-step clamping and clip changes.

## Acceptance criteria

- Scrub updates ExoPlayer and split playhead consistently.
- Frame-step moves by one frame at the selected frame-rate basis and never leaves the active clip.
- Safe-area guides are visible only in preview and absent from export.
- Buffering/error/empty-source states are visible and recoverable; disposal releases the player.
- All JVM tests pass in CI. Actual seek accuracy, device decoder behaviour and UI responsiveness remain NOT TESTED until user phone testing.

## Out of scope

- SFX track preview mixing, waveform editing, multi-camera sync, proxy generation, color scopes, stabilization, denoise, tracking, roto, chroma key, 3D VFX and render-worker provisioning.

## Implementation record

- Existing ExoPlayer instance now exposes explicit scrub, play/pause, start, previous-frame and next-frame controls.
- Frame step uses a bounded 30 fps default until a verified source frame rate is available.
- Safe-area guide overlays are preview-only and are not part of Media3 export.
- Player duration/error state is surfaced; unknown duration disables seek/frame controls rather than guessing.
- Pure `EditorPreviewPolicy` JVM tests were added. GitHub CI verification: PENDING.
- Physical-device seek precision, decoder behavior and responsiveness: NOT TESTED.
