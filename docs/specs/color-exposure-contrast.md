# Export Color Grade: Exposure + Contrast

**Status:** Implemented in the shared color-grade path; GitHub CI verification pending. This spec is folded into `advanced-color-grading.md` and does not define a second contrast control.
**Branch:** `ui-auth-cloud-smoke`
**Alternatives review:** `docs/COLOR_EXPOSURE_CONTRAST_ALTERNATIVES_2026-12-21.md`

## Goal

Extend the existing local HSL color controls with bounded Exposure (EV) and Contrast controls that affect the exported video through the existing AndroidX Media3 Transformer pipeline.

## Requirements

1. Add project-level `exposureEv` with a neutral default of 0 EV and allowed range [-2, +2].
2. Reuse the shared project-level `contrast` control from `advanced-color-grading.md`, with a neutral default of 0 and allowed range [-1, +1]; do not add a second contrast field or effect.
3. Map exposure EV to uniform RGB gain `2^EV` using Media3 `RgbAdjustment`, bounded to [-2, +2] EV to keep gain between 0.25× and 4×.
4. Apply the combined grade in deterministic order: exposure, brightness, contrast, existing HSL.
5. Persist exposure EV, brightness and the shared contrast value in the edit project; old JSON without these keys loads as neutral.
6. Non-finite values resolve to neutral; UI and render paths use the same pure bounded policy.
7. Show the numeric values and neutral reset behavior in the existing color-grade panel.
8. Clearly label the controls EXPORT ONLY because the current ExoPlayer preview does not apply the color-grade effect chain.
9. Do not claim scopes, LUTs, automatic correction, white-balance eyedropper, HDR mastering, or highlight recovery.
10. Preserve source files and keep all edits non-destructive; no new dependency, plugin, API, account, network access, or permission.

## Implementation plan

- Reuse `ColorGradePolicy` for EV, brightness and contrast clamping and EV-to-linear-gain conversion.
- Keep backward-compatible fields in `VideoEditProject` and `EditProjectStore`.
- Apply bounded Media3 effects in `VideoEditor` in exposure → brightness → contrast → HSL order.
- Add Exposure, Brightness and shared Contrast sliders plus explicit EXPORT ONLY note in the editor UI.
- Add JVM tests for neutral defaults, bounds, NaN/infinity fallback and exposure gain values.
- Verify with GitHub CI only; no Termux Gradle, emulator, instrumentation, or APK build.

## Acceptance

- Old projects export with neutral exposure/contrast.
- Exposure EV and contrast values persist across save/load.
- Export uses the same bounded values as the UI and never creates non-finite Media3 parameters.
- Existing HSL, transforms, captions, audio mix and export safety remain unchanged.
- All existing tests remain; new tests pass in CI.
- Actual visual output and phone preview remain NOT TESTED until user phone testing.
