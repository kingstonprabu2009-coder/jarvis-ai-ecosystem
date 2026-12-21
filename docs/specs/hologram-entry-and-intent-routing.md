# Hologram entry and dashboard intent routing

## Scope

Fix the duplicate Android launcher entry and provide one in-app route to the existing
HologramDashboardActivity. This is a navigation-only change; it does not start the
floating overlay or grant any permission automatically.

## Current defect

The merged app manifest declares both MainActivity and HologramDashboardActivity
with MAIN + LAUNCHER filters. This creates two launcher entries. The dashboard
activity has no explicit task affinity or launch mode, so launcher task reuse can
make the HUD entry appear to return to the main task.

## Intended behavior

1. MainActivity is the sole MAIN + LAUNCHER activity.
2. MainActivity exposes a visible "HOLOGRAM HUD" in-app button.
3. The button explicitly starts HologramDashboardActivity without NEW_TASK flags.
4. HologramDashboardActivity is not externally exported, uses singleTop, and has
   empty taskAffinity so it is not a second launcher task.
5. Back navigation returns to the existing MainActivity task.
6. Opening the dashboard does not request overlay permission; the dashboard's
   existing explicit permission button remains the only route to Android settings.
7. Existing Accessibility safety gates and protected-screen blocks remain unchanged.

## Acceptance checks

- Parse AndroidManifest.xml in a JVM test and assert exactly one MAIN + LAUNCHER
  activity, MainActivity.
- Assert HologramDashboardActivity has exported=false, launchMode=singleTop,
  taskAffinity="", and no launcher filter.
- Keep a stable Compose testTag on the in-app entry button for future device/UI
  automation.
- Android compile/unit-test CI must pass before any test APK is requested.

## Non-goals

- No AccessibilityService changes in this bug.
- No overlay auto-start, permission auto-grant, task stack clearing, data clearing,
  or uninstall.
- No cloud deployment, D1 writes, model/provider changes, or Gemini Live voice changes.
- No changes to MainActivity state beyond the small in-app navigation button.
