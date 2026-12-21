# Accessibility Semantic Screen Understanding

**Status:** Implementation in source; GitHub CI verification pending. Visual OCR remains OUT OF SCOPE.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM tests through GitHub CI only. No Termux Gradle, emulator, instrumentation, ADB or APK build.

## Goal

Improve the existing local screen summary with a bounded semantic outline of the active safe Accessibility tree, without claiming visual OCR or image understanding.

## Alternatives inspected

See `docs/SCREEN_SEMANTIC_ALTERNATIVES_2026-12-21.md`. Ten approaches were compared for source, working model, UI/settings, failure handling and licence: Android AccessibilityNodeInfo, Compose semantics, TalkBack, UI Automator, Appium UiAutomator2, ContentCaptureService, ML Kit OCR, Tesseract OCR, OpenCV and Google Cloud Vision. OCR/native/cloud options are analysis-only; no closed app is decompiled, no OCR model is added, and no cloud service is used.

## Requirements

1. Extend the existing immutable `ScreenSnapshot` with bounded semantic elements: heading, text, action, editable field, checkable control, scroll container and image.
2. Derive semantics only from visible, non-password `AccessibilityNodeInfo` nodes; do not inspect hidden/off-screen nodes.
3. Sanitize semantic labels with the existing `SearchSafetyPolicy`; preserve existing action-target labels and fresh-snapshot checks.
4. Include semantic kind and sanitized label in the snapshot fingerprint so a role/label change invalidates stale observations.
5. The summary shows bounded role counts and at most six semantic examples, alongside existing safe visible/clickable labels.
6. Keep the summary descriptive only: page text is never treated as an instruction or command.
7. Preserve Private Mode, protected-screen/banking/credential blocks, current-session-only behavior and no raw-text persistence.
8. No screenshots, OCR, screen-capture permission, network request, cloud upload, new dependency, service, plugin or paid API.
9. If an app exposes no semantic labels, return a clear limited-observation message rather than inventing meaning.
10. UI copy must explicitly state: Accessibility hierarchy only; no visual OCR/image understanding.

## Implementation plan

- Add `ScreenSemanticKind` and `ScreenSemanticElement` to the snapshot contract with a default empty list for compatibility.
- Collect bounded roles during the existing safe snapshot traversal.
- Extend `ScreenSnapshotFingerprint.create` with an optional semantic-elements argument.
- Extend `ScreenUnderstandingPolicy` to report role counts/examples after safety cleaning.
- Add JVM tests for role counts, sensitive-label filtering, bounds, Private Mode and fingerprint sensitivity.
- Verify in GitHub CI; actual app coverage and phone accuracy remain NOT TESTED until phone testing.

## Acceptance criteria

- Existing screen summaries and tap freshness behavior remain compatible.
- Semantic role changes alter the fingerprint.
- Sensitive/password labels are not displayed or persisted in the summary.
- Summary is bounded, local-only and descriptive.
- All JVM tests pass in CI. Visual OCR and real-device semantic accuracy remain NOT TESTED.
