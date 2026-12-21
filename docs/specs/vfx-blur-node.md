# VFX Gaussian Blur Node

**Status:** Implementation in source; GitHub CI verification pending. GPU render and phone performance remain NOT TESTED.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM tests through GitHub CI only. No Termux Gradle, emulator, instrumentation, ADB or intermediate APK.

## Goal

Make the existing `VfxNodeType.BLUR` graph node exportable through the Media3 effect already used by the app.

## Alternatives inspected

See `docs/VFX_BLUR_ALTERNATIVES_2026-12-21.md`. Ten approaches were compared for source, working model, UI/settings, failure handling and licence: Media3 GaussianBlur, Media3 GaussianBlurWithFrameOverlaid, FFmpeg gblur, OpenGL ES/GLSL, Kdenlive/MLT, Blender compositor, Natron, DaVinci Resolve, Remotion and MoviePy. GPL-family projects are analysis-only; proprietary apps were not decompiled. No source code is copied and no dependency is added.

## Requirements

1. Use the existing Media3 `GaussianBlur` effect; do not add a new dependency or custom shader.
2. A blur node uses a finite `sigma` in the inclusive range 0.5–16 px; default is 4 px.
3. Missing sigma loads as 4 px for legacy graphs. NaN, infinity and out-of-range values are rejected or normalized before Media3 construction.
4. `VfxGraphRuntime.validate` continues to enforce node budget, graph shape, IDs, acyclic order and parameter bounds.
5. `VfxGraphRuntime.exportability` accepts a valid blur graph; `executeScalar` remains null for blur because a scalar signal cannot model spatial convolution.
6. Add an editor UI action to append a blur graph and a bounded slider to adjust its sigma without deleting existing color/transform graphs.
7. The export adapter applies blur in graph dependency order. It does not claim live preview parity; the UI must say export-only until preview supports the same effect.
8. Export failure must propagate through the existing verification/error path; no silent no-op for an unsupported graph.
9. Source media remains unchanged. No auto-publish, cloud upload, paid API, plugin, account, new permission or external worker.
10. Banking/credential safety policies remain unchanged.

## Implementation plan

- Add `normalizedBlurSigma`, `blurGraph` and `withBlur` helpers to `VfxGraphRuntime`.
- Validate blur sigma and keep existing graph validation behavior for other node types.
- Add `GaussianBlur` to the Media3 effect list for `VfxNodeType.BLUR`.
- Add an `ADD BLUR` action and sigma slider to the existing VFX graph panel, preserving all other graphs.
- Add JVM tests for default/clamped sigma, invalid values, graph insertion/update, exportability and existing graph validation.
- Verify through GitHub CI; actual GPU output, thermal behavior and preview parity remain NOT TESTED until phone testing.

## Acceptance criteria

- Valid blur graphs pass exportability and produce a Media3 blur effect.
- Invalid sigma values cannot reach Media3.
- Existing color/transform graph behavior and persistence remain intact.
- The UI labels blur as export-only and never claims preview parity.
- All JVM tests pass in CI. Actual rendered appearance and device performance remain NOT TESTED until phone testing.
