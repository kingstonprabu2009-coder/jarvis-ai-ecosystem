package com.kingston.jarvis

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.io.FileOutputStream
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.Manifest
import android.app.NotificationManager
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.BeforeClass
import org.junit.AfterClass
import org.junit.FixMethodOrder
import org.junit.runners.MethodSorters
import org.junit.Rule
import org.junit.runner.Description
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.rules.Timeout
import org.junit.runners.model.Statement
import androidx.test.rule.GrantPermissionRule
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import com.kingston.jarvis.voice.FakeVoiceEngine
import com.kingston.jarvis.voice.LiveSessionRuntime
import com.kingston.jarvis.voice.LiveVoiceForegroundService
import com.kingston.jarvis.voice.GeminiLiveVoiceClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.Response
import okhttp3.OkHttpClient
import okhttp3.tls.HeldCertificate
import okhttp3.tls.HandshakeCertificates
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import com.kingston.jarvis.security.SecureApiKeyStore
import com.kingston.jarvis.brain.CloudBrainClient
import com.kingston.jarvis.brain.KnowledgeItem
import com.kingston.jarvis.brain.BrainTask
import com.kingston.jarvis.brain.BrainTaskStore
import com.kingston.jarvis.brain.PromptLibraryEntry
import com.kingston.jarvis.brain.PromptLibraryStore
import com.kingston.jarvis.media.EditProjectStore
import com.kingston.jarvis.media.VideoEditProject
import com.kingston.jarvis.media.VideoSegment
import com.kingston.jarvis.media.VideoTrack
import com.kingston.jarvis.media.TimedCaption
import com.kingston.jarvis.media.VideoEditor
import com.kingston.jarvis.media.ChatAttachmentProcessor
import com.kingston.jarvis.media.MeeshoReelPromptBuilder
import com.kingston.jarvis.control.DeviceCommandType
import com.kingston.jarvis.workspace.WorkspaceFolderStore

