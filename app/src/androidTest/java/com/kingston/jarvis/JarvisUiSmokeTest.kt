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
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.kingston.jarvis.voice.PiperRasaTamilTts

@RunWith(AndroidJUnit4::class)
class JarvisUiSmokeTest {
    private fun saveChatScreenshot(name: String) {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: error("Screenshot capture failed: $name")
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("ci-proof") ?: error("No external files directory")
        dir.mkdirs()
        FileOutputStream(File(dir, name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun enableIsolatedSmokeSession() {
        // Grant only inside the GitHub emulator; this does not touch the physical phone.
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
            InstrumentationRegistry.getInstrumentation().targetContext.packageName,
            Manifest.permission.RECORD_AUDIO
        )
        // The first UI smoke test only needs a local authenticated shell; no network call is made.
        compose.activity.getSharedPreferences("jarvis_cloud_v1", android.content.Context.MODE_PRIVATE)
            .edit().putString("token", "ci-ui-only-invalid-token").remove("email").apply()
        compose.activity.getSharedPreferences("jarvis_chat_history_v1", android.content.Context.MODE_PRIVATE)
            .edit().clear().apply()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
    }

    @Test fun liveIsLandingAndSettingsShowsBuildMetadata() {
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
    }

    @Test fun orbRendersEveryShapeAndVoiceState() {
        compose.onNodeWithText("SESSION TRANSCRIPT").assertIsDisplayed()
        val orb = requireNotNull(compose.activity.debugOrbView) { "Live orb view was not created" }
        val shapeNames = listOf("sphere", "cube", "wave", "double-helix", "torus")
        shapeNames.forEachIndexed { index, name ->
            compose.runOnIdle { orb.setMode(0); orb.setShapeIndex(index) }
            Thread.sleep(450)
            saveChatScreenshot("orb-shape-$name.png")
        }
        val stateNames = listOf("idle", "listening", "thinking", "speaking", "working", "error")
        stateNames.forEachIndexed { index, name ->
            compose.runOnIdle { orb.setShapeIndex(0); orb.setMode(index) }
            Thread.sleep(450)
            saveChatScreenshot("orb-state-$name.png")
        }
        compose.runOnIdle { orb.setMode(0); orb.clearShapeOverride(); orb.setVoiceAmplitude(0f) }
    }

    @Test fun piperRasaMaleGeneratesSampleAudio() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val outputDir = requireNotNull(context.getExternalFilesDir("ci-proof"))
        outputDir.mkdirs()
        val sample = File(outputDir, "piper-rasa-male-sample.wav")
        val voice = PiperRasaTamilTts(context)
        try {
            val metrics = voice.synthesizeWavBlocking("வணக்கம். நான் ஜார்விஸ். இது தமிழ் குரல் சோதனை.", sample)
            check(sample.isFile && sample.length() > 10_000L) { "Piper Rasa WAV sample was not generated" }
            check(metrics.sampleRate == 22050) { "Expected 22050 Hz audio, got ${metrics.sampleRate}" }
            check(metrics.durationSeconds > 0.5f) { "Generated sample was unexpectedly short: ${metrics.durationSeconds}s" }
            android.util.Log.i("JarvisPiperTtsTest", "Piper Rasa sample verified: ${metrics.sampleRate} Hz, ${metrics.durationSeconds}s, ${metrics.synthesisMs}ms")
        } finally {
            voice.release()
        }
    }

    @Test fun temporaryInviteAccountLogsInAndGetsRealCloudReply() {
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
        compose.waitUntil(90_000) {
            compose.onAllNodesWithText("SESSION TRANSCRIPT").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Registration failed:", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        check(compose.onAllNodesWithText("SESSION TRANSCRIPT").fetchSemanticsNodes().isNotEmpty()) {
            "Temporary CI account registration failed; credentials are never logged"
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
