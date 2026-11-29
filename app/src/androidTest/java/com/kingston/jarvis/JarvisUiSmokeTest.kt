package com.kingston.jarvis

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNode
import androidx.compose.ui.test.hasSetTextAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JarvisUiSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun enableIsolatedDummySession() {
        // A deliberately invalid test-only token: no real account, email or invite is used.
        compose.activity.getSharedPreferences("jarvis_cloud_v1", android.content.Context.MODE_PRIVATE)
            .edit().putString("token", "ci-invalid-token").apply()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
    }

    @Test fun liveIsLandingAndSettingsShowsBuildMetadata() {
        compose.onNodeWithText("LIVE VOICE SESSION").assertExists()
        compose.onNodeWithText("CHAT").assertExists()
        compose.onNodeWithText("VOICE").assertExists()
        compose.onNodeWithText("⚙").performClick()
        compose.onNodeWithText("SETTINGS").assertExists()
        compose.onNodeWithText("Account").assertExists()
        compose.onNodeWithText("API Options").assertExists()
        compose.onNodeWithText("About").assertExists()
        compose.onNodeWithText("versionCode 2", substring = true).assertExists()
        compose.onNodeWithText("build", substring = true).assertExists()
    }

    @Test fun chatShowsUserBubbleAndRealUnauthorizedCloudError() {
        compose.onNodeWithText("CHAT").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("CI cloud error probe")
        compose.onNodeWithText("SEND").performClick()
        // The user's bubble is rendered before the asynchronous network request completes.
        compose.onNodeWithText("CI cloud error probe").assertExists()
        // Invalid CI-only bearer token must produce the actual HTTP authentication error.
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Cloud error:", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Cloud error:", substring = true).assertExists()
    }
}