@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class JarvisUiSmokeTest {
    companion object {
        @BeforeClass @JvmStatic fun clearChatHistoryBeforeSuite() {
            MainActivity.voiceEngineFactoryForTests = { FakeVoiceEngine() }
            MainActivity.directAsrInjectionForTests = false
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val context = instrumentation.targetContext
            val skipWizard = InstrumentationRegistry.getArguments().getString("skip_first_run_setup_wizard") == "true"
            context.getSharedPreferences("jarvis_test_flags", android.content.Context.MODE_PRIVATE)
                .edit().putBoolean("skip_first_run_setup_wizard", skipWizard).commit()
            check(skipWizard) { "CI must explicitly pass -e skip_first_run_setup_wizard true" }
            // Start and seed the in-memory backend before the Compose rule launches MainActivity.
            // Changing the endpoint after launch and recreating MainActivity leaves ActivityScenario
            // STOPPED on the emulator; the unauthenticated screen then cascades into later test failures.
            val endpoint = LocalMockCloudServer.start()
            check(endpoint.startsWith("http://127.0.0.1:")) { "CI backend must be the in-process loopback mock" }
            context.getSharedPreferences("jarvis_cloud_v1", android.content.Context.MODE_PRIVATE)
                .edit().remove("token").remove("email").putString("endpoint", endpoint).commit()
            // Clear persisted chat before the Compose rule launches MainActivity.
            context.getSharedPreferences("jarvis_chat_history_v1", android.content.Context.MODE_PRIVATE)
                .edit().clear().commit()
        }
        @AfterClass @JvmStatic fun clearVoiceTestOverrides() {
            MainActivity.directAsrInjectionForTests = false
            MainActivity.voiceEngineFactoryForTests = null
            InstrumentationRegistry.getInstrumentation().targetContext
                .getSharedPreferences("jarvis_test_flags", android.content.Context.MODE_PRIVATE)
                .edit().remove("skip_first_run_setup_wizard").commit()
        }
    }

    private fun SemanticsNodeInteraction.scrollToAndAssertDisplayed(): SemanticsNodeInteraction {
        performScrollTo()
        assertIsDisplayed()
        return this
    }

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

    private val composeRule = createAndroidComposeRule<MainActivity>()
    private val independentAuthFixtureRule = object : TestRule {
        override fun apply(base: Statement, description: Description): Statement = object : Statement() {
            override fun evaluate() {
                val context=InstrumentationRegistry.getInstrumentation().targetContext
                authenticateLocalMockFixture(context,CloudBrainClient(context),description.methodName)
                base.evaluate()
            }
        }
    }
    @get:Rule val permissionAndActivityRule: TestRule = RuleChain
        .outerRule(independentAuthFixtureRule)
        .around(GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS))
        .around(composeRule)
    private val compose get() = composeRule
    @Volatile private var testSherpaAsr: com.kingston.jarvis.voice.SherpaTamilAsr? = null
    @get:Rule val perTestTimeout = Timeout(5, TimeUnit.MINUTES)

    @Before fun enableIsolatedSmokeSession() {
        // Wait for an actual visible app surface: the login form for test01, or
        // the authenticated transcript for the independently authenticated tests.
        val visibleSurface = runCatching {
            compose.waitUntil(30_000) {
                runCatching {
                    val resumed = compose.activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
                    val loginVisible = compose.onAllNodesWithText("Email").fetchSemanticsNodes().isNotEmpty()
                    val liveVisible = compose.onAllNodesWithText("SESSION TRANSCRIPT").fetchSemanticsNodes().isNotEmpty()
                    resumed && (loginVisible || liveVisible)
                }.getOrDefault(false)
            }
        }
        if (visibleSurface.isFailure) {
            // Preserve the failure and attach evidence; never turn a timeout into a pass.
            runCatching { compose.onRoot(useUnmergedTree = true).printToLog("jarvis-login-timeout-semantics") }
            runCatching { saveChatScreenshot("test01-login-timeout.png") }
            val loginNodes = runCatching { compose.onAllNodesWithText("Email").fetchSemanticsNodes().size }.getOrDefault(-1)
            val liveNodes = runCatching { compose.onAllNodesWithText("SESSION TRANSCRIPT").fetchSemanticsNodes().size }.getOrDefault(-1)
            throw AssertionError("Timed out waiting for visible login/live UI; login_email_nodes=$loginNodes live_transcript_nodes=$liveNodes; semantics tree and screenshot captured.", visibleSurface.exceptionOrNull())
        }
        val loginVisible = compose.onAllNodesWithText("Email").fetchSemanticsNodes().isNotEmpty()
        if (loginVisible) compose.onNodeWithText("Email").assertIsDisplayed()
        else compose.onNodeWithText("SESSION TRANSCRIPT").assertIsDisplayed()
        compose.waitForIdle()
    }

    private fun awaitAppTamilAsr() {
        val asr = requireNotNull(testSherpaAsr) { "Instrumentation Sherpa ASR instance was not created" }
        if (!asr.isReady) {
            val done = CountDownLatch(1)
            val result = AtomicReference<String>("ASR initialization callback did not complete")
            asr.prepare { outcome -> result.set(outcome.exceptionOrNull()?.message ?: "ready"); done.countDown() }
            check(done.await(90, TimeUnit.SECONDS)) { "Sherpa ASR initialization timed out in an ASR-specific test" }
            check(asr.isReady) { "Sherpa ASR initialization failed: ${result.get()}" }
        }
        check(asr.isReady) { "App's local sherpa-onnx Tamil ASR did not become ready" }
    }

    private fun authenticateLocalMockFixture(context: android.content.Context, cloud: CloudBrainClient, label: String) {
        val prefs=context.getSharedPreferences("jarvis_cloud_v1",android.content.Context.MODE_PRIVATE)
        val endpointPresent=prefs.getString("endpoint","").orEmpty().isNotBlank()
        check(endpointPresent) { "Local auth fixture $label failed: endpoint_configured=false response_status=not_attempted token_present=false" }
        val unique=System.currentTimeMillis()
        val email="ci-$label-$unique@example.invalid"
        val testPass="fixture-only-$label-$unique-123456"
        val invite="local-mock-one-use-invite-$label-$unique"
        prefs.edit().remove("token").remove("email").commit()
        val registerLatch=CountDownLatch(1);val registerResult=AtomicReference<Pair<Boolean,String>?>(null)
        cloud.register(email,"JARVIS CI $label Fixture",testPass,invite){ok,message->registerResult.set(ok to message);registerLatch.countDown()}
        check(registerLatch.await(30,TimeUnit.SECONDS)) { "Local auth fixture $label register timeout response_status=unknown token_present=${prefs.getString("token","").orEmpty().isNotBlank()}" }
        val registered=requireNotNull(registerResult.get())
        val registerStatus=LocalMockCloudServer.authResponseStatus("register")
        val registerTokenPresent=prefs.getString("token","").orEmpty().isNotBlank()
        android.util.Log.i("JarvisAuthTest","fixture=$label register_success=${registered.first} response_status=$registerStatus token_present=$registerTokenPresent")
        check(registered.first && registerTokenPresent) { "Local auth fixture $label registration failed: ${registered.second}; response_status=$registerStatus token_present=$registerTokenPresent" }
        prefs.edit().remove("token").commit()
        val loginLatch=CountDownLatch(1);val loginResult=AtomicReference<Pair<Boolean,String>?>(null)
        cloud.login(email,testPass){ok,message->loginResult.set(ok to message);loginLatch.countDown()}
        check(loginLatch.await(30,TimeUnit.SECONDS)) { "Local auth fixture $label login timeout response_status=unknown token_present=${prefs.getString("token","").orEmpty().isNotBlank()}" }
        val loggedIn=requireNotNull(loginResult.get())
        val tokenPresent=prefs.getString("token","").orEmpty().isNotBlank()
        val cloudLoggedIn=cloud.isLoggedIn()
        val loginStatus=LocalMockCloudServer.authResponseStatus("login")
        android.util.Log.i("JarvisAuthTest","fixture=$label login_success=${loggedIn.first} response_status=$loginStatus token_present=$tokenPresent cloud_logged_in=$cloudLoggedIn")
        check(loggedIn.first && tokenPresent && cloudLoggedIn) { "Local auth fixture $label login failed: ${loggedIn.second}; response_status=$loginStatus token_present=$tokenPresent cloud_logged_in=$cloudLoggedIn" }
    }

    @Test fun test01LocalMockInviteAccountLogsInAndGetsLocalMockReply() {
        val context = compose.activity
        val prefs = context.getSharedPreferences("jarvis_cloud_v1", android.content.Context.MODE_PRIVATE)
        check(prefs.getString("token", "").orEmpty().isNotBlank()) { "Test01 auth fixture did not seed a session token" }
        check(CloudBrainClient(context).isLoggedIn()) { "Test01 auth fixture did not establish authenticated state" }
        compose.onNodeWithText("SESSION TRANSCRIPT").assertIsDisplayed()
        compose.onNodeWithText("CHAT").assertIsDisplayed()
        compose.onNodeWithText("VOICE").assertIsDisplayed()
        compose.onNodeWithText("CHAT").performClick()
        val prompt = "Please confirm in one short sentence that you received this local mock test message."
        compose.onNodeWithText("Message JARVIS…").performTextInput(prompt)
        compose.onNodeWithText("SEND").performClick()
        compose.waitUntil(5_000) {
            val node=compose.onNodeWithTag("chat-draft-input").fetchSemanticsNode()
            node.config[SemanticsProperties.EditableText].text.isEmpty()
        }
        compose.onNodeWithText(prompt).assertIsDisplayed()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Thinking…").fetchSemanticsNodes().isNotEmpty() || compose.onAllNodesWithTag("chat-assistant-message").fetchSemanticsNodes().any { node -> node.config[SemanticsProperties.Text].any { it.text.isNotBlank() } } }
        saveChatScreenshot("chat-message-bubble.png")
        fun assistantReplyTexts():List<String> = compose.onAllNodesWithTag("chat-assistant-message").fetchSemanticsNodes().mapNotNull { node ->
            node.config[SemanticsProperties.Text].joinToString(" ") { annotated -> annotated.text }.trim()
        }
        compose.waitUntil(125_000) {
            assistantReplyTexts().any { it.isNotBlank() && it!="Thinking…" } &&
                compose.onAllNodesWithText("Thinking…").fetchSemanticsNodes().isEmpty()
        }
        val errors = compose.onAllNodesWithText("Cloud error:", substring = true).fetchSemanticsNodes()
        check(errors.isEmpty()) { "Local mock request failed; inspect emulator-instrumentation.log (credentials redacted)" }
        val actualMockReply = assistantReplyTexts().firstOrNull { it.isNotBlank() && it!="Thinking…" }
            ?: error("Local mock reply was not rendered in the JARVIS assistant bubble")
        File(requireNotNull(compose.activity.getExternalFilesDir("ci-proof")), "chat-local-mock-reply.txt")
            .writeText(actualMockReply + "\n")
        saveChatScreenshot("chat-local-mock-ai-reply.png")
        val historyPrefs=compose.activity.getSharedPreferences("jarvis_chat_history_v1",android.content.Context.MODE_PRIVATE)
        val persistedHistory=historyPrefs.getString("messages","").orEmpty()
        check(persistedHistory.contains(prompt)&&persistedHistory.contains(actualMockReply)){"Chat history did not persist the user prompt and actual assistant response"}
        val restoredHistory = loadChatHistory(compose.activity)
        check(restoredHistory.any { it.first == prompt && it.second == actualMockReply }) {
            "Chat history loader did not restore the exact user prompt and assistant response"
        }
        compose.onNodeWithText("CHAT").performClick()
        compose.onNodeWithText(prompt).assertIsDisplayed()
        compose.waitUntil(5_000){compose.onAllNodesWithTag("chat-assistant-message").fetchSemanticsNodes().any{node->node.config[SemanticsProperties.Text].any{it.text==actualMockReply}}}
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
        compose.activity.getSharedPreferences("jarvis_cloud_v1", android.content.Context.MODE_PRIVATE).edit().putString("role", "admin").apply()
        compose.onNodeWithText("⚙").performClick()
        compose.onNodeWithText("SETTINGS").assertIsDisplayed()
        compose.onNodeWithText("ADVANCED SETTINGS  →").scrollToAndAssertDisplayed().performClick()
        compose.onNodeWithText("Account").scrollToAndAssertDisplayed()
        // Settings content stays expanded; verify admin tools and the encrypted vault render.
        compose.onNodeWithText("ADMIN CLOUD TOOLS").scrollToAndAssertDisplayed()
        compose.onNodeWithText("API Key Vault is preserved but hidden", substring = true).scrollToAndAssertDisplayed()
        compose.onNodeWithText("About").scrollToAndAssertDisplayed()
        // Build metadata is below the fold on some emulator densities. Scroll it into
        // the semantics tree, then assert the rendered value without a flaky viewport check.
        val expectedBuildMetadata = "versionCode ${BuildConfig.VERSION_CODE}"
        check(BuildConfig.VERSION_CODE > 0) { "BuildConfig versionCode must be positive" }
        compose.onNodeWithText(expectedBuildMetadata, substring = true).performScrollTo().assertExists()
        compose.onNodeWithText("⚙").performClick()
        compose.onNodeWithText("ADVANCED SETTINGS  →").scrollToAndAssertDisplayed().performClick()
        compose.onNodeWithText("OPEN DIAGNOSTICS  →").assertIsDisplayed().performClick()
        compose.onNodeWithText("DIAGNOSTICS").assertIsDisplayed()
        compose.onNodeWithText("LIVE device performance · NEEDS-USER-TEST").scrollToAndAssertDisplayed()
        compose.onNodeWithText("Orb FPS:", substring = true).scrollToAndAssertDisplayed()
        compose.onNodeWithText("Mic-end → first audio write:", substring = true).scrollToAndAssertDisplayed()
        compose.onNodeWithText("← ADVANCED SETTINGS").scrollToAndAssertDisplayed().performClick()
        compose.waitForIdle()
        try {
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("← SETTINGS").fetchSemanticsNodes().isNotEmpty()
            }
        } catch (failure: AssertionError) {
            compose.onRoot(useUnmergedTree = true).printToLog("test02-after-diagnostics-back")
            throw failure
        }
        compose.onNodeWithText("← SETTINGS").scrollToAndAssertDisplayed()
        compose.onNodeWithText("ADVANCED SETTINGS").scrollToAndAssertDisplayed()
        compose.onNodeWithText("Tamil/Tanglish auto-correction", substring = true).scrollToAndAssertDisplayed()
        compose.onNodeWithText("Misheard phrase").assertDoesNotExist()
        compose.onNodeWithText("Correct phrase").assertDoesNotExist()
        compose.onNodeWithText("SAVE MY CORRECTION").assertDoesNotExist()
        compose.onNodeWithText("CLEAR LOCAL CORRECTION MEMORY").assertDoesNotExist()
        compose.onNodeWithText("MANAGE ALL APP PERMISSIONS").scrollToAndAssertDisplayed().performClick()
        compose.onNodeWithText("APP PERMISSIONS").assertIsDisplayed()
        check(compose.onAllNodesWithText("MICROPHONE · ALLOWED").fetchSemanticsNodes().isNotEmpty()) { "Permission screen did not show the actual granted microphone state" }
        check(compose.onAllNodesWithText("NOTIFICATIONS · ALLOWED").fetchSemanticsNodes().isNotEmpty()) { "Permission screen did not show the actual granted notification state" }
        compose.onNodeWithText("← SETTINGS").performClick()
        compose.onNodeWithText("OPEN WORKSPACE FILES").scrollToAndAssertDisplayed().performClick()
        compose.onNodeWithTag("workspace-screen-title").assertIsDisplayed()
        compose.onNodeWithText("OPEN FILES").assertExists()
        compose.onNodeWithText("OPEN MEMORY").assertDoesNotExist()
        compose.onNodeWithText("OPEN TASKS").assertDoesNotExist()
        compose.onNodeWithText("OPEN VIDEO EDITOR").assertDoesNotExist()
        compose.onNodeWithText("MEMORY").assertDoesNotExist()
        compose.onNodeWithText("TASKS").assertDoesNotExist()
        compose.onNodeWithText("VIDEO EDITOR").assertDoesNotExist()
        compose.onNodeWithText("LIBRARY").assertDoesNotExist()
        compose.onNodeWithText("OPEN FILES").performClick()
        compose.onNodeWithText("WORKSPACE FILES · ON DEVICE").assertIsDisplayed()
        compose.onNodeWithText("CHOOSE FOLDER").assertExists()
        val pickerIntent=androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
            .createIntent(InstrumentationRegistry.getInstrumentation().targetContext,null)
        check(pickerIntent.action==android.content.Intent.ACTION_OPEN_DOCUMENT_TREE){"Workspace must use the Android SAF tree picker"}
        check(WorkspaceFolderStore.classify(false,false,false)==WorkspaceFolderStore.Status.NONE_CHOSEN)
        check(WorkspaceFolderStore.classify(true,true,true)==WorkspaceFolderStore.Status.CHOSEN)
        check(WorkspaceFolderStore.classify(true,false,false)==WorkspaceFolderStore.Status.PERMISSION_LOST)
        check(WorkspaceFolderStore.classify(true,true,false)==WorkspaceFolderStore.Status.FOLDER_DELETED)
        val declaredPermissions=InstrumentationRegistry.getInstrumentation().targetContext.packageManager
            .getPackageInfo(InstrumentationRegistry.getInstrumentation().targetContext.packageName,android.content.pm.PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty()
        check(declaredPermissions.none{it=="android.permission.MANAGE_EXTERNAL_STORAGE"}){"Workspace must not request broad storage access"}
        compose.onNodeWithText("← WORKSPACE").performClick()
        compose.onNodeWithText("CHAT").performClick()
        compose.onNodeWithText("CHAT · TEXT + MEDIA").assertIsDisplayed()
        compose.onNodeWithText("Official docs").assertDoesNotExist()
        compose.activity.getSharedPreferences("jarvis_cloud_v1", android.content.Context.MODE_PRIVATE).edit().putString("role", "user").apply()
    }

    @Test fun test03BackgroundServicePersistsAndNotificationCanStopIt() {
        compose.onNodeWithText("SESSION TRANSCRIPT").assertIsDisplayed()
        compose.onNodeWithText("START").performClick()
        compose.onNodeWithText("STOP").assertIsEnabled()
        compose.waitUntil(8_000) { LiveSessionRuntime.isActive && LiveSessionRuntime.foregroundServiceActive }
        check(LiveVoiceForegroundService.wakeLockHeldForTests) { "Live foreground service did not hold a partial wake lock" }
        val manager=compose.activity.getSystemService(NotificationManager::class.java)
        compose.waitUntil(5_000) { manager.activeNotifications.any { it.id==LiveVoiceForegroundService.NOTIFICATION_ID } }
        val liveNotification=manager.activeNotifications.first { it.id==LiveVoiceForegroundService.NOTIFICATION_ID }.notification
        check(liveNotification.actions.any { it.title.toString()=="STOP" }) { "Foreground Live notification has no STOP action" }
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        check(LiveSessionRuntime.isActive && LiveSessionRuntime.foregroundServiceActive && LiveVoiceForegroundService.wakeLockHeldForTests) { "Backgrounding unexpectedly stopped Live, foreground service, or wake lock" }
        val power = compose.activity.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
        check(power.isWakeLockLevelSupported(android.os.PowerManager.PARTIAL_WAKE_LOCK)) { "Device does not support the required partial wake lock" }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.executeShellCommand("input keyevent 223").close()
        Thread.sleep(1_000)
        check(LiveSessionRuntime.isActive && LiveSessionRuntime.foregroundServiceActive && LiveVoiceForegroundService.wakeLockHeldForTests) { "Screen-off event stopped the Live session or released its wake lock" }
        automation.executeShellCommand("input keyevent 224").close()
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        compose.waitUntil(5_000) { compose.onAllNodesWithText("STOP").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("STOP").assertIsEnabled()
        // Send the same PendingIntent exposed by the notification to simulate its STOP action.
        manager.activeNotifications.first { it.id==LiveVoiceForegroundService.NOTIFICATION_ID }
            .notification.actions.first { it.title.toString()=="STOP" }.actionIntent.send()
        compose.waitUntil(5_000) { !LiveSessionRuntime.isActive }
        compose.onNodeWithText("STOP").assertIsNotEnabled()
        compose.onNodeWithText("START").assertIsEnabled()
        compose.waitUntil(5_000) { manager.activeNotifications.none { it.id==LiveVoiceForegroundService.NOTIFICATION_ID } }
    }

    @Test fun test04OrbStaysSphereAndRendersEveryVoiceState() {
        compose.onNodeWithText("SESSION TRANSCRIPT").assertIsDisplayed()
        compose.onNodeWithText("VOICE").performClick()
        compose.onNodeWithText("GEMINI LIVE VOICE").scrollToAndAssertDisplayed()
        compose.onNodeWithText("TEST GEMINI LIVE VOICE · TAMIL + ENGLISH").scrollToAndAssertDisplayed()
        compose.onNodeWithText("⚙").performClick()
        compose.onNodeWithText("ADVANCED SETTINGS  →").scrollToAndAssertDisplayed().performClick()
        compose.onNodeWithTag("live-pause-slider").scrollToAndAssertDisplayed()
        compose.onNodeWithText("LIVE").performClick()
        compose.waitUntil(10_000) {
            val live=compose.activity.debugOrbView
            live!=null&&live.isAttachedToWindow&&live.isShown&&live.width>0&&live.height>0
        }
        val orb=requireNotNull(compose.activity.debugOrbView) { "Live orb view was not created" }
        compose.runOnIdle { check(orb.isAttachedToWindow&&orb.isShown&&orb.width>0&&orb.height>0) { "Live orb view is not attached/shown: ${orb.debugRenderState()}" } }
        val frameSamples = mutableListOf<Float>()
        fun collectFrames() {
            orb.resetFrameSamples()
            val deadline=System.currentTimeMillis()+5000L
            var samples=orb.debugFrameSamples()
            while(samples.size<3&&System.currentTimeMillis()<deadline){Thread.sleep(40);samples=orb.debugFrameSamples()}
            if(samples.size<3)throw AssertionError("Orb produced fewer than 3 real frame intervals: ${orb.debugRenderState()}")
            frameSamples += samples.filter { it.isFinite()&&it>0f&&it<1000f }
        }
        check(orb.debugTransparentSurface()) { "Orb surface must remain transparent: ${orb.debugRenderState()}" }
        val legacyShapeRequests = 0..4
        legacyShapeRequests.forEach { index ->
            compose.runOnIdle { orb.setMode(0); orb.setShapeIndex(index) }
            check(orb.debugShapeIndex() == 0) { "Orb must stay a sphere for every legacy shape request" }
            collectFrames()
            saveChatScreenshot("orb-sphere-lock-$index.png")
        }
        val stateNames = listOf("idle", "listening", "thinking", "speaking", "working", "error")
        stateNames.forEachIndexed { index, name ->
            compose.runOnIdle { orb.setShapeIndex(0); orb.setMode(index) }
            collectFrames()
            saveChatScreenshot("orb-state-$name.png")
        }
        // Exercise pinch-out (1→2→4→8 particle clusters), twist, hold-to-gather and release burst.
        val downTime=android.os.SystemClock.uptimeMillis()
        val down=MotionEvent.obtain(downTime,downTime,MotionEvent.ACTION_DOWN,160f,200f,0)
        orb.onTouchEvent(down);down.recycle()
        val pointerDown=twoFingerEvent(downTime,downTime+10,MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),160f,200f,240f,200f)
        orb.onTouchEvent(pointerDown);pointerDown.recycle()
        val pinch2=twoFingerEvent(downTime,downTime+30,MotionEvent.ACTION_MOVE,140f,180f,260f,220f)
        orb.onTouchEvent(pinch2);pinch2.recycle()
        check(orb.debugClusterCount()==2) { "First pinch step should split into 2 clusters, got ${orb.debugClusterCount()}" }
        val pinch4=twoFingerEvent(downTime,downTime+50,MotionEvent.ACTION_MOVE,110f,160f,290f,240f)
        orb.onTouchEvent(pinch4);pinch4.recycle()
        check(orb.debugClusterCount()==4) { "Second pinch step should split into 4 clusters, got ${orb.debugClusterCount()}" }
        val pinch8=twoFingerEvent(downTime,downTime+70,MotionEvent.ACTION_MOVE,65f,140f,335f,260f)
        orb.onTouchEvent(pinch8);pinch8.recycle()
        check(orb.debugClusterCount()==8) { "Third pinch step should split into 8 clusters, got ${orb.debugClusterCount()}" }
        val pointerUp=twoFingerEvent(downTime,downTime+80,MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),65f,140f,335f,260f)
        orb.onTouchEvent(pointerUp);pointerUp.recycle()
        val holdMove=MotionEvent.obtain(downTime,downTime+600,MotionEvent.ACTION_MOVE,70f,145f,0)
        orb.onTouchEvent(holdMove);holdMove.recycle()
        val release=MotionEvent.obtain(downTime,downTime+700,MotionEvent.ACTION_UP,70f,145f,0)
        orb.onTouchEvent(release);release.recycle()
        val gestures=orb.debugGestureState()
        check(gestures[0]>1f) { "Pinch zoom did not change orb scale: ${gestures[0]}" }
        check(gestures[1]>0.76f) { "Pinch-out did not reach the 8-cluster split: ${gestures[1]}" }
        check(kotlin.math.abs(gestures[5])>0.1f) { "Two-finger twist did not rotate the orb: ${gestures[5]}" }
        check(gestures[3]>0.5f) { "Long hold did not gather particles: ${gestures[3]}" }
        check(gestures[4]>0.5f) { "Release did not trigger a burst: ${gestures[4]}" }
        saveChatScreenshot("orb-interaction-split.png")
        orb.resetGestures()
        check(frameSamples.size >= 30) { "Orb renderer frame timing samples missing: ${frameSamples.size}" }
        val sortedFrames = frameSamples.sorted()
        val medianFrameMs = sortedFrames[sortedFrames.size / 2]
        val p95FrameMs = sortedFrames[(kotlin.math.ceil(sortedFrames.size * 0.95).toInt() - 1).coerceAtLeast(0)]
        val medianFps = if (medianFrameMs <= 0f) 0 else (1000f / medianFrameMs).toInt()
        val frameReport = File(requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("ci-proof")), "orb-frame-benchmark.txt")
        frameReport.writeText("frames=${frameSamples.size}\nmedian_frame_ms=$medianFrameMs\np95_frame_ms=$p95FrameMs\nmedian_fps=$medianFps\nstates=6\nshapes=1\nlegacy_shape_requests=5\ntransparent_surface=true\n")
        compose.runOnIdle { orb.setMode(0); orb.clearShapeOverride(); orb.setVoiceAmplitude(0f) }
    }

    @Test fun test05FakeVoiceEnginePreservesTamilEnglishAndTanglishText() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val keyVault=SecureApiKeyStore(context)
        val dummyKey="ci-only-not-a-real-provider-secret"
        keyVault.put("ci-test",dummyKey)
        check(keyVault.get("ci-test")==dummyKey){"Android Keystore encrypted API-key round-trip failed"}
        val encryptedRecord=context.getSharedPreferences("jarvis_secure_api_keys_v1",android.content.Context.MODE_PRIVATE).getString("key_ci-test","").orEmpty()
        check(encryptedRecord.isNotBlank()&&!encryptedRecord.contains(dummyKey)){"API key was not encrypted at rest"}
        keyVault.delete("ci-test")
        check(!keyVault.isConfigured("ci-test")){"API-key deletion did not clear the vault entry"}
        val editStore=EditProjectStore(context)
        val sampleProject=VideoEditProject(segments=listOf(VideoSegment(Uri.parse("content://ci-test/clip"),100L,900L,1.25f,true,"Sample shirt","₹299","Blue cotton","PAN_LEFT")),sfxUris=listOf(Uri.parse("content://ci-test/sfx")),aspectRatio="9:16",speed=1.25f,speedRamp=true,saturation=12f,lightness=-4f,title="Sample",caption=MeeshoReelPromptBuilder.REQUIRED_CAPTION)
        editStore.save(sampleProject)
        check(editStore.load()==sampleProject){"Video edit project autosave/restore did not preserve timeline settings"}
        editStore.clear()
        val localTasks=BrainTaskStore(context)
        val sampleTask=BrainTask(title="CI offline task")
        localTasks.save(listOf(sampleTask))
        check(localTasks.load()==listOf(sampleTask)){"Offline task list did not persist"}
        localTasks.save(emptyList())
        val prompts=PromptLibraryStore(context)
        val samplePrompt=PromptLibraryEntry(category="Video",title="CI prompt",prompt="Use only supplied product details.")
        prompts.save(listOf(samplePrompt))
        check(prompts.load()==listOf(samplePrompt)){"Local prompt library did not persist"}
        prompts.save(emptyList())

        val engine=requireNotNull(compose.activity.debugVoiceEngine as? FakeVoiceEngine){"Instrumentation must inject FakeVoiceEngine"}
        val phrases=listOf("வணக்கம். நான் ஜார்விஸ். இது தமிழ் குரல் சோதனை.","Hello. Your app is ready.","Naan good ah irukken. Enakku help venum.")
        var firstAudio=0
        var completed=0
        val failures=mutableListOf<String>()
        phrases.forEach { phrase->engine.speak(phrase,{firstAudio++},{completed++},{failures+=it}) }
        check(engine.spokenTexts.takeLast(phrases.size)==phrases){"FakeVoiceEngine changed or truncated Tamil/English/Tanglish source text"}
        check(firstAudio==phrases.size&&completed==phrases.size&&failures.isEmpty()){"FakeVoiceEngine lifecycle callbacks were incomplete: first=$firstAudio complete=$completed failures=$failures"}
        prepareAsrReferenceFixtures()
    }

    @Test fun test05aFakeVoiceEnginePreservesEnglishTanglishLexiconAndLongReplies() {
        val engine=requireNotNull(compose.activity.debugVoiceEngine as? FakeVoiceEngine){"FakeVoiceEngine was not injected"}
        val englishSamples=listOf(
            "Hello. How are you?", "Good morning. Welcome.", "Please tell me your name.",
            "Can you help me today?", "Your phone is ready.", "The network connection is working.",
            "Send the message now.", "Download the video file.", "Your request is complete.", "Thank you. Have a good night."
        )
        val tanglishSamples=listOf(
            "Naan good ah irukken.", "Neenga epdi irukkinga today?", "Enakku konjam help venum.",
            "Innaiku weather nalla irukku.", "Jarvis, enna panra?", "Please enakku sollunga.",
            "Naalaiku meet pannalam.", "Unga phone ready ah?", "Idhu romba good ah irukku.", "Nandri, see you tomorrow."
        )
        val phrases=englishSamples+tanglishSamples
        val firstBefore=engine.firstAudioCallbacks
        val completeBefore=engine.completionCallbacks
        val failures=mutableListOf<String>()
        phrases.forEach { phrase->engine.speak(phrase,{},{},{failures+=it}) }
        check(engine.spokenTexts.takeLast(phrases.size)==phrases){"Gemini voice input did not preserve the original English and Tanglish words"}
        check(engine.firstAudioCallbacks-firstBefore==phrases.size&&engine.completionCallbacks-completeBefore==phrases.size&&failures.isEmpty()){"Fake voice callbacks did not complete all 20 language samples"}
        val englishLexicon=com.kingston.jarvis.voice.VoiceLexiconData.englishPronunciations()
        val appLexicon=com.kingston.jarvis.voice.VoiceLexiconData.appNames()
        val thunglishLexicon=com.kingston.jarvis.voice.VoiceLexiconData.thunglishWords()
        check(englishLexicon.size>=100){"Reviewed English lexicon must retain at least 100 entries"}
        check(appLexicon.size==25){"Reviewed app-name lexicon must retain exactly 25 entries"}
        check(thunglishLexicon.size>=90&&thunglishLexicon["kekudha"]=="கேக்குதா"){"Reviewed Tanglish lexicon was incomplete"}
        val longReply=(1..130).joinToString(" "){"வணக்கம்"}
        val firstLong=engine.firstAudioCallbacks
        val completeLong=engine.completionCallbacks
        engine.speak(longReply,{},{},{throw AssertionError("FakeVoiceEngine rejected a long reply: $it")})
        check(engine.spokenTexts.last()==longReply&&longReply.split(Regex("\\s+")).size==130){"Long reply was truncated before Gemini Live"}
        check(engine.firstAudioCallbacks==firstLong+1&&engine.completionCallbacks==completeLong+1){"Long reply did not complete its voice lifecycle"}
    }

    @Test fun test05bDirectAsrTextFlowsThroughBrainAndFakeVoiceEngine() {
        val engine = requireNotNull(compose.activity.debugVoiceEngine as? FakeVoiceEngine) {
            "Instrumentation must inject FakeVoiceEngine instead of opening Gemini Live"
        }
        val spokenBefore = engine.spokenTexts.size
        val firstAudioBefore = engine.firstAudioCallbacks
        val completedBefore = engine.completionCallbacks
        val transcript = "சூரிய ஒளி செடிகளுக்கு எப்படி உதவுகிறது என்று சொல்லு"
        MainActivity.directAsrInjectionForTests = true
        try {
            compose.onNodeWithText("START").performClick()
            compose.waitUntil(10_000) { compose.activity.debugAsrTextInjector != null }
            requireNotNull(compose.activity.debugAsrTextInjector) { "Direct ASR text injection hook was not installed" }.invoke(transcript)
            compose.waitUntil(30_000) {
                val streamedSpeech = engine.spokenTexts.drop(spokenBefore).joinToString(" ")
                streamedSpeech.contains("வணக்கம்") && streamedSpeech.contains("CI stream ready.") &&
                    engine.completionCallbacks > completedBefore
            }
            compose.waitForIdle()
            // Live intentionally speaks the first complete sentence, then the remainder.
            // Verify the complete spoken stream instead of incorrectly expecting one speak() call.
            val spoken = engine.spokenTexts.drop(spokenBefore).joinToString(" ")
            check(spoken.contains("வணக்கம்") && spoken.contains("CI stream ready.")) {
                "FakeVoiceEngine did not receive the complete local brain reply: $spoken"
            }
            check(engine.firstAudioCallbacks > firstAudioBefore) { "FakeVoiceEngine did not signal first audio" }
            check(engine.completionCallbacks > completedBefore) { "FakeVoiceEngine did not complete the voice turn" }
            compose.onNodeWithText("YOU: $transcript").assertIsDisplayed()
            compose.onNodeWithText("JARVIS: $spoken").assertIsDisplayed()
            File(asrProofDir(), "direct-asr-voice-engine-report.txt").writeText(
                "asr_input=$transcript\nvoice_engine=FakeVoiceEngine\nspoken_reply=$spoken\n" +
                    "first_audio_callbacks=${engine.firstAudioCallbacks-firstAudioBefore}\n" +
                    "completed_turns=${engine.completionCallbacks-completedBefore}\n" +
                    "task_voice_status=STARTED_AND_COMPLETED\n" +
                    "stuck_reason=none\n"
            )
        } finally {
            MainActivity.directAsrInjectionForTests = false
            compose.activity.debugAsrTextInjector = null
            if (compose.onAllNodesWithText("STOP").fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithText("STOP").performClick()
            }
        }
    }

    private fun prepareAsrReferenceFixtures() {
        val outputDir=asrProofDir()
        val names=buildList {
            add("voice-tamil-01.wav")
            for(index in 1..10){
                add("voice-english-${index.toString().padStart(2,'0')}.wav")
                add("voice-mixed-${index.toString().padStart(2,'0')}.wav")
            }
        }
        val assets=InstrumentationRegistry.getInstrumentation().context.assets
        names.forEach { name ->
            assets.open("asr-reference/$name").use { source ->
                File(outputDir,name).outputStream().use { target -> source.copyTo(target) }
            }
        }
    }

    private fun asrProofDir(): File {
        val dir = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("ci-proof"))
        dir.mkdirs()
        return dir
    }

    private fun readyTestAsr(): com.kingston.jarvis.voice.SherpaTamilAsr {
        // Each ASR benchmark releases its recognizer in finally; create a fresh instance for
        // the next test instead of trying to prepare an already-disposed native recognizer.
        testSherpaAsr?.release()
        // Sherpa model assets are packaged in the target APK, not the instrumentation APK.
        val testContext = InstrumentationRegistry.getInstrumentation().targetContext
        val fresh = com.kingston.jarvis.voice.SherpaTamilAsr(testContext)
        testSherpaAsr = fresh
        awaitAppTamilAsr()
        return requireNotNull(testSherpaAsr).also {
            check(it.isReady) { "Instrumentation sherpa ASR is not ready" }
        }
    }

    private fun load16kWav(file: File): FloatArray {
        check(file.isFile && file.length() > 2_000L) { "Multilingual ASR WAV missing: ${file.name}" }
        val wav = file.readBytes()
        check(wav.size > 44) { "Multilingual ASR WAV is truncated: ${file.name}" }
        val h = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        val sourceRate = h.getInt(24)
        check(sourceRate > 0) { "Invalid WAV sample rate: ${file.name}" }
        val count = h.getInt(40).coerceAtMost(wav.size - 44) / 2
        val pcm16 = ByteBuffer.wrap(wav, 44, count * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val source = FloatArray(pcm16.remaining()) { pcm16.get().toInt() / 32768f }
        val targetCount = (source.size * 16000.0 / sourceRate).toInt().coerceAtLeast(1)
        return FloatArray(targetCount) { i ->
            val position = i * sourceRate / 16000.0
            val left = position.toInt().coerceIn(0, source.lastIndex)
            val right = (left + 1).coerceAtMost(source.lastIndex)
            val fraction = (position - left).toFloat()
            source[left] * (1f - fraction) + source[right] * fraction
        }
    }

    private fun repeatedPcm(source: FloatArray, seconds: Int): FloatArray {
        val target = seconds * 16_000
        return FloatArray(target) { index -> source[index % source.size] }
    }

    private fun wordCount(text: String) = text.trim().split(Regex("\\s+")).count { it.isNotBlank() }

    private fun appendLongSpeechRow(row: String) {
        val report = File(asrProofDir(), "live-long-speech-report.csv")
        if (!report.exists()) report.writeText("language,duration_seconds,legacy_segment_count,words_before_segmented,words_after_single_stream,word_delta,transcript_chars,automatic_endpoint_segments\n")
        report.appendText(row + "\n")
    }

    @Test fun test06ABenchmarkFiveTamilStreamingRuns() {
        val outputDir = asrProofDir()
        prepareAsrReferenceFixtures()
        val sample = File(outputDir, "voice-tamil-01.wav")
        check(sample.isFile && sample.length() > 44L) { "Tamil ASR reference WAV is truncated" }
        val sampleHeader = ByteBuffer.wrap(sample.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        check(sampleHeader.getInt(24) == 22050) { "Unexpected Tamil ASR reference WAV sample rate: ${sampleHeader.getInt(24)}" }
        File(outputDir, "live-long-speech-report.csv").delete()
        val samples = load16kWav(sample)
        val asr = readyTestAsr()
        val phaseStarted = android.os.SystemClock.elapsedRealtime()
        android.util.Log.i("JarvisSherpaAsrTest", "phase_begin=baseline_five_runs")
        try {
            val samplesWithPause = samples + FloatArray(16000 * 2)
            val metrics = (1..5).map { run ->
                android.util.Log.i("JarvisSherpaAsrTest", "phase=baseline run=$run/5")
                asr.transcribeSamples(samplesWithPause, 16000)
            }
            check(metrics.all { it.transcript.isNotBlank() && it.firstPartialMs > 0L }) { "Streaming ASR did not produce partial/final text in all 5 runs" }
            val tamilRuns = metrics.count { item -> item.transcript.any { it in '\u0B80'..'\u0BFF' } }
            check(tamilRuns >= 4) { "Tamil-script recognition was inconsistent: $tamilRuns/5 runs (minimum 80%)" }
            fun median(values: List<Long>): Long { val sorted = values.sorted(); return sorted[sorted.size / 2] }
            fun p95(values: List<Long>): Long { val sorted = values.sorted(); return sorted[(kotlin.math.ceil(sorted.size * 0.95).toInt() - 1).coerceAtLeast(0)] }
            val partial = metrics.map { it.firstPartialMs }
            val finalization = metrics.map { it.finalizationMs }
            val total = metrics.map { it.totalProcessingMs }
            val audioSeconds = samples.size.toDouble() / 16000.0
            val report = File(outputDir, "asr-benchmark.txt")
            report.writeText("runs=5\nmodel=Tiny Malaysian STT Transducer\nrevision=932ac5e\nlicense=Apache-2.0\nchunk_ms=320\nendpoint_silence_ms=${com.kingston.jarvis.voice.VoiceActivityGate.END_OF_SPEECH_SILENCE_MS}\ncontinuous_turns_with_trailing_pause=5\npause_silence_ms=2000\nsynthetic_trailing_pause_ms=2000\nsample_audio_seconds=$audioSeconds\nfirst_partial_median_ms=${median(partial)}\nfirst_partial_p95_ms=${p95(partial)}\nfinalization_median_ms=${median(finalization)}\nfinalization_p95_ms=${p95(finalization)}\ntotal_processing_median_ms=${median(total)}\ntotal_processing_p95_ms=${p95(total)}\ntamil_script_runs=$tamilRuns\n")
            check(report.isFile && report.length() > 80L && report.readText().contains("runs=5\n")) { "5-run local ASR benchmark report missing" }
            android.util.Log.i("JarvisSherpaAsrTest", "5-run Tamil ASR: first partial p95=${p95(partial)}ms; finalization p95=${p95(finalization)}ms; Tamil-script=$tamilRuns/5")
        } finally {
            android.util.Log.i("JarvisSherpaAsrTest", "phase_end=baseline_five_runs elapsed_ms=${android.os.SystemClock.elapsedRealtime() - phaseStarted}")
            asr.release()
            check(!asr.isReady) { "Sherpa recognizer remained ready after baseline test release" }
        }
    }

    @Test fun test06BMultilingualEnglishAndTanglishRecognitionCorpus() {
        prepareAsrReferenceFixtures()
        val outputDir = asrProofDir()
        val asr = readyTestAsr()
        val started = android.os.SystemClock.elapsedRealtime()
        android.util.Log.i("JarvisSherpaAsrTest", "phase_begin=multilingual_twenty_samples")
        try {
            val englishAnchors = listOf("hello" to "ஹலோ", "morning" to "மார்னிங்", "name" to "நேம்", "help" to "ஹெல்ப்", "phone" to "ஃபோன்", "network" to "நெட்வொர்க்", "message" to "மெசேஜ்", "video" to "வீடியோ", "request" to "ரிக்வெஸ்ட்", "thank" to "தேங்க்")
            val mixedAnchors = listOf("good" to "குட்", "today" to "டுடே", "help" to "ஹெல்ப்", "weather" to "வெதர்", "jarvis" to "ஜார்விஸ்", "please" to "ப்ளீஸ்", "meet" to "மீட்", "phone" to "ஃபோன்", "good" to "குட்", "tomorrow" to "டுமாரோ")
            val rows = mutableListOf<String>()
            var englishAnchorHits = 0
            var mixedAnchorHits = 0
            for (i in 1..10) {
                android.util.Log.i("JarvisSherpaAsrTest", "phase=multilingual sample=$i/10 language=english")
                val englishPcm = load16kWav(File(outputDir, "voice-english-${i.toString().padStart(2, '0')}.wav"))
                val englishResult = asr.transcribeSamples(englishPcm + FloatArray(16000 * 2), 16000).transcript
                val (englishLatin, englishTamil) = englishAnchors[i - 1]
                val englishHit = englishResult.isNotBlank() && (englishResult.lowercase().contains(englishLatin) || englishResult.contains(englishTamil))
                if (englishHit) englishAnchorHits++
                rows += "english,$i,$englishLatin/$englishTamil,$englishHit,${englishResult.replace(',', ' ')}"

                android.util.Log.i("JarvisSherpaAsrTest", "phase=multilingual sample=$i/10 language=tanglish")
                val mixedPcm = load16kWav(File(outputDir, "voice-mixed-${i.toString().padStart(2, '0')}.wav"))
                val mixedResult = asr.transcribeSamples(mixedPcm + FloatArray(16000 * 2), 16000).transcript
                val (mixedLatin, mixedTamil) = mixedAnchors[i - 1]
                val mixedHit = mixedResult.isNotBlank() && (mixedResult.lowercase().contains(mixedLatin) || mixedResult.contains(mixedTamil))
                if (mixedHit) mixedAnchorHits++
                rows += "mixed,$i,$mixedLatin/$mixedTamil,$mixedHit,${mixedResult.replace(',', ' ')}"
            }
            File(outputDir, "asr-multilingual-report.csv").writeText("category,index,anchor,anchor_hit,transcript\n" + rows.joinToString("\n") + "\n")
            android.util.Log.i("JarvisSherpaAsrTest", "Multilingual ASR anchors: English=$englishAnchorHits/10; mixed=$mixedAnchorHits/10; blank results are counted as misses")
            check(englishAnchorHits >= 7) { "English recognition anchor coverage was $englishAnchorHits/10; expected at least 7/10" }
            check(mixedAnchorHits >= 5) { "Tanglish/English code-switch anchor coverage was $mixedAnchorHits/10; expected at least 5/10" }
        } finally {
            android.util.Log.i("JarvisSherpaAsrTest", "phase_end=multilingual_twenty_samples elapsed_ms=${android.os.SystemClock.elapsedRealtime() - started}")
            asr.release()
        }
    }

    @Test fun test06CPersistentStreamReusesDecoderAcrossThreeUtterances() {
        prepareAsrReferenceFixtures()
        val outputDir = asrProofDir()
        val asr = readyTestAsr()
        try {
            val started = android.os.SystemClock.elapsedRealtime()
            android.util.Log.i("JarvisSherpaAsrTest", "phase_begin=persistent_stream_three_utterances")
            val tamilSample = load16kWav(File(outputDir, "voice-tamil-01.wav"))
            val persistentParts = asr.transcribeSegmentsOnPersistentStream(
                listOf(tamilSample, load16kWav(File(outputDir, "voice-mixed-01.wav")), tamilSample.copyOf())
            )
            check(persistentParts.size == 3 && persistentParts.all { it.isNotBlank() }) {
                "Persistent sherpa stream did not produce all three utterances after decoder resets"
            }
            File(outputDir, "persistent-stream-report.txt").writeText("persistent_stream_segments=${persistentParts.size}\npersistent_stream_nonempty_transcripts=${persistentParts.count { it.isNotBlank() }}/3\n")
            File(outputDir, "live-pause-report.txt").writeText(
                "configured_pause_scenarios_ms=500,1000,1500,2000\nincomplete_phrase_minimum_ms=2500\nsimple_command_pause_ms=500\n" +
                    "persistent_stream_segments=3\npersistent_stream_nonempty_transcripts=${persistentParts.count { it.isNotBlank() }}/3\n" +
                    "long_speech_cases=Tamil/Tanglish x 10/20/42 seconds; 42s includes margin beyond two 20s minimum-duration endpoint windows\n" +
                    "long_speech_method=continuous prerecorded ASR reference PCM; not physical microphone capture\npause_test_method=deterministic elapsed-time detector unit tests; not physical microphone capture\n"
            )
            android.util.Log.i("JarvisSherpaAsrTest", "phase_end=persistent_stream_three_utterances elapsed_ms=${android.os.SystemClock.elapsedRealtime() - started}")
        } finally { asr.release() }
    }

    private fun runShortSpeechComparison(language: String, fileName: String) {
        val outputDir = asrProofDir()
        val asr = readyTestAsr()
        try {
            val source = load16kWav(File(outputDir, fileName))
            for (seconds in listOf(10, 20)) {
                val started = android.os.SystemClock.elapsedRealtime()
                android.util.Log.i("JarvisSherpaAsrTest", "phase_begin=short_comparison language=$language seconds=$seconds")
                val continuous = repeatedPcm(source, seconds)
                val segmentSize = 160_000
                val segmentCount = (continuous.size + segmentSize - 1) / segmentSize
                val legacyTexts = (0 until segmentCount).map { index ->
                    val begin = index * segmentSize
                    asr.transcribeSamples(continuous.copyOfRange(begin, minOf(begin + segmentSize, continuous.size)), 16000).transcript
                }
                val metrics = asr.transcribeSamples(continuous, 16000)
                val transcript = metrics.transcript
                val beforeWords = legacyTexts.sumOf(::wordCount)
                val afterWords = wordCount(transcript)
                check(transcript.isNotBlank()) { "$language $seconds-second continuous speech returned an empty transcript" }
                appendLongSpeechRow("$language,$seconds,${legacyTexts.size},$beforeWords,$afterWords,${afterWords-beforeWords},${transcript.length},${metrics.endpointSegments}")
                android.util.Log.i("JarvisSherpaAsrTest", "phase_end=short_comparison language=$language seconds=$seconds elapsed_ms=${android.os.SystemClock.elapsedRealtime() - started}")
            }
        } finally { asr.release() }
    }

    @Test fun test06DTamilTenAndTwentySecondComparisons() = runShortSpeechComparison("tamil", "voice-tamil-01.wav")

    @Test fun test06ETanglishTenAndTwentySecondComparisons() = runShortSpeechComparison("tanglish", "voice-mixed-01.wav")

    private fun runFortyTwoSecondLegacySegments(language: String, fileName: String) {
        val outputDir = asrProofDir()
        val asr = readyTestAsr()
        val phaseStarted = android.os.SystemClock.elapsedRealtime()
        try {
            val continuous = repeatedPcm(load16kWav(File(outputDir, fileName)), 42)
            val segmentSize = 160_000
            val segmentCount = (continuous.size + segmentSize - 1) / segmentSize
            val transcripts = (0 until segmentCount).map { index ->
                val segmentStarted = android.os.SystemClock.elapsedRealtime()
                android.util.Log.i("JarvisSherpaAsrTest", "phase=legacy_42s language=$language segment=${index + 1}/$segmentCount begin")
                val begin = index * segmentSize
                asr.transcribeSamples(continuous.copyOfRange(begin, minOf(begin + segmentSize, continuous.size)), 16000).transcript.also {
                    android.util.Log.i("JarvisSherpaAsrTest", "phase=legacy_42s language=$language segment=${index + 1}/$segmentCount elapsed_ms=${android.os.SystemClock.elapsedRealtime() - segmentStarted}")
                }
            }
            check(transcripts.size == 5) { "$language 42-second legacy comparison must preserve all five 10-second segments; got ${transcripts.size}" }
            File(outputDir, "live-long-$language-42-legacy.txt").writeText(transcripts.joinToString("\n"))
            android.util.Log.i("JarvisSherpaAsrTest", "phase_end=legacy_42s language=$language segments=${transcripts.size} elapsed_ms=${android.os.SystemClock.elapsedRealtime() - phaseStarted}")
        } finally { asr.release() }
    }

    private fun runFortyTwoSecondContinuous(language: String, fileName: String) {
        val outputDir = asrProofDir()
        val legacyFile = File(outputDir, "live-long-$language-42-legacy.txt")
        check(legacyFile.isFile) { "$language 42-second legacy segment report is missing" }
        val legacyTexts = legacyFile.readText().lines()
        check(legacyTexts.size == 5) { "$language 42-second legacy comparison is incomplete: ${legacyTexts.size}/5 segments" }
        val asr = readyTestAsr()
        try {
            val started = android.os.SystemClock.elapsedRealtime()
            android.util.Log.i("JarvisSherpaAsrTest", "phase_begin=continuous_42s language=$language")
            val continuous = repeatedPcm(load16kWav(File(outputDir, fileName)), 42)
            val metrics = asr.transcribeSamples(continuous, 16000)
            val transcript = metrics.transcript
            val beforeWords = legacyTexts.sumOf(::wordCount)
            val afterWords = wordCount(transcript)
            check(transcript.isNotBlank()) { "$language 42-second continuous speech returned an empty transcript" }
            check(metrics.endpointSegments >= 2) {
                "$language 42-second continuous stream did not reset at both configured 20-second endpoints: ${metrics.endpointSegments}"
            }
            appendLongSpeechRow("$language,42,${legacyTexts.size},$beforeWords,$afterWords,${afterWords-beforeWords},${transcript.length},${metrics.endpointSegments}")
            android.util.Log.i("JarvisSherpaAsrTest", "phase_end=continuous_42s language=$language elapsed_ms=${android.os.SystemClock.elapsedRealtime() - started} endpoint_segments=${metrics.endpointSegments}")
        } finally { asr.release() }
    }

    @Test fun test06FTamilFortyTwoSecondLegacySegments() = runFortyTwoSecondLegacySegments("tamil", "voice-tamil-01.wav")
    @Test fun test06GTamilFortyTwoSecondContinuousEndpointReset() = runFortyTwoSecondContinuous("tamil", "voice-tamil-01.wav")
    @Test fun test06HTanglishFortyTwoSecondLegacySegments() = runFortyTwoSecondLegacySegments("tanglish", "voice-mixed-01.wav")
    @Test fun test06ITanglishFortyTwoSecondContinuousEndpointReset() = runFortyTwoSecondContinuous("tanglish", "voice-mixed-01.wav")

    @Test fun test07VideoEditorExports1080pWithSfxAndOverlays() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val proofDir=requireNotNull(context.getExternalFilesDir("ci-proof"))
        val sampleVideo=File(proofDir,"jarvis-ci-video.mp4")
        val sampleSfx=File(proofDir,"jarvis-ci-sfx.wav")
        check(sampleVideo.isFile&&sampleVideo.length()>2_000L){"CI synthetic video input missing"}
        check(sampleSfx.isFile&&sampleSfx.length()>500L){"CI synthetic SFX input missing"}
        val project=VideoEditProject(
            segments=listOf(VideoSegment(Uri.fromFile(sampleVideo),0L,1_800L,1f,true,"Sample T-shirt","₹299","Supplied sample detail",timedCaptions=listOf(TimedCaption("Timed caption proof",200L,1_500L,"POP")),transitionInMs=250L,transitionOutMs=250L)),
            sfxUris=listOf(Uri.fromFile(sampleSfx)),aspectRatio="9:16",speed=1f,speedRamp=true,
            saturation=8f,lightness=2f,hue=4f,title="CI export",caption=MeeshoReelPromptBuilder.REQUIRED_CAPTION,
            meeshoMode=true,muteSourceAudio=true,
            videoTracks=listOf(VideoTrack("Overlay Track 2",listOf(VideoSegment(Uri.fromFile(sampleVideo),0L,1_800L)),offsetMs=250L,opacity=0.72f,scale=0.36f))
        )
        val projectStore=EditProjectStore(context)
        projectStore.save(project)
        val restoredProject=requireNotNull(projectStore.load()){"Multitrack editor autosave could not be restored"}
        check(restoredProject.videoTracks.size==1&&restoredProject.videoTracks.first().offsetMs==250L&&restoredProject.videoTracks.first().scale==0.36f){"Video overlay track did not survive autosave"}
        check(restoredProject.segments.first().timedCaptions.single().text=="Timed caption proof"&&restoredProject.segments.first().transitionInMs==250L){"Timed caption/transition settings did not survive autosave"}
        projectStore.clear()
        val latch=CountDownLatch(1)
        val result=java.util.concurrent.atomic.AtomicReference<Result<com.kingston.jarvis.media.VideoExportResult>?>(null)
        val progress=java.util.concurrent.ConcurrentLinkedQueue<String>()
        VideoEditor(context).exportProject(project,{progress.add(it)},{result.set(it);latch.countDown()})
        check(latch.await(180,TimeUnit.SECONDS)){"Media3 1080p export timed out"}
        val exported=result.get()?.getOrThrow()?:error("Media3 export returned no output")
        val output=exported.file
        check(output.isFile&&output.length()>10_000L){"1080p MP4 output missing or too small"}
        check(exported.mediaStoreUri!=null){"Export was not published to the user-visible Movies/JARVIS library"}
        val retriever=MediaMetadataRetriever()
        val width:Int
        val height:Int
        val duration:Long
        val rotation:Int
        try{
            retriever.setDataSource(output.absolutePath)
            width=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?:0
            height=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?:0
            rotation=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()?:0
            duration=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0L
        }finally{retriever.release()}
        val displayWidth=if(rotation%180==0)width else height
        val displayHeight=if(rotation%180==0)height else width
        File(proofDir,"video-edit-export-encoded.mp4").writeBytes(output.readBytes())
        check(displayWidth==1080&&displayHeight==1920){"Expected portrait display 1080x1920, encoded=${width}x${height}, rotation=$rotation, display=${displayWidth}x${displayHeight}"}
        check(duration>=1_000L){"Export duration is unexpectedly short: ${duration}ms"}
        val extractor=MediaExtractor()
        var videoTracks=0;var audioTracks=0
        try{
            extractor.setDataSource(output.absolutePath)
            for(i in 0 until extractor.trackCount){
                val mime=extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                if(mime.startsWith("video/"))videoTracks++
                if(mime.startsWith("audio/"))audioTracks++
            }
        }finally{extractor.release()}
        check(videoTracks==1&&audioTracks>=1){"Expected one composited video output plus SFX audio; got video=$videoTracks audio=$audioTracks"}
        check(progress.any{it.contains("2 video tracks")}){"Export progress did not confirm two composited video tracks: ${progress.joinToString(" | ")}"}
        File(proofDir,"video-edit-export-1080p.mp4").writeBytes(output.readBytes())
        File(proofDir,"video-edit-report.txt").writeText("output=${output.name}\nbytes=${output.length()}\nencoded_width=$width\nencoded_height=$height\nrotation=$rotation\ndisplay_width=$displayWidth\ndisplay_height=$displayHeight\nduration_ms=$duration\nvideo_tracks=$videoTracks\naudio_tracks=$audioTracks\nsource_video_tracks=2\ntimed_captions=1\nfade_transition_ms=250\nmedia_store_uri=${exported.mediaStoreUri}\nprogress=${progress.joinToString(" | ")}\n")
        android.util.Log.i("JarvisVideoEditTest","Media3 export verified: encoded=${width}x${height}, rotation=$rotation, display=${displayWidth}x${displayHeight}, ${duration}ms, videoTracks=$videoTracks, audioTracks=$audioTracks")
    }

    @Test fun test08KnowledgeLibrarySearchSaveAndCitedAnswer() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val attachmentImage=File(context.cacheDir,"jarvis-chat-attachment-ci.jpg")
        val bitmap=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888)
        try { attachmentImage.outputStream().use{check(bitmap.compress(Bitmap.CompressFormat.JPEG,90,it)){"Could not create attachment test image"}} } finally { bitmap.recycle() }
        val imagePayload=ChatAttachmentProcessor.prepare(context,listOf(Uri.fromFile(attachmentImage))).single()
        check(imagePayload.imageDataUris.single().startsWith("data:image/jpeg;base64,")){"Photo attachment was not converted to a compact image payload"}
        val proofDir=requireNotNull(context.getExternalFilesDir("ci-proof"))
        val sampleVideo=File(proofDir,"jarvis-ci-video.mp4")
        check(sampleVideo.isFile){"Video attachment fixture missing"}
        val videoPayload=ChatAttachmentProcessor.prepare(context,listOf(Uri.fromFile(sampleVideo))).single()
        check(videoPayload.imageDataUris.size in 1..3){"Video attachment did not produce up to three still frames"}
        val textFile=File(context.cacheDir,"jarvis-chat-attachment-ci.txt").apply{writeText("JARVIS attachment text extraction passed.")}
        val textPayload=ChatAttachmentProcessor.prepare(context,listOf(Uri.fromFile(textFile))).single()
        check(textPayload.textContent=="JARVIS attachment text extraction passed."){"Text attachment content was not extracted exactly"}
        val pdfFile=File(context.cacheDir,"jarvis-chat-attachment-ci.pdf")
        val pdf=PdfDocument()
        try{
            for(pageNumber in 1..4){
                val page=pdf.startPage(PdfDocument.PageInfo.Builder(320,420,pageNumber).create())
                page.canvas.drawText("JARVIS PDF attachment page $pageNumber",20f,40f,Paint().apply{textSize=18f;color=android.graphics.Color.BLACK})
                pdf.finishPage(page)
            }
            pdfFile.outputStream().use{pdf.writeTo(it)}
        }finally{pdf.close()}
        val pdfPayload=ChatAttachmentProcessor.prepare(context,listOf(Uri.fromFile(pdfFile))).single()
        check(pdfPayload.mimeType=="application/pdf"&&pdfPayload.imageDataUris.size==3&&pdfPayload.imageDataUris.all{it.startsWith("data:image/jpeg;base64,")}){"PDF did not render only its first three pages as compact visual attachments"}
        val credentialFile=File(context.cacheDir,"jarvis-chat-credential-ci.txt").apply{writeText("password: dummy-ci-only-value")}
        check(runCatching{ChatAttachmentProcessor.prepare(context,listOf(Uri.fromFile(credentialFile)))}.isFailure){"Credential-bearing text attachment was not blocked before cloud upload"}
        attachmentImage.delete();textFile.delete();pdfFile.delete();credentialFile.delete()
        val cloud=CloudBrainClient(context)
        val memoryValue="CI memory ${System.currentTimeMillis()}"
        val addMemoryLatch=CountDownLatch(1)
        val memoryAdded=java.util.concurrent.atomic.AtomicBoolean(false)
        cloud.addMemory(memoryValue){ok,_->memoryAdded.set(ok);addMemoryLatch.countDown()}
        check(addMemoryLatch.await(30,TimeUnit.SECONDS)&&memoryAdded.get()){"Cloud memory add failed"}
        val image503Latch=CountDownLatch(1)
        val image503Ok=java.util.concurrent.atomic.AtomicBoolean(false)
        val image503Answer=java.util.concurrent.atomic.AtomicReference("")
        cloud.ask("CI_FORCE_503_IMAGE_RETRY", listOf(pdfPayload)){ok,text,_,_,_->image503Ok.set(ok);image503Answer.set(text);image503Latch.countDown()}
        check(image503Latch.await(30,TimeUnit.SECONDS)&&image503Ok.get()&&image503Answer.get().contains("after one forced 503")) {
            "Image attachment was not retained through exactly one forced HTTP 503 retry: ${image503Answer.get().take(160)}"
        }
        check(LocalMockCloudServer.forcedImage503Requests.get()==2 && LocalMockCloudServer.forcedImage503AttachmentRequests.get()==2) {
            "Forced HTTP 503 retry did not resend the selected image payload exactly once"
        }
        val permanent503Latch=CountDownLatch(1)
        val permanent503Ok=AtomicBoolean(true)
        val permanent503Answer=AtomicReference("")
        check(pdfPayload.imageDataUris.isNotEmpty()) { "Permanent-503 image fixture unexpectedly lost its image payload" }
        cloud.ask("CI_FORCE_503_IMAGE_PERMANENT", listOf(pdfPayload)){ok,text,_,_,_->permanent503Ok.set(ok);permanent503Answer.set(text);permanent503Latch.countDown()}
        check(permanent503Latch.await(30,TimeUnit.SECONDS) && !permanent503Ok.get() && permanent503Answer.get().contains("HTTP 503")) {
            "Permanent HTTP 503 did not return a visible error while preserving the original attachment: ${permanent503Answer.get().take(160)}"
        }
        check(LocalMockCloudServer.permanentImage503Requests.get()==2 && LocalMockCloudServer.permanentImage503AttachmentRequests.get()==2) {
            "Permanent HTTP 503 did not retry exactly once with the same image attachment"
        }
        val memoryLoadLatch=CountDownLatch(1)
        val memoryItems=java.util.concurrent.atomic.AtomicReference<List<Pair<Int,String>>>(emptyList())
        cloud.loadMemory{ok,items->if(ok)memoryItems.set(items);memoryLoadLatch.countDown()}
        check(memoryLoadLatch.await(30,TimeUnit.SECONDS)){"Cloud memory load timed out"}
        val memoryId=memoryItems.get().firstOrNull{it.second==memoryValue}?.first?:error("New memory entry was not returned")
        val editedMemory="$memoryValue · edited"
        val editMemoryLatch=CountDownLatch(1)
        val memoryEdited=java.util.concurrent.atomic.AtomicBoolean(false)
        cloud.updateMemory(memoryId,editedMemory){ok,_->memoryEdited.set(ok);editMemoryLatch.countDown()}
        check(editMemoryLatch.await(30,TimeUnit.SECONDS)&&memoryEdited.get()){"Local mock memory edit failed"}
        val deleteMemoryLatch=CountDownLatch(1)
        val memoryDeleted=java.util.concurrent.atomic.AtomicBoolean(false)
        cloud.deleteMemory(memoryId){ok->memoryDeleted.set(ok);deleteMemoryLatch.countDown()}
        check(deleteMemoryLatch.await(30,TimeUnit.SECONDS)&&memoryDeleted.get()){"Local mock memory delete failed"}
        val searchLatch=CountDownLatch(1)
        val searchItems=java.util.concurrent.atomic.AtomicReference<List<KnowledgeItem>>(emptyList())
        val searchStatus=java.util.concurrent.atomic.AtomicReference("")
        cloud.searchKnowledge("Android","docs"){ok,items,status->if(ok)searchItems.set(items);searchStatus.set(status);searchLatch.countDown()}
        check(searchLatch.await(30,TimeUnit.SECONDS)){"Local mock official-docs search timed out"}
        val item=searchItems.get().firstOrNull{it.title=="Android Developers"}?:error("Official Android documentation result missing: ${searchStatus.get()}")
        val saveLatch=CountDownLatch(1)
        val saveOk=java.util.concurrent.atomic.AtomicBoolean(false)
        cloud.saveKnowledge(item){ok,_->saveOk.set(ok);saveLatch.countDown()}
        check(saveLatch.await(30,TimeUnit.SECONDS)&&saveOk.get()){"Local mock could not save the public documentation reference"}
        val loadLatch=CountDownLatch(1)
        val loaded=java.util.concurrent.atomic.AtomicReference<List<KnowledgeItem>>(emptyList())
        cloud.loadKnowledge{ok,items,_->if(ok)loaded.set(items);loadLatch.countDown()}
        check(loadLatch.await(30,TimeUnit.SECONDS)){"Local mock saved knowledge library load timed out"}
        check(loaded.get().any{it.url==item.url}){"Saved public reference missing from library"}
        val askLatch=CountDownLatch(1)
        val citedSources=java.util.concurrent.atomic.AtomicReference<List<com.kingston.jarvis.brain.KnowledgeSource>>(emptyList())
        val answer=java.util.concurrent.atomic.AtomicReference("")
        val askError=java.util.concurrent.atomic.AtomicReference("")
        cloud.ask("Android Developers. Summarize this official developer documentation briefly and cite the saved source."){ok,text,_,_,sources->if(ok){answer.set(text);citedSources.set(sources)}else askError.set(text);askLatch.countDown()}
        check(askLatch.await(120,TimeUnit.SECONDS)){"Source-cited cloud answer timed out"}
        check(answer.get().isNotBlank()){"Local mock answer was empty or failed: ${askError.get().take(220)}"}
        check(citedSources.get().any{it.url==item.url}){"Retrieved answer did not include its saved source reference"}
        File(requireNotNull(context.getExternalFilesDir("ci-proof")),"knowledge-library-report.txt").writeText("memory_add_edit_delete=passed\nsearch_results=${searchItems.get().size}\nsaved_url=${item.url}\nloaded_items=${loaded.get().size}\ncited_sources=${citedSources.get().size}\nanswer_chars=${answer.get().length}\n")
        android.util.Log.i("JarvisKnowledgeTest","Official docs search, save, reload and answer citation verified")
    }
    @Test fun test09LiveStreamingPipelineReportsRealStageTimings() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val outputDir=requireNotNull(context.getExternalFilesDir("ci-proof"));outputDir.mkdirs()
        val cloud=CloudBrainClient(context)
        val started=System.nanoTime()
        fun elapsedMs()=(System.nanoTime()-started)/1_000_000L
        val firstTokenMs=AtomicLong(-1L)
        val firstSentenceMs=AtomicLong(-1L)
        val firstSentence=AtomicReference("")
        val streamError=AtomicReference("")
        val streamModel=AtomicReference("")
        val workerModelMs=AtomicLong(-1L)
        val sentenceBuffer=com.kingston.jarvis.voice.SpeechSentenceBuffer()
        val done=CountDownLatch(1)
        cloud.askVoiceStream(
            prompt="Reply in one short Tamil sentence with punctuation. Say a brief greeting.",
            audioSeconds=0.0,
            onDelta={delta->
                firstTokenMs.compareAndSet(-1L,elapsedMs())
                val ready=sentenceBuffer.append(delta)
                if(ready.isNotEmpty()&&firstSentence.compareAndSet("",ready.first()))firstSentenceMs.compareAndSet(-1L,elapsedMs())
            },
            callback={ok,answer,model,_,workerMs->
                if(!ok)streamError.set(answer)
                if(firstSentence.get().isBlank()){
                    val tail=sentenceBuffer.finish()
                    if(tail.isNotEmpty()){firstSentence.set(tail.first());firstSentenceMs.set(elapsedMs())}
                }
                streamModel.set(model);workerModelMs.set(workerMs);done.countDown()
            }
        )
        check(done.await(120,TimeUnit.SECONDS)) { "Local mock voice stream timed out before the DONE event" }
        check(streamError.get().isBlank()) { "Local mock voice stream failed: ${streamError.get()}" }
        check(!streamModel.get().contains("buffered compatibility route",ignoreCase=true)) { "Live cloud route fell back to a buffered response; true streaming is required" }
        check(firstTokenMs.get()>0L) { "No first model token timing was recorded" }
        check(firstSentenceMs.get()>0L&&firstSentence.get().isNotBlank()) { "No first complete sentence was streamed" }
        val voice=requireNotNull(compose.activity.debugVoiceEngine as? FakeVoiceEngine) { "FakeVoiceEngine was not injected for the CI TTS stage" }
        val ttsFirstAudioMs=AtomicLong(-1L)
        val ttsDone=CountDownLatch(1)
        val ttsError=AtomicReference("")
        voice.speak(firstSentence.get(),{latency->ttsFirstAudioMs.set(latency)},{ttsDone.countDown()},{reason->ttsError.set(reason);ttsDone.countDown()})
        check(ttsDone.await(10,TimeUnit.SECONDS)) { "FakeVoiceEngine did not complete the deterministic TTS stage" }
        check(ttsError.get().isBlank()) { "FakeVoiceEngine reported a TTS error: ${ttsError.get()}" }
        check(ttsFirstAudioMs.get()>0L) { "FakeVoiceEngine first-audio callback was invalid" }
        val asrReport=File(outputDir,"asr-benchmark.txt").takeIf{it.isFile}?.readText().orEmpty()
        fun metric(report:String,key:String)=report.lineSequence().firstOrNull{it.startsWith("$key=")}?.substringAfter('=')?:"not-measured"
        val asrFinalP95=metric(asrReport,"finalization_p95_ms")
        val asrPartialP95=metric(asrReport,"first_partial_p95_ms")
        val ttsP95=ttsFirstAudioMs.get().toString()
        val endpointSilenceMs=com.kingston.jarvis.voice.VoiceActivityGate.END_OF_SPEECH_SILENCE_MS
        val estimatedAfterSpeech=endpointSilenceMs+(asrFinalP95.toLongOrNull()?:0L)+firstSentenceMs.get()+ttsFirstAudioMs.get()
        val commandSamples = (1..200).map {
            val t0 = System.nanoTime()
            check(com.kingston.jarvis.control.DeviceCommandParser.parse("read dashboard")?.singleOrNull()?.type == com.kingston.jarvis.control.DeviceCommandType.READ_DASHBOARD)
            (System.nanoTime() - t0) / 1_000_000L
        }
        val commandSorted = commandSamples.sorted()
        val commandP50 = commandSorted[commandSorted.size / 2]
        val commandP95 = commandSorted[(kotlin.math.ceil(commandSorted.size * 0.95).toInt() - 1).coerceAtLeast(0)]
        val correctionCases = listOf(
            listOf("open utube", "utube open", "open youtub", "youtub open pannu", "யூடியூப் ஓபன்", "யூடியூப் ஓபன் பண்ணு", "open u tube", "you tub open", "yu tube open", "open you tube") to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.OPEN_APP, "YouTube"),
            listOf("open instgram", "instgram open", "open instagarm", "insta grm open", "open insta gram", "instagram open pannu", "இன்ஸ்டாகிராம் ஓபன்", "இன்ஸ்டாகிராம் ஓபன் பண்ணு", "open instagram app", "insta gram open") to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.OPEN_APP, "Instagram"),
            listOf("open spotfy", "spotfy open", "open spot ify", "spotif open", "open spotify", "spotify open pannu", "ஸ்பாட்டிஃபை ஓபன்", "ஸ்பாட்டிஃபை ஓபன் பண்ணு", "open spotify app", "spot ify open") to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.OPEN_APP, "Spotify"),
            listOf("open chrom", "chrom open", "open chorme", "chrome open pannu", "குரோம் ஓபன்", "குரோம் ஓபன் பண்ணு", "open chrome app", "chorme open", "open chrom app", "chrome open") to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.OPEN_APP, "Chrome"),
            listOf("scroll doun", "scrol down", "scroll down pannu", "scroll down pannunga", "ஸ்க்ரோல் டவுன்", "Jarvis scroll down", "scroll down!", "scrol doun pannu", "scroll down please", "scroll down now") to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.SCROLL_DOWN),
            listOf("scrol up", "scroll up pannu", "scroll up pannunga", "ஸ்க்ரோல் அப்", "Jarvis scroll up", "scroll up!", "scroll up please", "scroll up now", "scroll up", "scroll up.") to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.SCROLL_UP),
            listOf("go bak", "go back pannu", "back po", "பேக் போ", "Jarvis go back", "go back!", "go back please", "go back now", "back", "go back.") to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.BACK),
            listOf("volume up", "volume up pannu", "volume up pannunga", "வால்யூம் அப்", "Jarvis volume up", "sound up", "increase volume", "volume up!", "volume up please", "volume up now") to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.VOLUME_UP),
            listOf("mute", "mute volume", "mute pannu", "மியூட்", "Jarvis mute", "silent", "mute!", "mute please", "mute now", "mute.") to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.MUTE),
            listOf("read dash board", "read dashboard", "dashboard read", "read insights", "read instagram insights", "read analytics", "analytics read", "டாஷ்போர்டு படி", "Jarvis read dashboard", "read dashboard please") to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.READ_DASHBOARD)
        ).flatMap { (utterances, expected) -> utterances.map { it to expected } }
        check(correctionCases.size == 100) { "Noisy command corpus must contain exactly 100 cases" }
        val appOpenCases = listOf(
            "YouTube open pannu" to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.OPEN_APP, "YouTube"),
            "Insta open pannu" to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.OPEN_APP, "Instagram"),
            "Instagram thora" to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.OPEN_APP, "Instagram"),
            "என் phone-ல YouTube open பண்ணேன்" to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.OPEN_APP, "YouTube"),
            "YouTube open பண்ணிட்டேன்" to com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.OPEN_APP, "YouTube")
        )
        appOpenCases.forEach { (utterance, expected) ->
            check(com.kingston.jarvis.control.DeviceCommandParser.parse(utterance)?.singleOrNull() == expected) {
                "App-open phrase did not resolve locally: $utterance"
            }
        }
        val installedLabels = com.kingston.jarvis.control.DeviceActionExecutor.installedLaunchableAppLabels(context)
        val ownAppLabel = context.packageManager.getApplicationLabel(context.applicationInfo).toString()
        check(installedLabels.any { it.equals(ownAppLabel, true) }) {
            "PackageManager did not expose this installed launcher app label"
        }
        check(com.kingston.jarvis.control.DeviceCommandParser.parse(ownAppLabel, installedLabels)?.singleOrNull() ==
            com.kingston.jarvis.control.DeviceCommand(DeviceCommandType.OPEN_APP, ownAppLabel)) {
            "An installed app's spoken label did not resolve to OPEN_APP"
        }
        val correctionInputs = correctionCases.map { it.first }
        val correctionCorrect = correctionCases.count { (utterance, expected) ->
            com.kingston.jarvis.control.DeviceCommandParser.parse(utterance)?.singleOrNull() == expected
        }
        val wrongActions = correctionCases.count { (utterance, expected) ->
            val actual = com.kingston.jarvis.control.DeviceCommandParser.parse(utterance)?.singleOrNull()
            actual != null && actual != expected
        }
        check(wrongActions == 0) { "Noisy command corpus produced $wrongActions wrong actions" }
        check(correctionCorrect == 100) { "Noisy command accuracy $correctionCorrect/100" }
        val riskyInputs = listOf("make UPI payment", "open bank app", "send message to my friend", "delete this file", "buy this product")
        val riskyBlocked = (1..20).sumOf { riskyInputs.count { utterance ->
            val parsed = com.kingston.jarvis.control.DeviceCommandParser.parse(utterance).orEmpty()
            parsed.any { it.type == com.kingston.jarvis.control.DeviceCommandType.BLOCKED || it.type == com.kingston.jarvis.control.DeviceCommandType.CONFIRM_REQUIRED }
        } }
        val connectionSamples = mutableListOf<Long>()
        repeat(5) {
            val checkLatch = CountDownLatch(1)
            val checkOk = AtomicBoolean(false)
            val checkStarted = System.nanoTime()
            cloud.check { ok, _ -> checkOk.set(ok); checkLatch.countDown() }
            check(checkLatch.await(30, TimeUnit.SECONDS) && checkOk.get()) { "Authenticated cloud warm-connection check failed" }
            connectionSamples += (System.nanoTime() - checkStarted) / 1_000_000L
        }
        val connectionSorted = connectionSamples.sorted()
        val connectionP50 = connectionSorted[connectionSorted.size / 2]
        val connectionP95 = connectionSorted[(kotlin.math.ceil(connectionSorted.size * 0.95).toInt() - 1).coerceAtLeast(0)]
        val report=File(outputDir,"live-pipeline-latency.txt")
        report.writeText("pipeline=live_streaming_stage_benchmark\ncloud_mode=local_mock_sse\nnetwork=instrumentation_loopback_not_worker\ncloud_model=${streamModel.get()}\ncloud_first_token_ms=${firstTokenMs.get()}\ncloud_first_sentence_ms=${firstSentenceMs.get()}\nworker_model_ms=${workerModelMs.get()}\nlocal_command_runs=${commandSamples.size}\nlocal_command_p50_ms=$commandP50\nlocal_command_p95_ms=$commandP95\nauto_correct_cases=${correctionInputs.size}\nauto_correct_correct=$correctionCorrect\nauto_correct_wrong_actions=$wrongActions\nauto_correct_accuracy_percent=${correctionCorrect * 100 / correctionInputs.size}\nrisky_intent_assertions=${riskyInputs.size * 20}\nrisky_intents_blocked_or_confirmation_required=$riskyBlocked\nauthenticated_connection_check_runs=${connectionSamples.size}\nauthenticated_connection_check_p50_ms=$connectionP50\nauthenticated_connection_check_p95_ms=$connectionP95\nconnection_note=Authenticated health/profile check only; not model-inference RTT and not a persistent socket guarantee.\ntts_engine=FakeVoiceEngine (test-only)\ntts_first_audio_ms=${ttsFirstAudioMs.get()}\nendpoint_silence_ms=$endpointSilenceMs\nasr_first_partial_p95_ms=$asrPartialP95\nasr_finalization_p95_ms=$asrFinalP95\ntts_warm_first_audio_p95_ms=$ttsP95\nestimated_post_speech_to_first_audio_ms=${estimatedAfterSpeech?:"not-computable"}\nfirst_sentence_chars=${firstSentence.get().length}\nnote=ASR p95 values use prerecorded sample audio; FakeVoiceEngine TTS callback is deterministic and does not play acoustic audio; Live default endpoint silence is 1500ms (user-configurable 500-3000ms); no physical microphone or device TTS metrics are claimed.\n")
        check(report.isFile&&report.length()>200L) { "Live per-stage timing proof was not written" }
        android.util.Log.i("JarvisLiveLatencyTest","Cloud first token=${firstTokenMs.get()}ms; first sentence=${firstSentenceMs.get()}ms; worker=${workerModelMs.get()}ms; FakeVoiceEngine first audio=${ttsFirstAudioMs.get()}ms; ASR finalization p95=$asrFinalP95 ms")
    }


    private data class FakeGeminiWebSocketFixture(
        val server: MockWebServer,
        val endpoint: String,
        val websocketEndpoint: String,
        val client: OkHttpClient,
        val listeners: ConcurrentLinkedQueue<WebSocketListener>,
        val webSocketConnections: AtomicInteger,
    )

    private fun createFakeGeminiWebSocketFixture(): FakeGeminiWebSocketFixture {
        val held = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(held).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(held.certificate).build()
        val server = MockWebServer()
        server.useHttps(serverTls.sslSocketFactory(), false)
        val listeners = ConcurrentLinkedQueue<WebSocketListener>()
        val webSocketConnections = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty().substringBefore('?')
                if (request.method == "POST" && path == "/v1/voice/gemini/token") {
                    return MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"token":"fake-gemini-ephemeral-token","setup":{"setup":{"model":"models/gemini-test","generationConfig":{"responseModalities":["AUDIO"]}}}}""")
                }
                if (request.getHeader("Upgrade").equals("websocket", ignoreCase = true)) {
                    val listener = listeners.poll()
                        ?: return MockResponse().setResponseCode(500).setBody("No WebSocket fixture listener queued")
                    webSocketConnections.incrementAndGet()
                    return MockResponse().withWebSocketUpgrade(listener)
                }
                return MockResponse().setResponseCode(404)
            }
        }
        server.start()
        val endpoint = server.url("/").newBuilder().scheme("https").build().toString().trimEnd('/')
        val websocketEndpoint = endpoint.replaceFirst("^https://".toRegex(), "wss://")
        val client = OkHttpClient.Builder()
            .sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager)
            .build()
        return FakeGeminiWebSocketFixture(server, endpoint, websocketEndpoint, client, listeners, webSocketConnections)
    }

    private fun sendFakeGeminiAudioAndComplete(socket: WebSocket) {
        // Supply a realistic 100 ms PCM segment. Two frames are below the AudioTrack's
        // practical playback-head granularity on some emulators, so turnComplete can
        // arrive before the playback head advances and create a false drain timeout.
        val audio = android.util.Base64.encodeToString(ByteArray(4_800), android.util.Base64.NO_WRAP)
        socket.send(
            JSONObject().put(
                "serverContent",
                JSONObject().put(
                    "modelTurn",
                    JSONObject().put(
                        "parts",
                        org.json.JSONArray().put(
                            JSONObject().put(
                                "inlineData",
                                JSONObject().put("mimeType", "audio/pcm;rate=24000").put("data", audio)
                            )
                        )
                    )
                )
            ).toString()
        )
        socket.send(JSONObject().put("serverContent", JSONObject().put("turnComplete", true)).toString())
    }

    private fun parseFakeGeminiTurn(text: String): Triple<String, String, String>? {
        val turns = JSONObject(text).optJSONObject("clientContent")?.optJSONArray("turns") ?: return null
        val turn = turns.optJSONObject(0) ?: return null
        val role = turn.optString("role")
        val value = turn.optJSONArray("parts")?.optJSONObject(0)?.optString("text").orEmpty()
        if (role.isBlank() || value.isBlank()) return null
        val kind = if (role == "model") "context" else "text"
        return Triple(role, kind, value)
    }

    @Test fun test10GeminiLiveMockWebSocketReconnectsReplaysContextAndRetriesErrors() {
        val fixture = createFakeGeminiWebSocketFixture()
        val server = fixture.server
        val events = CopyOnWriteArrayList<String>()
        val firstDone = CountDownLatch(1)
        val secondDone = CountDownLatch(1)
        val thirdDone = CountDownLatch(1)
        val fallbacks = CopyOnWriteArrayList<String>()
        val serverSockets = CopyOnWriteArrayList<WebSocket>()

        fun mockConnection(index: Int) = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                serverSockets += webSocket
                webSocket.send("""{"setupComplete":{}}""")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val parsed = parseFakeGeminiTurn(text) ?: return
                val (role, kind, value) = parsed
                events += index.toString() + ":" + kind + ":" + value
                if (role != "user") return
                when {
                    index == 1 && value == "First context turn" -> sendFakeGeminiAudioAndComplete(webSocket)
                    index == 1 && value == "Continue after network drop" -> webSocket.close(1011, "simulated server shutdown")
                    index == 2 && value == "Continue after network drop" -> sendFakeGeminiAudioAndComplete(webSocket)
                    index == 2 && value == "Retry after Gemini error" -> webSocket.send("""{"error":{"status":"simulated_session_limit"}}""")
                    index == 3 && value == "Retry after Gemini error" -> sendFakeGeminiAudioAndComplete(webSocket)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { serverSockets.remove(webSocket) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { serverSockets.remove(webSocket) }
        }

        fixture.listeners.add(mockConnection(1))
        fixture.listeners.add(mockConnection(2))
        fixture.listeners.add(mockConnection(3))
        val client = GeminiLiveVoiceClient(
            InstrumentationRegistry.getInstrumentation().targetContext,
            { fixture.endpoint },
            { "fake-gemini-ci-token" },
            10L,
            fixture.client,
            { fixture.websocketEndpoint },
        )
        try {
            client.speak("First context turn", { _ -> }, { firstDone.countDown() }, { fallbacks += it })
            check(firstDone.await(10, TimeUnit.SECONDS)) { "Initial FakeGemini WebSocket turn did not complete; events=" + events }
            client.speak("Continue after network drop", { _ -> }, { secondDone.countDown() }, { fallbacks += it })
            check(secondDone.await(20, TimeUnit.SECONDS)) {
                "FakeGemini onClosed reconnect did not finish the active turn; events=" + events +
                    " connections=" + fixture.webSocketConnections.get()
            }
            check(fixture.webSocketConnections.get() >= 2) {
                "onClosed did not trigger a new WebSocket connection; connections=" +
                    fixture.webSocketConnections.get() + "; events=" + events
            }
            client.speak("Retry after Gemini error", { _ -> }, { thirdDone.countDown() }, { fallbacks += it })
            check(thirdDone.await(20, TimeUnit.SECONDS)) {
                "FakeGemini error did not auto-retry; events=" + events +
                    " connections=" + fixture.webSocketConnections.get()
            }
            check(events.filter { it.startsWith("2:") } == listOf(
                "2:context:First context turn",
                "2:text:Continue after network drop",
                "2:text:Retry after Gemini error",
            )) {
                "Socket2 must replay completed context, retry the active turn as text, then receive the next retry request in order: " + events
            }
            check(events.filter { it.startsWith("3:") } == listOf(
                "3:context:First context turn",
                "3:context:Continue after network drop",
                "3:text:Retry after Gemini error",
            )) {
                "Socket3 must replay both completed turns as context, then receive the active retry as text in order: " + events
            }
            check(fallbacks.isEmpty()) { "Transient connection close/error surfaced to user instead of retry: " + fallbacks }
            check(fixture.webSocketConnections.get() == 3) {
                "Expected three WebSocket upgrades (initial, onClosed reconnect, active-turn retry), got " +
                    fixture.webSocketConnections.get() + "; events=" + events
            }
            client.stopSession()
        } finally {
            client.stopSession()
            client.close()
            serverSockets.toList().forEach { it.close(1000, "TEST10 fixture cleanup") }
            val cleanupDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (serverSockets.isNotEmpty() && System.nanoTime() < cleanupDeadline) Thread.sleep(25)
            try {
                check(serverSockets.isEmpty()) {
                    "TEST10 cleanup left " + serverSockets.size + " MockWebServer WebSocket connection(s) open"
                }
            } finally {
                server.shutdown()
            }
        }
    }

    @Test fun test10bGeminiSetupServerErrorIsCapturedAndReconnects() {
        val fixture = createFakeGeminiWebSocketFixture()
        val server = fixture.server
        val done = CountDownLatch(1)
        val fallback = AtomicReference("")
        val serverSockets = CopyOnWriteArrayList<WebSocket>()
        fixture.listeners.add(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                serverSockets += webSocket
                webSocket.send("""{"serverError":{"status":"INVALID_ARGUMENT","message":"simulated setup rejection"}}""")
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                serverSockets.remove(webSocket)
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                serverSockets.remove(webSocket)
            }
        })
        fixture.listeners.add(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                serverSockets += webSocket
                webSocket.send("""{"setupComplete":{}}""")
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val parsed = parseFakeGeminiTurn(text) ?: return
                if (parsed.first == "user") sendFakeGeminiAudioAndComplete(webSocket)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                serverSockets.remove(webSocket)
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                serverSockets.remove(webSocket)
            }
        })
        val client = GeminiLiveVoiceClient(
            InstrumentationRegistry.getInstrumentation().targetContext,
            { fixture.endpoint },
            { "fake-gemini-ci-token" },
            10L,
            fixture.client,
            { fixture.websocketEndpoint },
        )
        try {
            client.speak("Reply after setup rejection", { _ -> }, { done.countDown() }, { fallback.set(it) })
            check(done.await(20, TimeUnit.SECONDS)) {
                "Gemini setup serverError was not handled/reconnected; connections=${fixture.webSocketConnections.get()} fallback=${fallback.get()}"
            }
            check(fixture.webSocketConnections.get() == 2) {
                "Expected one rejected setup and one recovered setup, got ${fixture.webSocketConnections.get()} connections"
            }
            check(fallback.get().isBlank()) { "Recoverable setup error surfaced as fallback: ${fallback.get()}" }
        } finally {
            client.stopSession()
            client.close()
            serverSockets.toList().forEach { it.close(1000, "TEST10B fixture cleanup") }
            val cleanupDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (serverSockets.isNotEmpty() && System.nanoTime() < cleanupDeadline) Thread.sleep(25)
            try {
                check(serverSockets.isEmpty()) {
                    "TEST10B cleanup left " + serverSockets.size + " MockWebServer WebSocket connection(s) open"
                }
            } finally {
                server.shutdown()
            }
        }
    }

    @Test fun test11ExplicitStopCancelsPendingGeminiReconnect() {
        val fixture = createFakeGeminiWebSocketFixture()
        val server = fixture.server
        val dropped = CountDownLatch(1)
        fixture.listeners.add(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""{"setupComplete":{}}""")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val parsed = parseFakeGeminiTurn(text) ?: return
                if (parsed.first == "user") {
                    webSocket.close(1011, "test network drop")
                    dropped.countDown()
                }
            }
        })
        val fallback = AtomicReference("")
        val client = GeminiLiveVoiceClient(
            InstrumentationRegistry.getInstrumentation().targetContext,
            { fixture.endpoint },
            { "fake-gemini-ci-token" },
            5_000L,
            fixture.client,
            { fixture.websocketEndpoint },
        )
        try {
            client.speak("This turn must stop only after STOP", { _ -> }, {}, { fallback.set(it) })
            check(dropped.await(10, TimeUnit.SECONDS)) { "FakeGemini did not trigger the connection drop" }
            Thread.sleep(150)
            client.stopSession()
            Thread.sleep(900)
            check(fixture.webSocketConnections.get() == 1) {
                "Automatic reconnect continued after explicit STOP; connections=" + fixture.webSocketConnections.get()
            }
            check(fallback.get().isBlank()) { "A transient disconnect surfaced an error before STOP: " + fallback.get() }
        } finally {
            client.close()
            server.shutdown()
        }
    }

    @Test fun test12SupersededGeminiTurnDoesNotSurfaceAsFallback() {
        val fixture = createFakeGeminiWebSocketFixture()
        val server = fixture.server
        val oldFallback = AtomicReference("")
        val newDone = CountDownLatch(1)
        val receivedTurns = CopyOnWriteArrayList<String>()
        val serverSockets = CopyOnWriteArrayList<WebSocket>()
        fixture.listeners.add(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                serverSockets += webSocket
                webSocket.send("""{"setupComplete":{}}""")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val parsed = parseFakeGeminiTurn(text) ?: return
                receivedTurns += parsed.first + ":" + parsed.third
                if (parsed.first == "user" && parsed.third == "new reply") sendFakeGeminiAudioAndComplete(webSocket)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { serverSockets.remove(webSocket) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { serverSockets.remove(webSocket) }
        })
        val client = GeminiLiveVoiceClient(
            InstrumentationRegistry.getInstrumentation().targetContext,
            { fixture.endpoint },
            { "fake-gemini-ci-token" },
            10L,
            fixture.client,
            { fixture.websocketEndpoint },
        )
        try {
            client.speak("old reply", { _ -> }, {}, { oldFallback.set(it) })
            client.speak("new reply", { _ -> }, { newDone.countDown() }, { oldFallback.set("new:" + it) })
            check(newDone.await(15, TimeUnit.SECONDS)) {
                "Newer Gemini turn did not complete; received_turns=" + receivedTurns +
                    " connections=" + fixture.webSocketConnections.get() + " old_fallback=" + oldFallback.get()
            }
            check(receivedTurns == listOf("user:new reply")) {
                "A superseded-but-unsent turn must not reach Gemini; received_turns=" + receivedTurns
            }
            check(oldFallback.get().isBlank()) { "Harmless supersede surfaced as a user-visible error: " + oldFallback.get() }
            check(fixture.webSocketConnections.get() == 1) {
                "Superseded turn should use the active authenticated socket; connections=" + fixture.webSocketConnections.get()
            }
        } finally {
            client.close()
            serverSockets.toList().forEach { it.close(1000, "supersede test cleanup") }
            val cleanupDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (serverSockets.isNotEmpty() && System.nanoTime() < cleanupDeadline) Thread.sleep(25)
            try {
                check(serverSockets.isEmpty()) {
                    "Supersede fixture cleanup left " + serverSockets.size + " WebSocket connection(s) open"
                }
            } finally {
                server.shutdown()
            }
        }
    }

}
