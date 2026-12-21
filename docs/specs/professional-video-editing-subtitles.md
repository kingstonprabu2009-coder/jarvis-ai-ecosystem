# Professional Video Editing — SRT Subtitle Workflow

**Status:** Approved by user request for implementation without per-spec approval.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM unit tests through GitHub Actions only; no Termux Gradle, emulator, instrumentation, ADB, or APK build.

## Goal
Add a bounded, non-destructive SRT import/export workflow to the existing clip-local timed-caption editor.

## Alternatives inspected

The cross-feature review in `docs/research/remaining-features-alternatives-2026-12-21.md` covers Remotion, Kdenlive, DaVinci Resolve, ComfyUI, Android Media3 and native Android document pickers, including source/licence, processing model, UI/settings and failure handling. Existing `VideoEditProject`, `TimedCaption`, `VideoEditor`, caption preview/editor, and `EditProjectStore` were inspected. No GPL code is copied and no new dependency is added.

## Requirements

1. Import `.srt` through Android's document picker; do not request broad storage permission.
2. Parse only bounded UTF-8 SRT text: max 500 KB, max 500 cues, max 500 characters per cue, valid increasing timestamps, maximum four-hour cue duration.
3. Strip markup/control characters; imported text is displayed as plain text and is never interpreted as HTML or commands.
4. Import into the selected clip's local timeline. Preserve existing captions; deduplicate identical time/text cues.
5. Show a confirmation dialog before applying parsed captions to the edit project.
6. Export the selected clip's timed captions to a user-chosen `.srt` file through Android's Create Document picker.
7. Malformed files, invalid timestamps, empty cues, size overflow, permission errors or file IO errors must fail clearly without changing the edit project.
8. Preserve edit undo/autosave and existing preview/export rendering; SRT captions must use the same `TimedCaption` pipeline.
9. Keep the workflow local. No OCR, transcription API, cloud upload, paid API, account or plugin.

## Implementation plan

- Add pure `SubtitleSrtCodec` with strict parser, serializer and non-destructive merge.
- Add JVM tests for parsing, timestamps, markup stripping, bounds, invalid input, merge/dedup and round-trip.
- Add per-clip Import SRT / Export SRT controls in `VideoClipEditorCard`.
- Use `OpenDocument` and `CreateDocument` launchers in `MainActivity`; ask for confirmation before applying imported cues.
- Preserve `EditProjectUndoHistory` and autosave through `updateEditProject`.
- Run approved GitHub CI and compare implementation with this spec.

## Acceptance criteria

- User can import valid SRT into a selected clip and review a confirmation before apply.
- Existing captions are preserved and duplicates are removed.
- User can export the selected clip's captions to a chosen SRT file.
- Invalid or oversized SRT does not mutate the project.
- Imported captions preview and export through the existing Media3 caption renderer.
- JVM tests pass in CI. Actual video preview/export and file-picker behaviour remain NOT VERIFIED until the user tests the phone.

## Permissions

- Android document picker only; no broad storage permission or network access.

## Out of scope

- Automatic speech recognition, OCR, translation, auto-captioning, cloud processing, object tracking, stabilization, denoise, masking/chroma key and 2.5D/3D render workers.

## Verification record

- Codec and clip-editor import/export UI implemented; GitHub CI verification pending.
- Physical-phone document picker, preview timing and rendered export: NOT TESTED.
