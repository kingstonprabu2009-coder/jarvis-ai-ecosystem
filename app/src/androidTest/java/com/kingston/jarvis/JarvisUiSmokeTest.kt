package com.kingston.jarvis

import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.Manifest
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.runners.MethodSorters
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import com.kingston.jarvis.voice.PiperRasaTamilTts
import com.kingston.jarvis.security.SecureApiKeyStore

@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class JarvisUiSmokeTest {
    private fun saveChatScreenshot(name: String) {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: error("Screenshot capture failed: $name")
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("ci-proof") ?: error("No external files directory")
        dir.mkdirs()
        FileOutputStream(File(dir, name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun twoFingerEvent(downTime:Long,eventTime:Long,action:Int,x1:Float,y1:Float,x2:Float,y2:Float):MotionEvent{
        val properties=Array(2){index->MotionEvent.PointerProperties().apply{id=index;toolType=MotionEvent.TOOL_TYPE_FINGER}}
        val coordinates=arrayOf(
            MotionEvent.PointerCoords().apply{x=x1;y=y1;pressure=1f;size=1f},
            MotionEvent.PointerCoords().apply{x=x2;y=y2;pressure=1f;size=1f}
        )
        return MotionEvent.obtain(downTime,eventTime,action,2,properties,coordinates,0,0,1f,1f,0,0,0,0)
    }

    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun enableIsolatedSmokeSession() {
        // Grant only inside the GitHub emulator; this does not touch the physical phone.
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
            InstrumentationRegistry.getInstrumentation().targetContext.packageName,
            Manifest.permission.RECORD_AUDIO
        )
        // The first ordered test creates a temporary account; later UI tests reuse that session.
        compose.activity.getSharedPreferences("jarvis_chat_history_v1", android.content.Context.MODE_PRIVATE)
            .edit().clear().apply()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
    }

    private fun awaitAppTamilAsr() {
        val deadline = android.os.SystemClock.elapsedRealtime() + 90_000L
        while (compose.activity.debugSherpaAsr?.isReady != true && android.os.SystemClock.elapsedRealtime() < deadline) Thread.sleep(50)
        check(compose.activity.debugSherpaAsr?.isReady == true) { "App's local sherpa-onnx Tamil ASR did not become ready" }
    }

    @Test fun test02LiveIsLandingAndSettingsShowsBuildMetadata() {
        compose.onNodeWithText("SESSION TRANSCRIPT").assertIsDisplayed()
        compose.onNodeWithText("CHAT").assertIsDisplayed()
        compose.onNodeWithText("VOICE").assertIsDisplayed()
        compose.onNodeWithText("START").performClick()
        compose.onNodeWithText("STOP").assertIsEnabled()
        compose.onNodeWithText("START").assertIsNotEnabled()
        compose.onNodeWithText("STOP").performClick()
        compose.onNodeWithText("START").assertIsEnabled()
        compose.onNodeWithText("STOP").assertIsNotEnabled()
        compose.onNodeWithText("START").performClick()
        compose.onNodeWithText("STOP").assertIsEnabled()
        compose.onNodeWithText("STOP").performClick()
        compose.onNodeWithText("STOP").assertIsNotEnabled()
        compose.onNodeWithText("⚙").performClick()
        compose.onNodeWithText("SETTINGS").assertIsDisplayed()
        compose.onNodeWithText("Account").assertIsDisplayed()
        compose.onNodeWithText("API Options").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("About").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("versionCode 2", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("⚙").performClick()
        compose.onNodeWithText("Diagnostics").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Live device performance · NEEDS-USER-TEST").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Orb FPS:", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Piper first audio:", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun test03BackgroundingStopsTheLiveSession() {
        compose.onNodeWithText("SESSION TRANSCRIPT").assertIsDisplayed()
        compose.onNodeWithText("START").performClick()
        compose.onNodeWithText("STOP").assertIsEnabled()
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        compose.waitUntil(5_000) { compose.onAllNodesWithText("STOP").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("STOP").assertIsNotEnabled()
        compose.onNodeWithText("START").assertIsEnabled()
    }

    @Test fun test04OrbRendersEveryShapeAndVoiceState() {
        compose.onNodeWithText("SESSION TRANSCRIPT").assertIsDisplayed()
        val orb = requireNotNull(compose.activity.debugOrbView) { "Live orb view was not created" }
        val frameSamples = mutableListOf<Float>()
        val fpsSamples = mutableListOf<Int>()
        fun collectFrames() {
            repeat(20) {
                Thread.sleep(40)
                val ms = compose.activity.debugOrbFrameMs
                val fps = compose.activity.debugOrbFps
                if (ms > 0f) frameSamples += ms
                if (fps > 0) fpsSamples += fps
            }
        }
        val shapeNames = listOf("sphere", "cube", "wave", "double-helix", "torus")
        shapeNames.forEachIndexed { index, name ->
            compose.runOnIdle { orb.setMode(0); orb.setShapeIndex(index) }
            collectFrames()
            saveChatScreenshot("orb-shape-$name.png")
        }
        val stateNames = listOf("idle", "listening", "thinking", "speaking", "working", "error")
        stateNames.forEachIndexed { index, name ->
            compose.runOnIdle { orb.setShapeIndex(0); orb.setMode(index) }
            collectFrames()
            saveChatScreenshot("orb-state-$name.png")
        }
        // Exercise pinch-out (1→2→4→8 particle clusters), twist, hold-to-gather and release burst.
        val downTime=android.os.SystemClock.uptimeMillis()
        val down=MotionEvent.obtain(downTime,downTime,MotionEvent.ACTION_DOWN,100f,100f,0)
        orb.onTouchEvent(down);down.recycle()
        val pointerDown=twoFingerEvent(downTime,downTime+10,MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),100f,100f,200f,100f)
        orb.onTouchEvent(pointerDown);pointerDown.recycle()
        val pinchTwist=twoFingerEvent(downTime,downTime+60,MotionEvent.ACTION_MOVE,50f,80f,250f,120f)
        orb.onTouchEvent(pinchTwist);pinchTwist.recycle()
        val pointerUp=twoFingerEvent(downTime,downTime+70,MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),50f,80f,250f,120f)
        orb.onTouchEvent(pointerUp);pointerUp.recycle()
        val holdMove=MotionEvent.obtain(downTime,downTime+600,MotionEvent.ACTION_MOVE,56f,86f,0)
        orb.onTouchEvent(holdMove);holdMove.recycle()
        val release=MotionEvent.obtain(downTime,downTime+700,MotionEvent.ACTION_UP,56f,86f,0)
        orb.onTouchEvent(release);release.recycle()
        val gestures=orb.debugGestureState()
        check(gestures[0]>1f) { "Pinch zoom did not change orb scale: ${gestures[0]}" }
        check(gestures[1]>0.1f) { "Pinch-out did not split particles into multiple clusters: ${gestures[1]}" }
        check(gestures[3]>0.5f) { "Long hold did not gather particles: ${gestures[3]}" }
        check(gestures[4]>0.5f) { "Release did not trigger a burst: ${gestures[4]}" }
        saveChatScreenshot("orb-interaction-split.png")
        orb.resetGestures()
        check(frameSamples.size >= 100) { "Orb frame timing samples missing: ${frameSamples.size}" }
        val sortedFrames = frameSamples.sorted()
        val medianFrameMs = sortedFrames[sortedFrames.size / 2]
        val p95FrameMs = sortedFrames[(kotlin.math.ceil(sortedFrames.size * 0.95).toInt() - 1).coerceAtLeast(0)]
        val medianFps = if (fpsSamples.isEmpty()) 0 else fpsSamples.sorted()[fpsSamples.size / 2]
        val frameReport = File(requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("ci-proof")), "orb-frame-benchmark.txt")
        frameReport.writeText("frames=${frameSamples.size}\nmedian_frame_ms=$medianFrameMs\np95_frame_ms=$p95FrameMs\nmedian_fps=$medianFps\nstates=6\nshapes=5\n")
        compose.runOnIdle { orb.setMode(0); orb.clearShapeOverride(); orb.setVoiceAmplitude(0f) }
    }

    @Test fun test05PiperRasaMaleGeneratesSampleAudio() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val outputDir = requireNotNull(context.getExternalFilesDir("ci-proof"))
        outputDir.mkdirs()
        val keyVault=SecureApiKeyStore(context)
        val dummyKey="ci-only-not-a-real-provider-secret"
        keyVault.put("ci-test",dummyKey)
        check(keyVault.get("ci-test")==dummyKey){"Android Keystore encrypted API-key round-trip failed"}
        val encryptedRecord=context.getSharedPreferences("jarvis_secure_api_keys_v1",android.content.Context.MODE_PRIVATE).getString("key_ci-test","").orEmpty()
        check(encryptedRecord.isNotBlank()&&!encryptedRecord.contains(dummyKey)){"API key was not encrypted at rest"}
        keyVault.delete("ci-test")
        check(!keyVault.isConfigured("ci-test")){"API-key deletion did not clear the vault entry"}
        val voice = requireNotNull(compose.activity.debugPiperTts) { "App Piper Rasa TTS instance unavailable" }
        run {
            val phrase = "வணக்கம். நான் ஜார்விஸ். இது தமிழ் குரல் சோதனை."
            val prewarmLatch = java.util.concurrent.CountDownLatch(1)
            var prewarmReady = false
            var prewarmMs = -1L
            var prewarmError = ""
            voice.prepare { ready, elapsed, error -> prewarmReady = ready; prewarmMs = elapsed; prewarmError = error; prewarmLatch.countDown() }
            check(prewarmLatch.await(120, java.util.concurrent.TimeUnit.SECONDS)) { "Piper Rasa background prewarm timed out" }
            check(prewarmReady) { "Piper Rasa background prewarm failed: $prewarmError" }
            val firstAudioLatencies = (1..20).map { voice.benchmarkFirstAudioMs(phrase) }.sorted()
            val median = (firstAudioLatencies[9] + firstAudioLatencies[10]) / 2
            val p95 = firstAudioLatencies[18]
            val sample = File(outputDir, "piper-rasa-male-sample.wav")
            val metrics = voice.synthesizeWavBlocking(phrase, sample)
            val report = File(outputDir, "piper-rasa-benchmark.txt")
            report.writeText("runs=20\nprewarm_ms=$prewarmMs\nprewarm_note=${prewarmError.ifBlank{"ready"}}\nfirst_audio_warm_runs=20\nfirst_audio_warm_median_ms=$median\nfirst_audio_warm_p95_ms=$p95\nfirst_audio_target_ms=2000\np95_under_target=${p95 < 2000L}\nfull_synthesis_ms=${metrics.synthesisMs}\nsample_rate_hz=${metrics.sampleRate}\nsample_duration_seconds=${metrics.durationSeconds}\nvoice=Piper Rasa Male Medium\nengine=sherpa-onnx\n")
            check(firstAudioLatencies.all { it > 0L }) { "First audio latency measurements were invalid" }
            check(sample.isFile && sample.length() > 10_000L) { "Piper Rasa WAV sample was not generated" }
            check(metrics.sampleRate == 22050) { "Expected 22050 Hz audio, got ${metrics.sampleRate}" }
            check(metrics.durationSeconds > 0.5f) { "Generated sample was unexpectedly short: ${metrics.durationSeconds}s" }
            check(report.isFile && report.length() > 40L) { "20-run TTS benchmark report missing" }
            val tamilSamples = listOf(
                "வணக்கம். நான் நலமாக இருக்கிறேன்.", "நீங்கள் எப்படி இருக்கிறீர்கள்?", "இன்று வானிலை நன்றாக உள்ளது.",
                "உங்கள் பெயர் என்ன?", "நான் உங்களுக்கு உதவுகிறேன்.", "சிறிது நேரம் காத்திருக்கவும்.",
                "இப்போது தொடங்கலாம்.", "நாளை மீண்டும் சந்திப்போம்.", "உங்கள் கோரிக்கை கிடைத்தது.", "மிக்க நன்றி."
            )
            val englishSamples = listOf(
                "Hello. How are you?", "Good morning. Welcome.", "Please tell me your name.",
                "Can you help me today?", "Your phone is ready.", "The network connection is working.",
                "Send the message now.", "Download the video file.", "Your request is complete.", "Thank you. Have a good night."
            )
            val tanglishSamples = listOf(
                "Naan nalla irukken.", "Neenga epdi irukkinga?", "Enakku konjam help venum.",
                "Innaiku weather nalla irukku.", "Jarvis, enna panra?", "Please enakku sollunga.",
                "Naalaiku meet pannalam.", "Unga phone ready ah?", "Idhu romba nalla irukku.", "Nandri, see you tomorrow."
            )
            val sampleReport = StringBuilder("category,index,source_chars,speech_chars,duration_seconds\n")
            listOf("tamil" to tamilSamples, "english" to englishSamples, "tanglish" to tanglishSamples).forEach { (category, phrases) ->
                phrases.forEachIndexed { index, phrase ->
                    val speechText = com.kingston.jarvis.voice.TamilSpeechText.forSpeech(phrase)
                    check(speechText.isNotBlank()) { "$category speech normalization returned blank text at ${index + 1}" }
                    val output = File(outputDir, "voice-${category}-${(index + 1).toString().padStart(2, '0')}.wav")
                    val generated = voice.synthesizeWavBlocking(speechText, output)
                    check(output.isFile && output.length() > 2_000L) { "$category WAV sample ${index + 1} missing" }
                    sampleReport.append("$category,${index + 1},${phrase.length},${speechText.length},${generated.durationSeconds}\n")
                }
            }
            File(outputDir, "voice-samples-report.csv").writeText(sampleReport.toString())
            val longSpeech = com.kingston.jarvis.voice.TamilSpeechText.forSpeech((1..130).joinToString(" ") { "வணக்கம்" })
            check(longSpeech.length > 900) { "Long reply speech text was truncated before synthesis" }
            val longWav = File(outputDir, "voice-long-reply.wav")
            val longMetrics = voice.synthesizeWavBlocking(longSpeech, longWav)
            check(longWav.isFile && longMetrics.durationSeconds > 5f) { "Long reply WAV was not synthesized completely" }
            android.util.Log.i("JarvisPiperTtsTest", "Generated 30 Tamil/English/Tanglish WAV samples plus a long-reply WAV")
            android.util.Log.i("JarvisPiperTtsTest", "Piper Rasa prewarm=${prewarmMs}ms; 20-run warm first-audio median=${median}ms p95=${p95}ms; full=${metrics.synthesisMs}ms")
        }
    }

    @Test fun test06SherpaTamilStreamingAsrTranscribesAndBenchmarks20Runs() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val outputDir = requireNotNull(context.getExternalFilesDir("ci-proof"))
        outputDir.mkdirs()
        val sample = File(outputDir, "piper-rasa-male-sample.wav")
        if (!sample.isFile || sample.length() < 10_000L) {
            val tts = PiperRasaTamilTts(context)
            try { tts.synthesizeWavBlocking("வணக்கம். நான் ஜார்விஸ். இது தமிழ் குரல் சோதனை.", sample) }
            finally { tts.release() }
        }
        val bytes = sample.readBytes()
        check(bytes.size > 44) { "Piper sample WAV is truncated" }
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val sampleRate = header.getInt(24)
        val dataSize = header.getInt(40).coerceAtMost(bytes.size - 44)
        check(sampleRate == 22050) { "Unexpected Piper WAV sample rate: $sampleRate" }
        val pcm = ByteBuffer.wrap(bytes, 44, dataSize).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val sourceSamples = FloatArray(pcm.remaining()) { pcm.get().toInt() / 32768f }
        val targetCount = (sourceSamples.size * 16000.0 / sampleRate).toInt()
        val samples = FloatArray(targetCount) { index ->
            val position = index * sampleRate / 16000.0
            val left = position.toInt().coerceIn(0, sourceSamples.lastIndex)
            val right = (left + 1).coerceAtMost(sourceSamples.lastIndex)
            val fraction = (position - left).toFloat()
            sourceSamples[left] * (1f - fraction) + sourceSamples[right] * fraction
        }
        awaitAppTamilAsr()
        val asr = requireNotNull(compose.activity.debugSherpaAsr) { "App sherpa ASR instance unavailable" }
        check(asr.isReady) { "App sherpa ASR is not ready" }
        val samplesWithPause = samples + FloatArray(16000 * 2)
        val metrics = (1..20).map { asr.transcribeSamples(samplesWithPause, 16000) }
        check(metrics.all { it.transcript.isNotBlank() && it.firstPartialMs > 0L }) { "Streaming ASR did not produce partial/final text in all 20 runs" }
        val tamilRuns = metrics.count { item -> item.transcript.any { it in '\u0B80'..'\u0BFF' } }
        check(tamilRuns >= 15) { "Tamil-script recognition was inconsistent: $tamilRuns/20 runs" }
        fun median(values: List<Long>): Long { val sorted = values.sorted(); return sorted[sorted.size / 2] }
        fun p95(values: List<Long>): Long { val sorted = values.sorted(); return sorted[(kotlin.math.ceil(sorted.size * 0.95).toInt() - 1).coerceAtLeast(0)] }
        val partial = metrics.map { it.firstPartialMs }
        val finalization = metrics.map { it.finalizationMs }
        val total = metrics.map { it.totalProcessingMs }
        val audioSeconds = samples.size.toDouble() / 16000.0
        val report = File(outputDir, "asr-benchmark.txt")
        report.writeText("runs=20\nmodel=Tiny Malaysian STT Transducer\nrevision=932ac5e\nlicense=Apache-2.0\nchunk_ms=320\nendpoint_silence_ms=2200\ncontinuous_turns_with_trailing_pause=20\npause_silence_ms=2000\nsample_audio_seconds=$audioSeconds\nfirst_partial_median_ms=${median(partial)}\nfirst_partial_p95_ms=${p95(partial)}\nfinalization_median_ms=${median(finalization)}\nfinalization_p95_ms=${p95(finalization)}\ntotal_processing_median_ms=${median(total)}\ntotal_processing_p95_ms=${p95(total)}\ntamil_script_runs=$tamilRuns\n")
        check(report.isFile && report.length() > 80L) { "20-run local ASR benchmark report missing" }
        android.util.Log.i("JarvisSherpaAsrTest", "20-run Tamil ASR: first partial p95=${p95(partial)}ms; finalization p95=${p95(finalization)}ms; Tamil-script=$tamilRuns/20")
    }

    @Test fun test01TemporaryInviteAccountLogsInAndGetsRealCloudReply() {
        compose.activity.getSharedPreferences("jarvis_cloud_v1", android.content.Context.MODE_PRIVATE)
            .edit().remove("token").remove("email").apply()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        val configFile = File(requireNotNull(compose.activity.getExternalFilesDir(null)), "jarvis-ci-auth.json")
        check(configFile.isFile) { "CI auth config missing from app external files" }
        val config = org.json.JSONObject(configFile.readText())
        val email = config.getString("email")
        val password = config.getString("password")
        val invite = config.getString("invite")

        compose.onNodeWithText("Email").performTextInput(email)
        compose.onNodeWithText("Password · 10+ characters").performTextInput(password)
        compose.onNodeWithText("Name · invite registration").performTextInput("JARVIS CI Temporary")
        compose.onNodeWithText("Invite code · registration only").performTextInput(invite)
        compose.onNodeWithText("JOIN WITH INVITE").performClick()
        val registrationErrors = listOf(
            "Registration failed:",
            "That invite code is invalid or expired.",
            "That email is already registered.",
            "No connection. Check your internet and try again."
        )
        compose.waitUntil(90_000) {
            compose.onAllNodesWithText("SESSION TRANSCRIPT").fetchSemanticsNodes().isNotEmpty() ||
                registrationErrors.any { compose.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().isNotEmpty() }
        }
        val registrationSucceeded = compose.onAllNodesWithText("SESSION TRANSCRIPT").fetchSemanticsNodes().isNotEmpty()
        if (!registrationSucceeded) {
            val visibleError = registrationErrors.firstOrNull { compose.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().isNotEmpty() } ?: "no registration result was rendered"
            error("Temporary CI account registration failed: $visibleError; credential values are suppressed")
        }
        compose.onNodeWithText("CHAT").performClick()
        val expected = "JARVIS LIVE CLOUD REPLY VERIFIED"
        val prompt = "Reply with exactly this text and nothing else: $expected"
        compose.onNodeWithText("Message JARVIS…").performTextInput(prompt)
        compose.onNodeWithText("SEND").performClick()
        compose.onNodeWithText(prompt).assertIsDisplayed()
        saveChatScreenshot("chat-message-bubble.png")
        compose.waitUntil(60_000) {
            compose.onAllNodesWithText("Thinking…").fetchSemanticsNodes().isEmpty()
        }
        val errors = compose.onAllNodesWithText("Cloud error:", substring = true).fetchSemanticsNodes()
        check(errors.isEmpty()) { "Cloud error: authenticated cloud request failed; inspect emulator-instrumentation.log (credentials redacted)" }
        val verifiedReplyCount = compose.onAllNodesWithText(expected, substring = true).fetchSemanticsNodes().size
        check(verifiedReplyCount >= 2) { "Expected exact cloud reply was not rendered; found $verifiedReplyCount matching semantics nodes" }
        saveChatScreenshot("chat-cloud-ai-reply.png")
    }
}
