# Creator Workflow — Local Trend-to-Export Draft Pipeline

**Status:** Approved by user request for implementation without per-spec approval.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM unit tests through GitHub Actions only; no Termux Gradle, emulator, instrumentation, ADB or APK build.

## Goal
Connect the existing Daily News trend cache, evidence-bounded Reel Studio ideas, editable script/storyboard drafts, and existing video editor into one local creator workflow.

## Alternatives inspected

The cross-feature review in `docs/research/remaining-features-alternatives-2026-12-21.md` covers Remotion, Kdenlive, DaVinci Resolve, Blender, ComfyUI, Media3, HyperFrames, FFmpeg and other creator pipelines, including source/licence, processing model, UI/settings and failure handling. Existing `DailyNewsStore`, `ReelsBrain`, `ReelStudioScreen`, `VideoEditProject`, `VideoEditor` and export confirmation paths were inspected. No GPL code is copied and no new dependency/provider is added.

## Requirements

1. Show recent locally cached Daily News items as optional trend inputs. Do not open a browser automatically.
2. User explicitly chooses a trend/topic; no news item is auto-published or auto-used as a command.
3. Generate an evidence-bounded idea using existing local `ReelsBrain`; preserve Private Mode restrictions.
4. Build an editable short-form script and five-scene storyboard locally from the chosen topic and idea.
5. Save drafts only to app-private local storage; no account, cloud sync, network request or automatic upload.
6. Limit saved projects and apply automatic expiry. Reject unsafe PII/credential/URL-like content.
7. Show each pipeline stage honestly: trend → idea → script → storyboard → generation → edit → preview → export.
8. Video generation is not available in this local-only implementation. Do not pretend a video was generated; do not invoke GPU, external services or paid APIs.
9. Edit/preview/export opens the existing Video Editor. Export remains a user-initiated action with existing confirmation.
10. External publishing/upload is not implemented. Any future upload must show the exact destination/files and require fresh explicit confirmation.
11. Private Mode disables memory/learning context and saving workflow drafts.

## Implementation plan

- Add pure `CreatorWorkflowPlanner` for script and storyboard templates.
- Add `CreatorWorkflowPolicy` for bounded sanitization, stage readiness, retention and limits.
- Add `CreatorWorkflowStore` for app-private local drafts, max 10 projects, 90-day retention.
- Add recent Daily News trend cards with a user-controlled “Use as topic” action.
- Add editable script and storyboard fields, local save/load/delete, and a button to open the existing Video Editor.
- Add JVM tests for stage readiness, content limits, safe input, retention and storyboard generation.
- Run approved GitHub CI and compare implementation with this spec.

## Acceptance criteria

- A user can choose a cached news trend or enter a topic, generate an idea, edit a script, build/edit a storyboard and save/load a local draft.
- Private Mode blocks use of local learning/memory and prevents draft persistence.
- The generation stage explicitly reports NOT AVAILABLE; no fake video output is shown.
- Existing editor opens for manual edit/preview/export; no export or upload occurs automatically.
- Saved drafts expire after 90 days and are limited to 10.
- JVM tests pass in CI. Actual phone UI and editor hand-off remain NOT TESTED until user testing.

## Permissions

- No new Android permission. Existing local Daily News cache and Video Editor permissions remain unchanged.

## Out of scope / pending

- AI video generation, GPU workers, external creator services, publishing, upload automation, cloud sync and paid APIs.

## Verification record

- Local trend selection, editable idea/script/storyboard, bounded draft storage and editor hand-off UI implemented; GitHub CI verification pending.
- Generation remains NOT AVAILABLE; no video generation, GPU, cloud service or paid API was invoked.
- Physical-phone trend cards, draft persistence and editor hand-off: NOT TESTED.
