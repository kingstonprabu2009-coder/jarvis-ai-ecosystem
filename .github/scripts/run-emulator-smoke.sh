#!/usr/bin/env bash
set -euo pipefail

mkdir -p emulator-chat-screenshots
# The emulator runner can expose emulator-5554 as "offline" briefly after AVD launch.
# Wait for a fully booted, online device before any install/test command; never skip tests.
wait_for_emulator() {
  local deadline=$((SECONDS + 180))
  local state="" boot="" animation=""
  while (( SECONDS < deadline )); do
    state="$(adb -s emulator-5554 get-state 2>/dev/null || true)"
    if [[ "$state" == "device" ]]; then
      boot="$(adb -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
      animation="$(adb -s emulator-5554 shell getprop init.svc.bootanim 2>/dev/null | tr -d '\r' || true)"
      if [[ "$boot" == "1" && "$animation" == "stopped" ]]; then
        adb -s emulator-5554 shell pm path android >/dev/null
        echo "Emulator online and boot-complete; proceeding with the unchanged instrumentation suite."
        return 0
      fi
    fi
    adb reconnect offline >/dev/null 2>&1 || true
    sleep 2
  done
  echo "Emulator did not become online/boot-complete within 180 seconds." >&2
  adb devices -l >&2 || true
  adb -s emulator-5554 get-state >&2 || true
  adb -s emulator-5554 shell getprop sys.boot_completed >&2 || true
  return 1
}
wait_for_emulator
adb install -r release-apk/jarvis-release.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest-signed.apk
if ! command -v ffmpeg >/dev/null 2>&1; then
  sudo apt-get update -qq
  sudo apt-get install -y -qq ffmpeg
fi
ffmpeg -hide_banner -loglevel error -y -f lavfi -i "testsrc2=size=320x180:rate=24" -t 2 -an -c:v libx264 -preset ultrafast -pix_fmt yuv420p "$RUNNER_TEMP/jarvis-ci-video.mp4"
ffmpeg -hide_banner -loglevel error -y -f lavfi -i "sine=frequency=880:sample_rate=44100" -t 1 -c:a pcm_s16le "$RUNNER_TEMP/jarvis-ci-sfx.wav"
adb shell mkdir -p /sdcard/Android/data/com.kingston.jarvis/files/ci-proof
adb push "$RUNNER_TEMP/jarvis-ci-video.mp4" /sdcard/Android/data/com.kingston.jarvis/files/ci-proof/jarvis-ci-video.mp4
adb push "$RUNNER_TEMP/jarvis-ci-sfx.wav" /sdcard/Android/data/com.kingston.jarvis/files/ci-proof/jarvis-ci-sfx.wav

# Stream every Android log buffer during instrumentation so short-lived crash-buffer
# entries and native tombstone diagnostics cannot disappear before the test ends.
adb logcat -c || true
adb logcat -b all -v threadtime > emulator-logcat.txt &
LOGCAT_PID=$!
cleanup_logcat() {
  kill "$LOGCAT_PID" 2>/dev/null || true
  wait "$LOGCAT_PID" 2>/dev/null || true
}
trap cleanup_logcat EXIT

