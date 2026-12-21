# Hologram Voice Answer Cards

**Status:** Approved by user request for implementation without per-spec approval.
**Branch:** `ui-auth-cloud-smoke`
**Verification:** JVM unit tests through GitHub Actions only; no Termux Gradle, emulator, instrumentation, or ADB tests.

## Goal
Show JARVIS's own spoken response as a readable, temporary answer card in the already user-started floating hologram HUD. This must not read or mirror content from other apps.

## Requirements

1. When `speakLive` sends a non-empty JARVIS reply and the floating HUD is already running, publish that reply to the HUD answer card.
2. Never auto-start the overlay service or request overlay permission as a side effect of a voice reply.
3. Display only JARVIS-generated answer text. Do not read the underlying app, clipboard, notifications, messages, or screen content for this card.
4. Keep the card in memory only; do not persist voice answers or sync them to cloud.
5. Bound displayed text to a safe maximum, suppress direct email/phone/credential patterns, and provide accessible content descriptions.
6. Hide/clear the answer card when a protected financial/credential screen is detected, when the HUD stops, or when the service is destroyed.
7. Keep the HUD non-focus-stealing and preserve its existing drag/collapse/STOP controls.
8. If the overlay is not running, the answer remains in the normal JARVIS voice/chat UI; do not start the HUD automatically.
9. A reply is presentation only. It cannot authorize device actions or bypass existing confirmation/policy gates.
10. Preserve existing overlay permission and foreground-service lifecycle behaviour.

## Alternatives inspected

The cross-feature alternatives inspection in `docs/research/remaining-features-alternatives-2026-12-21.md` covers OpenPhoneUse, OpenRing, MagicPhone, Joyride, UI-TARS Desktop, ComfyUI, Remotion, Kdenlive, DaVinci Resolve, and Android WorkManager. The existing `docs/ALTERNATIVES.md` also contains a source-level audit of ten Android floating-overlay projects. The selected design stays with JARVIS's existing native foreground service and TextView/WindowManager HUD; no external overlay dependency or copied code is required.

## Implementation plan

- Add a pure JVM `HologramVoiceAnswerPolicy` for eligibility, truncation and safe-screen clearing.
- Add a dedicated answer-card view to the existing overlay body.
- Add a static publish method that updates the service instance only if it is already running and the current screen is safe.
- Wire `speakLive` to publish the JARVIS reply; do not start the overlay service.
- Clear answer text on sensitive-screen detection, STOP and service destruction.
- Add JVM tests for empty text, length bounds, stopped HUD and protected-screen behaviour.
- Run only approved GitHub CI and compare the final implementation with this spec.

## Acceptance criteria

- With HUD already running, each JARVIS reply appears in a readable voice-answer card.
- With HUD stopped, voice replies do not start it or request permissions.
- The answer card never displays underlying-app text.
- Protected-screen, STOP and service-destroy paths clear/hide the card.
- Direct email, phone and credential content is not exposed in the floating card.
- No answer is persisted or uploaded.
- Existing HUD drag, collapse, stop, permission and sensitive-screen behaviour remains intact.
- JVM tests pass in CI. Physical-phone placement/readability remains NOT VERIFIED until the user tests it.

## Permissions

- Existing Draw-over-other-apps permission and user-started HUD foreground service are required for floating display.
- No new permission, provider, API, plugin or dependency is introduced.

## Out of scope

- Screen mirroring or reading other apps.
- Automatic overlay start.
- Cloud sync or voice-answer persistence.
- Any new phone action or authorization path.
## Verification record

- GitHub CI run `50775165164`: PASS, 348/348 JUnit, 0 failures, 0 errors, 0 skipped.
- Android compile and cloud-worker checks passed.
- Physical-phone overlay placement, readability and sensitive-window clearing: NOT TESTED.
