# Advanced Color Grading — Brightness and Contrast

**Status:** Implemented in source; GitHub CI verification pending.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** GitHub CI only. No Termux Gradle, emulator, instrumentation, ADB or APK build until all requested features are complete.

## Existing source baseline

- Project-level HSL hue/saturation/lightness controls already exist and are persisted.
- Media3 Transformer applies HSL effects during export.
- The preview player does not currently apply the export color grade; UI must not claim preview/export parity.
- Existing Media3 effect dependency provides `Brightness` and `Contrast`; no new dependency is required.

## Alternatives inspected

Ten alternatives were reviewed in `docs/COLOR_GRADING_ALTERNATIVES_2026-12-21.md`: AndroidX Media3, FFmpeg, DaVinci Resolve, Kdenlive, Shotcut, OpenShot, Adobe Premiere, CapCut, Natron and Blender. Public source/API/manual review covered the working model, UI, settings, documented failure behaviour and licence boundary. No proprietary app was decompiled and no upstream code was copied. GPL-family source is analysis-only.

## Requirements

1. Add project-level Exposure (EV), Brightness and Contrast controls alongside existing HSL controls.
2. Exposure uses `[-2.0, +2.0]` stops and maps to an RGB scale of `2^EV`; Brightness and Contrast use finite normalized values in `[-1.0, +1.0]`. Defaults are `0.0` (no effect).
3. Invalid or non-finite stored values normalize to `0.0`; older projects without these keys load as neutral.
4. Persist all three values through normal project save/load and render snapshots.
5. Apply Media3 `RgbAdjustment`, `Brightness` and `Contrast` effects in a deterministic order in the existing export pipeline. Keep HSL controls and existing VFX graphs intact.
6. Include the same parameters in the VFX COLOR node only if the current typed graph can validate and export them without adding arbitrary code or reflection.
7. UI labels and values must be explicit; include a Reset Color action that resets hue, saturation, lightness, exposure, brightness and contrast without changing unrelated project settings.
8. UI must state that these controls affect export; live preview color parity is not implemented by this scope.
9. Preserve original media and project compatibility. No cloud upload, new dependency, permission, external plugin, paid API or automatic publishing.
10. No automatic AI color correction, LUT import, curves, scopes, temperature/tint, lift/gamma/gain or shot matching in this scope.
11. Preserve all existing banking/credential safety blocks and approval policies.

## Implementation plan

- Add a pure `ColorGradePolicy` for finite/clamped brightness and contrast values.
- Add backward-compatible project fields and JSON persistence with neutral defaults.
- Wire existing Media3 `Brightness` and `Contrast` effects into the export chain.
- Add Compose sliders and Reset Color action.
- Add JVM tests for clamp, NaN/infinity, neutral defaults and reset behavior.
- Compare source to this spec, then use the feature's remaining GitHub CI budget.

## Acceptance criteria

- Neutral defaults produce no added effect.
- Brightness and Contrast remain bounded and deterministic.
- Legacy projects load neutral; save/load preserves values.
- Export pipeline uses the existing Media3 Transformer; no new dependency.
- Existing HSL/VFX behavior remains unchanged.
- All JVM tests pass in CI. Physical preview/export visual matching remains NOT TESTED until user phone testing.

## Out of scope / remaining editing gaps

Curves, LUT import, temperature/tint white balance, lift/gamma/gain wheels, waveform/histogram/vectorscope, per-clip grades, shot matching, stabilization, denoise, object tracking, mask/chroma-key, 2.5D/3D VFX and OCR/auto-captioning remain separate tasks.

## Implementation record

- Project model and JSON persistence store exposure EV, brightness and contrast with neutral defaults for legacy projects.
- Export applies Media3 `RgbAdjustment` (2^EV), `Brightness` and `Contrast` before HSL adjustment.
- Compose controls expose bounded sliders and a Reset Color action.
- UI explicitly says live preview color parity is pending; no claim of matching preview output.
- `ColorGradePolicyTest` covers neutral defaults, finite bounds and non-finite input.
- GitHub CI verification: PENDING. Phone export visual QA: NOT TESTED.
