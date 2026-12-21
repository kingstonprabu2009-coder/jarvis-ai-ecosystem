# Motion Graphics Foundation

**Status:** Existing implementation documented retrospectively; no reimplementation planned.
**Branch:** `ui-auth-cloud-smoke`
**Verification rule:** Android JVM tests only through GitHub CI. No Termux Gradle, emulator, instrumentation, ADB or intermediate APK.

## Scope already present in source

- Seven editable templates: cinematic opening, kinetic title, outline title, lower third, feature callout, glass HUD label and end card.
- Deterministic timeline pack builder: opening, up to six supplied callouts and end card; no generated facts or remote model required.
- Bounded animation state for fade/pop/bounce/zoom/slide variants; normalized position and font-scale validation.
- Compose editor controls for insertion, text, subtitle, duration, position, size, animation and removal.
- Preview overlay and Media3 export overlay share the same motion-graphic timing model.
- Split operation clips/shifts graphic timing across the two resulting clips.
- Project JSON persistence stores the editable layer properties; legacy projects default to an empty layer list.
- Per-clip limit of eight layers to bound bitmap/overlay work.

## Alternatives inspected before the existing implementation

The repository's `docs/ALTERNATIVES.md` editing/toolchain review and `docs/research/remaining-features-alternatives-2026-12-21.md` were used as the source-level alternatives record. They cover Media3 Transformer, FFmpeg, OpenGL ES/GLSL, Natron, Blender, Kdenlive/MLT, Frei0r/LADSPA, MoviePy, Remotion, ComfyUI and DaVinci Resolve, including workflow/runtime, UI/settings, documented failure behaviour and licence boundaries. The review is documentation/source inspection, not hands-on installation or phone testing.

Decision: retain native Kotlin/Compose + Media3. No new dependency or third-party source was added. GPL-family projects remain analysis-only unless separately approved; proprietary apps are documentation-only and were not decompiled.

## Safety and data boundaries

- Local project data only; no cloud upload, paid API, plugin or background GPU job.
- Use only user-supplied title/callout text; do not invent product claims.
- Original source media remains untouched.
- Banking/OTP policy is unrelated to editing and remains unchanged.

## Acceptance criteria

- All seven templates validate and can be edited.
- Pack ordering, timing bounds and six-callout limit are deterministic.
- Invalid type, timing, position and scale are rejected.
- Animation is invisible outside its time range and remains within bounded scale/alpha.
- Split preserves only the correct layer interval on each side.
- Save/restore preserves layer properties and old projects remain readable.
- Preview and export use the same timeline state.
- JVM tests pass in CI. Physical-device preview, readability, frame pacing and rendered output remain separate device acceptance items.

## Verification record

- Source tests include template validation, pack ordering/callout cap, animation bounds and timeline split.
- Latest completed Android CI: run `50787300629`, Android build/unit-test job PASS. This run is after the motion-graphics source commits. The motion-graphics source tests were included in the suite; no phone export/visual QA was performed.
- Physical phone preview/export, output playback, GPU/memory behaviour and visual QA: NOT TESTED.
