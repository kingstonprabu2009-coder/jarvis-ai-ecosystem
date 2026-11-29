#!/usr/bin/env bash
set -euo pipefail

mkdir -p emulator-chat-screenshots
adb install -r release-apk/jarvis-release.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest-signed.apk
adb shell mkdir -p /sdcard/Android/data/com.kingston.jarvis/files
adb push "$RUNNER_TEMP/jarvis-ci-auth/credentials.json" /sdcard/Android/data/com.kingston.jarvis/files/jarvis-ci-auth.json

set +e
timeout --signal=TERM --kill-after=20s 12m adb shell am instrument -w -r com.kingston.jarvis.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | tee emulator-instrumentation.log
TEST_STATUS=${PIPESTATUS[0]}
set -e

if grep -Fq 'Cloud error:' emulator-instrumentation.log; then
  echo "Cloud error detected in instrumentation output." >&2
  TEST_STATUS=1
fi
if ! grep -Fq 'OK (3 tests)' emulator-instrumentation.log; then
  echo "Instrumentation did not report a successful test run." >&2
  TEST_STATUS=1
fi

adb shell screencap -p /sdcard/jarvis-emulator-final.png || TEST_STATUS=1
adb pull /sdcard/jarvis-emulator-final.png emulator-screenshot.png || TEST_STATUS=1
adb pull /sdcard/Android/data/com.kingston.jarvis/files/ci-proof/. emulator-chat-screenshots/ || true

if [ "$TEST_STATUS" -eq 0 ]; then
  test -s emulator-chat-screenshots/chat-message-bubble.png || TEST_STATUS=1
  test -s emulator-chat-screenshots/chat-cloud-ai-reply.png || TEST_STATUS=1
  test -s emulator-chat-screenshots/piper-rasa-male-sample.wav || TEST_STATUS=1
fi

exit "$TEST_STATUS"
