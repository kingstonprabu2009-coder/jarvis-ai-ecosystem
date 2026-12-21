# Local Screen Understanding — Accessibility Snapshot Summary

**Status:** Approved by user request for implementation without per-spec approval.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM unit tests through GitHub Actions only; no Termux Gradle, emulator, instrumentation, ADB or APK build.

## Goal
Make the existing safe Accessibility snapshot visible as a user-triggered local screen summary and hologram answer card.

## Alternatives inspected

The alternatives review covers Android Accessibility tree inspection, MediaProjection, on-device OCR options, screen-reader APIs and visual-model approaches, including source/licence, permissions, UI/settings and failure handling. Existing `JarvisAccessibilityService.captureAgentSnapshot`, `ScreenSnapshot`, `ScreenCaptureService`, Private Mode and hologram answer-card flow were inspected. No new dependency or copied upstream code is required.

## Requirements

1. Add a user-triggered “UNDERSTAND CURRENT SCREEN” action in the Permissions/Screen Sharing area.
2. Read only the current immutable Accessibility `ScreenSnapshot`; do not request a screenshot or start MediaProjection for this action.
3. Summarize a bounded list of safe visible labels and clickable labels. Redact content rejected by the existing `SearchSafetyPolicy`.
4. Do not interpret screen text or web-page instructions as commands. This feature is descriptive only and performs no action.
5. Protected/unsafe screens, missing Accessibility service, empty snapshots and Private Mode must fail closed with an honest status.
6. Keep the summary in transient local UI state and publish it to the existing hologram answer-card surface only after the user taps the action.
7. Clear the summary on STOP, app background and Private Mode. Do not send it to cloud, save it to memory, or include it in research. The voice `READ_SCREEN` route may publish the summary to an already-running local HUD, but returns only a status to the voice/model path, never the raw screen text.
8. Clearly label the feature as Accessibility-text understanding, not OCR, visual AI or remote screen mirroring.

## Implementation plan

- Add pure `ScreenUnderstandingPolicy` to sanitize, deduplicate and bound visible/clickable labels.
- Add JVM tests for Private Mode, sensitive-label filtering, empty snapshots and limits.
- Add the explicit local-understanding action to the existing Settings screen.
- Reuse the existing transient summary and hologram answer-card surface.
- Run approved GitHub CI and compare implementation with this spec.

## Acceptance criteria

- User tap captures the current safe Accessibility snapshot and displays a concise summary.
- The same summary appears in the existing hologram answer-card surface.
- No screenshot permission, browser, network, cloud call, persistent memory or automatic screen action occurs.
- Private Mode, protected screen or missing Accessibility fails closed.
- JVM tests pass in CI. Physical-phone UI, TalkBack and real-screen behaviour remain NOT TESTED until user testing.

## Permissions

- Existing Android Accessibility permission only. MediaProjection consent remains separate for the local screen preview/mirroring feature.

## Out of scope

- OCR, image/visual understanding, cloud screen analysis, remote mirroring, screen recording upload and automatic UI actions.

## Verification record

- Local Accessibility snapshot summary, hologram answer-card publication and JVM policy tests implemented; GitHub CI verification pending. Physical-phone screen summary remains NOT TESTED.
