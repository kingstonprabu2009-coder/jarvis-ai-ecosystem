package com.kingston.jarvis

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import androidx.test.platform.app.InstrumentationRegistry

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

    @Before fun enableIsolatedDummySession() {
        // Deliberately invalid CI-only bearer token; never a real account or invite.
        compose.activity.getSharedPreferences("jarvis_cloud_v1", android.content.Context.MODE_PRIVATE)
            .edit().putString("token", "ci-invalid-token").apply()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
    }

    @Test fun liveIsLandingAndSettingsShowsBuildMetadata() {
        compose.onNodeWithText("LIVE VOICE SESSION").assertIsDisplayed()
        compose.onNodeWithText("CHAT").assertIsDisplayed()
        compose.onNodeWithText("VOICE").assertIsDisplayed()
        compose.onNodeWithText("⚙").performClick()
        compose.onNodeWithText("SETTINGS").assertIsDisplayed()
        compose.onNodeWithText("Account").assertIsDisplayed()
        compose.onNodeWithText("API Options").assertIsDisplayed()
        compose.onNodeWithText("About").assertIsDisplayed()
        compose.onNodeWithText("versionCode 2", substring = true).assertIsDisplayed()
    }

    @Test fun chatShowsUserBubbleAndRealUnauthorizedCloudError() {
        compose.onNodeWithText("CHAT").performClick()
        compose.onNodeWithText("Message JARVIS…").performTextInput("CI cloud error probe")
        compose.onNodeWithText("SEND").performClick()
        // The user's bubble is rendered before the asynchronous request completes.
        compose.onNodeWithText("CI cloud error probe").assertIsDisplayed()
        saveChatScreenshot("chat-message-bubble.png")
        // The invalid CI-only bearer token must produce the actual HTTP authentication error.
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Cloud error:", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Cloud error:", substring = true).assertIsDisplayed()
        saveChatScreenshot("chat-cloud-error.png")
    }
}
