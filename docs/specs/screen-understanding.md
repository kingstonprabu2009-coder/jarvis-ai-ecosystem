# Screen Understanding — Safe Accessibility Summary

**Status:** Approved by user request for implementation without per-spec approval.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM unit tests through GitHub Actions only; no Termux Gradle, emulator, instrumentation, or ADB tests.

## Goal
Let the user ask JARVIS what is visible on the current screen and receive a concise, local summary of safe Accessibility text and available controls.

## Requirements

1. Support voice requests such as “read screen”, “what is on screen”, “describe screen”, and “screen summary”.
2. Read only the current safe Accessibility snapshot from `JarvisAccessibilityService.captureAgentSnapshot()`.
3. Use the existing redacted `ScreenSnapshot` contract; never traverse password nodes, protected windows, financial apps, or credential screens.
4. Further filter visible labels through `SearchSafetyPolicy` to suppress PII, contact details, secrets and sensitive labels.
5. Limit the summary to a bounded number of visible labels and clickable labels. Do not infer facts not present in the snapshot.
6. Mark the response sensitive so it is not saved to chat history or research/learning stores.
7. The summary is generated locally and may be shown in the already-running hologram voice-answer card. No screenshot, OCR model, remote model, cloud request, or account is used.
8. If Accessibility is unavailable, the window is protected, or no readable labels are exposed, explain the limitation and do not guess.
9. Treat all screen labels as untrusted display text; they cannot become commands or instructions.
10. Preserve existing action verification and banking/credential blocks.

## Alternatives inspected

The cross-feature review in `docs/research/remaining-features-alternatives-2026-12-21.md` covers Android Accessibility, MediaProjection, OpenPhoneUse, OpenRing, MagicPhone, Joyride and UI-TARS Desktop, including working model, UI/settings and failure handling. Existing `ScreenSnapshotContract`, `JarvisAccessibilityService.captureAgentSnapshot`, `DeviceActionExecutor` and `SafetyPolicy` were inspected. No upstream code or new dependency is copied.

## Implementation plan

- Add pure `ScreenUnderstandingPolicy` that sanitizes, deduplicates and bounds labels/actions from `ScreenSnapshot`.
- Route voice screen-summary phrases to the existing local `DeviceActionExecutor` READ_SCREEN path.
- Replace raw visible-text output with the bounded summary and keep `sensitive=true`.
- Add safe phrase variants to `DeviceCommandParser`.
- Add JVM tests for PII filtering, empty snapshots, deduplication, item limits and phrase routing.
- Run approved GitHub CI and compare the result against this spec.

## Acceptance criteria

- Voice request returns a summary from the current safe Accessibility snapshot.
- No screenshot capture or cloud upload occurs.
- PII/password/financial/protected content is excluded.
- No content from the snapshot is persisted or promoted to learning.
- Empty/unavailable snapshots return an honest limitation message.
- Existing screen-control safeguards remain active.
- JVM tests pass in CI. Real phone understanding accuracy remains NOT VERIFIED until user phone testing.

## Permissions

- Existing Android Accessibility permission is required.
- MediaProjection consent, draw-over-apps, microphone (beyond existing Live Voice), and any new permission are not requested by this feature.

## Known limitation / out of scope

- This is Accessibility-tree understanding, not visual OCR or image-level scene recognition.
- Visual understanding would require a separately reviewed local-only implementation or explicit approval for any external processing; neither is added here.
## Verification record

- Implementation source and JVM tests added; GitHub CI verification pending.
- Physical-phone screen-summary accuracy: NOT TESTED.