# Keep the existing 15-minute hard cap for every invocation, but split the
# 18-test suite into three deterministic batches. The prior full suite took
# 894s against one 900s cap, leaving ~6s of margin. Keep test01 with authenticated
# UI and cloud-session consumers; keep 06F/06G and 06H/06I together because the
# continuous tests consume their matching legacy reports. Test07 has its own batch.
INSTRUMENTATION_CLASS='com.kingston.jarvis.JarvisUiSmokeTest'
run_instrumentation_batch() {
  local label="$1" methods="$2" expected="$3"
  local batch_log="emulator-instrumentation-${label}.log"
  # AndroidJUnitRunner requires Class#method for EVERY comma-separated selector.
  # A single Class#method1,method2 makes method2 look like a class name.
  local selector="${INSTRUMENTATION_CLASS}#${methods//,/,${INSTRUMENTATION_CLASS}#}"
  echo "Starting instrumentation batch ${label}: expected ${expected} tests"
  set +e
  timeout --signal=TERM --kill-after=20s 15m adb shell am instrument -w -r \
    -e class "$selector" \
    com.kingston.jarvis.test/androidx.test.runner.AndroidJUnitRunner \
    2>&1 | tee "$batch_log" | tee -a emulator-instrumentation.log
  local command_status=${PIPESTATUS[0]}
  set -e
  if [[ "$command_status" -ne 0 ]] || ! grep -Fq "OK (${expected} tests)" "$batch_log"; then
    echo "Instrumentation batch ${label} failed or did not complete all ${expected} tests (exit=${command_status})." >&2
    return 1
  fi
  echo "Instrumentation batch ${label} passed: ${expected} tests."
}

TEST_STATUS=0
# test01 creates the in-process mock server and persists the authenticated session.
# Tests 02-05a require that login (they assert the authenticated LIVE landing), while
# tests08/09 also consume the same in-process server/session. Keep all eight together.
run_instrumentation_batch auth-ui \
  'test01LocalMockInviteAccountLogsInAndGetsLocalMockReply,test02LiveIsLandingAndSettingsShowsBuildMetadata,test03BackgroundServicePersistsAndNotificationCanStopIt,test04OrbStaysSphereAndRendersEveryVoiceState,test05TamilEnglishAndMixedVoicesGenerateSampleAudio,test05aEnglishTanglishLexiconAndLongReplyUseOneWarmVoice,test08KnowledgeLibrarySearchSaveAndCitedAnswer,test09LiveStreamingPipelineReportsRealStageTimings' \
  8 || TEST_STATUS=1
if [[ "$TEST_STATUS" -eq 0 ]]; then
  run_instrumentation_batch speech \
    'test06ABenchmarkFiveTamilStreamingRuns,test06BMultilingualEnglishAndTanglishRecognitionCorpus,test06CPersistentStreamReusesDecoderAcrossTwoUtterances,test06DTamilTenAndTwentySecondComparisons,test06ETanglishTenAndTwentySecondComparisons,test06FTamilFortyTwoSecondLegacySegments,test06GTamilFortyTwoSecondContinuousEndpointReset,test06HTanglishFortyTwoSecondLegacySegments,test06ITanglishFortyTwoSecondContinuousEndpointReset' \
    9 || TEST_STATUS=1
fi
if [[ "$TEST_STATUS" -eq 0 ]]; then
  run_instrumentation_batch media \
    'test07VideoEditorExports1080pWithSfxAndOverlays' \
    1 || TEST_STATUS=1
fi
# Stop the live capture, then explicitly snapshot the crash buffer and process exit
# history (Android 11+) before the emulator action tears the device down.
cleanup_logcat
trap - EXIT
adb logcat -d -b crash -v threadtime > emulator-crash-buffer.txt || true
adb shell dumpsys activity exit-info com.kingston.jarvis > emulator-exit-info.txt 2>&1 || true
adb shell dumpsys meminfo com.kingston.jarvis > emulator-app-meminfo.txt 2>&1 || true

if grep -Fq 'Cloud error:' emulator-instrumentation.log; then
  echo "Cloud error detected in instrumentation output." >&2
  TEST_STATUS=1
fi
if ! grep -Fq 'OK (8 tests)' emulator-instrumentation-auth-ui.log || ! grep -Fq 'OK (9 tests)' emulator-instrumentation-speech.log || ! grep -Fq 'OK (1 test)' emulator-instrumentation-media.log; then
  echo "Instrumentation did not report all successful batches (8 + 9 + 1 tests)." >&2
  TEST_STATUS=1
fi

