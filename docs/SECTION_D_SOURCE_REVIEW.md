# Section D — floating hologram dashboard source review

Date: 2026-12-21

## Review scope

Inspected actual source files and repository license files for ten Android overlay alternatives. This is source inspection, not emulator/device execution. No source code was copied into JARVIS. Repositories with no project license remain reference-only.

| Project | Source paths inspected | License finding | Source-level observations and JARVIS decision |
|---|---|---|---|
| Floating Dock — https://github.com/alkisstam/taskbarandroid | `service/OverlayService.kt`, `ui/settings/SettingsScreen.kt`, `LICENSES.md` | No project-level license found; `LICENSES.md` lists dependency notices only. | Overlay service owns Compose lifecycle, repositories and foreground notification; settings surface is extensive. Reference only; no code reuse. |
| Sidebar — https://github.com/alkisstam/sidebar | `SidebarOverlayService.kt`, `SidebarPrefs.kt`, `LICENSE` | MIT | Service uses WindowManager, app cache and fullscreen auto-hide polling; preferences cover side, size, opacity, gestures and quick controls. JARVIS uses one compact HUD, not an app launcher/sidebar. |
| JetOverlay — https://github.com/YazanAesmael/JetOverlay | `service/OverlayService.kt`, `api/OverlayAccessibility.kt`, `app/ChatHeads.kt`, `LICENSE` | Apache-2.0 | Overlay service owns window lifecycle and accessibility actions; API combines dismiss/move actions with TalkBack semantics. Useful accessibility design reference; no code copied. |
| FloatingOverlay — https://github.com/florinzaicu/FloatingOverlay | `OverlayService.kt`, `PermissionCheckActivity.kt`, `PreferenceStorage.kt`, `LICENSE.txt` | MIT | Separate permission-check activity and preference-backed size/opacity/collapse controls; service owns window attachment. JARVIS uses a clear permission centre and safe teardown. |
| Android Island — https://github.com/ProNoob2450/Android-Island | `IslandOverlayService.kt`, `IslandStateMachine.kt`, `IslandNotificationBridge.kt`, `LICENSE` | MIT | Service checks overlay permission before remaining active; event reducer/state machine separates event updates from overlay rendering. JARVIS keeps its HUD status-only and avoids notification-content scraping. |
| FloatingWidgetCompose — https://github.com/pascaladitia/FloatingWidgetCompose | `FloatingWidgetService.kt`, `OverlayLifecycleOwner.kt`, `FloatingWidgetConfig.kt`, `LICENSE` | MIT | Explicit Compose lifecycle owner; permission checks before addView; separate touchable/click-through flags and service cleanup. JARVIS uses non-focusable touchable controls and explicit lifecycle teardown. |
| MediaFloat — https://github.com/Leuconoe/MediaFloat | `OverlayService.kt`, `OverlayReadinessResolver.kt`, `OverlayPositionStore.kt`, `LICENSE` | Apache-2.0 | Runtime refuses persistent overlay until capabilities are ready; service uses START_NOT_STICKY for invalid startup and START_STICKY only after readiness; permission posture is modelled separately. JARVIS adopts readiness-first startup and non-sticky recovery. |
| Expo Floating Bubble — https://github.com/VMichael1999/expo-floating-bubble-overlay | `BubbleController.kt`, `KeepAliveService.kt`, `BubbleOptions.kt`, `LICENSE` | MIT | Main-thread controller tracks app lifecycle and show/hide policy; foreground startup catches platform failures and avoids stopping before foreground entry. JARVIS keeps its own native service and handles startup errors explicitly. |
| Orb — https://github.com/birmehto/orb | `BubbleService.kt`, `BubbleOverlayManager.kt` | No project license found. | Service exposes explicit SHOW/HIDE/STOP actions; manager persists position and uses NOT_FOCUSABLE. Reference only; no code reuse. |
| Vibebud — https://github.com/Shellishack/vibebud | `OverlayService.java`, `OverlayPlugin.java`, `overlay-button.tsx`, `dashboard-stage.tsx`, `LICENSE` | MIT | Native foreground service renders a WebView; plugin separates permission/start/stop/interactivity; UI tracks busy/running and catches bridge errors. JARVIS deliberately avoids WebView/remote runtime in its overlay. |

## JARVIS implementation

- Added a separate launcher activity so the existing locally dirty `MainActivity.kt` is not modified.
- Added a native WindowManager foreground service with drag, collapse/expand, explicit STOP and persisted position.
- Added overlay permission and Android 14+ special-use foreground service declarations.
- Start is gated on the existing accessibility safety service being connected. Existing safety events hide the HUD on blocked finance/credential screens and restore it only after a safe window is observed.
- HUD content is static status labels only; it does not read, mirror, scrape or display other-app content.
- Added unit tests for explicit enablement, permission gating, sensitive-screen hiding and safe visibility.
- No alternative source code copied. No new third-party dependency.

## Known limits

No emulator/device UI test was run here; CI unit/build verification is the next proof. OEM background restrictions and overlay permission revocation must be checked on a real phone. The launcher entry is separate from the existing MainActivity because that file has pre-existing local edits and was intentionally left untouched.

## Exact JARVIS files changed in Section D

- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/kingston/jarvis/control/HologramOverlayService.kt`
- `app/src/main/java/com/kingston/jarvis/control/HologramOverlayVisibilityPolicy.kt`
- `app/src/main/java/com/kingston/jarvis/control/JarvisAccessibilityService.kt`
- `app/src/main/java/com/kingston/jarvis/ui/HologramDashboardActivity.kt`
- `app/src/test/java/com/kingston/jarvis/control/HologramOverlayVisibilityPolicyTest.kt`
- `docs/SECTION_D_SOURCE_REVIEW.md`
