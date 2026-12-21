# Screen Mirroring — Local-Only Preview

**Status:** Existing implementation reviewed; no new remote mirroring implementation approved.
**Branch:** `ui-auth-cloud-smoke`

## Requirements and current implementation

1. Screen capture starts only after Android MediaProjection's explicit per-session user consent.
2. `ScreenCaptureService` runs as a visible foreground service with a persistent notification and STOP action.
3. Frames are downscaled to a bounded width and exposed only to the in-app preview listener.
4. Frames are not uploaded, persisted, sent to cloud models, or read from browser history/account sessions.
5. Android ending the MediaProjection session stops the service and clears the latest frame.
6. Capture failure, missing consent data, or service stop is reported; no silent restart.
7. Screen understanding remains a separate Accessibility-tree feature. This mirror is a local visual preview only; no OCR/visual AI is claimed.

## Source proof to compare

- `app/src/main/java/com/kingston/jarvis/media/ScreenCaptureService.kt`: MediaProjection consent data, foreground notification, bounded frame scaling, local listener and stop cleanup.
- `app/src/main/java/com/kingston/jarvis/MainActivity.kt`: Android consent launcher, preview state, start/stop controls.
- `app/src/main/AndroidManifest.xml`: MediaProjection foreground service declaration.

## Acceptance criteria

- Android consent is shown for each capture session.
- Visible notification offers STOP.
- Frames remain local and are cleared on stop.
- No cloud upload or browser automation occurs.
- Real phone capture and STOP behaviour remain NOT VERIFIED until user phone testing.

## Out of scope

- Remote/cloud screen streaming, hidden capture, background capture without consent, OCR, or visual model inference.
## Verification record

- Existing source paths reviewed; no new capture implementation added in this pass.
- Physical-phone consent, frame preview, notification STOP and cleanup: NOT TESTED.
