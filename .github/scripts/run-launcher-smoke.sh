#!/usr/bin/env bash
# Run launcher instrumentation as one shell process. android-emulator-runner
# invokes each newline-delimited script command separately, so multi-line
# if/then blocks must live in a standalone script.
set -uo pipefail

WORKSPACE="${GITHUB_WORKSPACE:-$PWD}"
cd "$WORKSPACE"

mkdir -p startup-proof
test_status=1

adb logcat -c || true

if gradle --no-daemon :app:assembleDebug :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.kingston.jarvis.JarvisLauncherActivitySmokeTest; then
  test_status=0
else
  test_status=$?
fi

adb logcat -d -b crash > startup-proof/startup-crash-logcat.txt 2>&1 || true
adb logcat -d -s JarvisStartup JarvisLiveMic AndroidRuntime > startup-proof/startup-logcat.txt 2>&1 || true

RESULTS_DIR="app/build/outputs/androidTest-results/connected"
if [[ -d "$RESULTS_DIR" ]]; then
  find "$RESULTS_DIR" -type f -name '*.xml' -exec cp {} startup-proof/ \; 2>/dev/null || true
fi

printf 'instrumentation_exit_code=%s\n' "$test_status" > startup-proof/result.txt
exit "$test_status"