adb shell screencap -p /sdcard/jarvis-emulator-final.png || TEST_STATUS=1
adb pull /sdcard/jarvis-emulator-final.png emulator-screenshot.png || TEST_STATUS=1
adb pull /sdcard/Android/data/com.kingston.jarvis/files/ci-proof/. emulator-chat-screenshots/ || true

if [ "$TEST_STATUS" -eq 0 ]; then
  test -s emulator-chat-screenshots/chat-message-bubble.png || TEST_STATUS=1
  test -s emulator-chat-screenshots/chat-local-mock-ai-reply.png || TEST_STATUS=1
  test -s emulator-chat-screenshots/chat-local-mock-reply.txt || TEST_STATUS=1
  test -s emulator-chat-screenshots/piper-rasa-male-sample.wav || TEST_STATUS=1
  test -s emulator-chat-screenshots/piper-rasa-benchmark.txt || TEST_STATUS=1
  test -s emulator-chat-screenshots/asr-benchmark.txt || TEST_STATUS=1
  test -s emulator-chat-screenshots/live-pipeline-latency.txt || TEST_STATUS=1
  test -s emulator-chat-screenshots/live-long-speech-report.csv || TEST_STATUS=1
  test -s emulator-chat-screenshots/live-pause-report.txt || TEST_STATUS=1
  test -s emulator-chat-screenshots/persistent-stream-report.txt || TEST_STATUS=1
  test -s emulator-chat-screenshots/asr-multilingual-report.csv || TEST_STATUS=1
  for language in tamil tanglish; do
    for duration in 10 20 42; do
      grep -q "^${language},${duration}," emulator-chat-screenshots/live-long-speech-report.csv || TEST_STATUS=1
    done
  done
  grep -q '^cloud_mode=local_mock_sse$' emulator-chat-screenshots/live-pipeline-latency.txt || TEST_STATUS=1
  grep -Eq '^cloud_first_token_ms=[1-9][0-9]*$' emulator-chat-screenshots/live-pipeline-latency.txt || TEST_STATUS=1
  grep -Eq '^tts_first_audio_ms=[1-9][0-9]*$' emulator-chat-screenshots/live-pipeline-latency.txt || TEST_STATUS=1
  test -s emulator-chat-screenshots/voice-samples-report.csv || TEST_STATUS=1
  test -s emulator-chat-screenshots/voice-lexicon-review.txt || TEST_STATUS=1
  test -s emulator-chat-screenshots/voice-long-reply.wav || TEST_STATUS=1
  for index in $(seq -w 1 10); do
    test -s "emulator-chat-screenshots/voice-lexicon-english-${index}.wav" || TEST_STATUS=1
  done
  for index in 01 02 03; do
    test -s "emulator-chat-screenshots/voice-lexicon-apps-${index}.wav" || TEST_STATUS=1
  done
  # test05 writes the mixed-language samples under the stable "mixed" prefix.
  for language in tamil english mixed; do
    for index in $(seq -w 1 10); do
      test -s "emulator-chat-screenshots/voice-${language}-${index}.wav" || TEST_STATUS=1
    done
  done
  test -s emulator-chat-screenshots/orb-frame-benchmark.txt || TEST_STATUS=1
  test -s emulator-chat-screenshots/orb-interaction-split.png || TEST_STATUS=1
  test -s emulator-chat-screenshots/video-edit-export-1080p.mp4 || TEST_STATUS=1
  test -s emulator-chat-screenshots/video-edit-report.txt || TEST_STATUS=1
  test -s emulator-chat-screenshots/knowledge-library-report.txt || TEST_STATUS=1
  for index in 0 1 2 3 4; do
    test -s "emulator-chat-screenshots/orb-sphere-lock-${index}.png" || TEST_STATUS=1
  done
  for proof in orb-state-idle orb-state-listening orb-state-thinking orb-state-speaking orb-state-working orb-state-error; do
    test -s "emulator-chat-screenshots/${proof}.png" || TEST_STATUS=1
  done
fi

exit "$TEST_STATUS"
