# Screen Control + Visible Cursor

**Status:** Approved implementation spec
**Branch:** `ui-auth-cloud-smoke`
**Scope:** Android Accessibility-backed voice control and visible cursor feedback.
**Verification constraint:** JVM unit tests and user-led physical-phone testing only. No instrumentation tests, emulator tests, or APK builds.

## Requirements

1. When Live Voice becomes active and the user-enabled `live_cursor_enabled` setting is true, show a visible, non-interactive cursor overlay.
2. When Live Voice stops, the user disables the cursor, Accessibility is interrupted/revoked, the service is destroyed, or a protected window is detected, hide the cursor promptly.
3. The cursor must move to the actual target before/while JARVIS performs a permitted tap, type, scroll, or swipe. Do not leave it as a centre-screen marker when a real target is known.
4. Screen actions must use the existing Accessibility service and bounded action executor. Do not introduce another automation provider, dependency, or permission.
5. Tap actions must be based on a fresh screen snapshot and unique visible target. Keep stale/ambiguous target rejection and existing postcondition reporting; an accepted click is not proof of the requested effect.
6. Keep banking/payment and credential surfaces blocked. Do not automate password, PIN, OTP, or authentication entry. Consequential actions remain approval-gated.
7. If Accessibility is unavailable, a screen is protected, or the target cannot be safely identified, stop and report that the action was not completed.
8. The cursor is visual feedback only and must remain non-touchable/non-focusable.
9. Screen capture/mirroring is out of scope; this feature must not request MediaProjection consent or upload screen content.
10. Preserve existing UI and settings. The Live Cursor setting remains user-controlled and defaults to the current stored setting.

## Plan

- Audit the current Live Voice lifecycle, Accessibility service lifecycle, cursor overlay, and action executor.
- Add a small pure Kotlin visibility/target policy that can be covered by JVM tests.
- Wire lifecycle visibility through that policy so active Live + enabled setting + safe screen are the only conditions for persistent cursor display.
- Ensure action feedback moves the cursor to the known target bounds for supported actions; preserve swipe animation.
- Ensure stop, interruption, protected-screen, and service-destruction paths hide the cursor.
- Add JVM tests for the visibility matrix and safe target/stop decisions. Do not add or run instrumentation/emulator tests.
- Run the existing JVM unit-test task through GitHub Actions only (maximum three CI runs for this feature).
- Compare the implementation against this spec and report source proof, JUnit totals, and any remaining gaps.
- User performs the physical-phone acceptance test; do not claim device PASS without evidence.

## Tasks

- [x] T1: Implement and test pure cursor visibility policy.
- [x] T2: Apply the policy to Live Voice start/stop and cursor setting changes.
- [x] T3: Apply safe-window and Accessibility lifecycle hiding consistently.
- [x] T4: Verify target-position cursor feedback for tap/type/scroll/swipe paths.
- [x] T5: Add JVM-only regression tests for visibility and safety conditions.
- [x] T6: Review existing command parsing, action gating, snapshot freshness, and postcondition behavior; preserve protections.
- [ ] T7: Run JVM unit tests via CI only; do not run instrumentation/emulator tasks or APK build.
- [ ] T8: Compare source and CI evidence to every requirement; record phone test as pending until user supplies evidence.

## Acceptance criteria

- Live ON + cursor enabled + safe screen + connected Accessibility service => persistent visible cursor.
- Live OFF/STOP, cursor setting OFF, protected screen, Accessibility interruption/revocation, or service destruction => cursor hidden.
- Known target actions visibly move the cursor to the target; swipe feedback follows the swipe path.
- Stale, missing, ambiguous, or protected targets are rejected without action.
- A tap is reported complete only when its postcondition is verified; otherwise it is reported as incomplete.
- Banking/payment and credential screens remain blocked; approval gates remain intact.
- All added and existing JVM unit tests pass in CI.
- No instrumentation/emulator tests, APK build, deploy, D1 write, or main-branch change.
- Physical-phone acceptance remains **NOT VERIFIED** until the user tests it.

## Permissions

- Android Microphone permission: required for Live Voice.
- Android Accessibility permission: required for observing the active UI and executing permitted screen actions.
- Android Notifications permission: required for the existing foreground Live Voice service on supported Android versions.
- No separate draw-over-apps permission is required for the cursor because it uses `TYPE_ACCESSIBILITY_OVERLAY`.
- MediaProjection/screen-capture permission is not required or requested by this feature.

## Out of scope

- Instrumentation or emulator testing.
- APK build, signing, installation, or release.
- Google Flow integration, screen mirroring, cloud screen upload/sync.
- Banking, payment, password, PIN, OTP, credential, or authentication automation.
- Silent publishing, purchasing, deleting, or other consequential external actions.
- New dependencies, services, providers, plugins, or cloud deployment.
