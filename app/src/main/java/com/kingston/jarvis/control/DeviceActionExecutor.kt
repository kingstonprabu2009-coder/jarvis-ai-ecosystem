package com.kingston.jarvis.control

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.kingston.jarvis.agent.ActionProposal
import com.kingston.jarvis.agent.AgentOrchestrator
import com.kingston.jarvis.agent.TaskBudget
import com.kingston.jarvis.agent.PolicyDecision
import android.view.KeyEvent
import android.provider.Settings
import com.kingston.jarvis.security.SafetyPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

 data class PreparedDeviceAction internal constructor(val input: String, val commands: List<DeviceCommand>)

data class DeviceActionResult(
    val message:String,
    val sensitive:Boolean=false,
    val stopSession:Boolean=false,
    /** True only when the operation's own API/postcondition confirms completion. */
    val verified:Boolean=false,
    /** True when the platform accepted this bounded step; distinct from verified outcome. */
    val stepCompleted:Boolean=verified
)

object DeviceActionExecutor {
    private val pendingLock=Any()
    private val mediaHandler=Handler(Looper.getMainLooper())
    private val pendingMediaCallbacks=mutableSetOf<Runnable>()

    /** Cancels delayed media actions when STOP is spoken or the Live session ends. */
    fun cancelPendingActions(){
        VerifiedLiveCommandRunner.cancel()
        synchronized(pendingLock){pendingMediaCallbacks.forEach{mediaHandler.removeCallbacks(it)};pendingMediaCallbacks.clear()}
    }

    /** Dashboard navigation is a bounded, offline-only workflow. Accessibility actions stay on Main. */
    suspend fun executeDashboard(context: Context, input: String): DeviceActionResult? {
        val command = withContext(Dispatchers.IO) {
            val labels = installedLaunchableAppLabels(context)
            DeviceCommandParser.parse(input, labels)?.singleOrNull()
        } ?: return null
        if (command.type != DeviceCommandType.SHOW_APP_DASHBOARD) return null
        if (SafetyPolicy.isFinancialIntent(input) || SafetyPolicy.isRestrictedIntent(input)) {
            return DeviceActionResult("Blocked by JARVIS safety policy.")
        }
        if (SafetyPolicy.requiresConfirmation(input)) {
            val notified = ActionApprovalNotifier.post(context, input)
            return DeviceActionResult(if (notified) "Approval notification sent. Action paused; nothing was executed. Review it in JARVIS." else "Approval required. Notifications are unavailable; action paused and nothing was executed.")
        }
        val service = JarvisAccessibilityService.active
            ?: return DeviceActionResult("Enable JARVIS Accessibility to navigate and verify the dashboard.")
        return withContext(Dispatchers.Main.immediate) {
            if (!service.canControlCurrentWindow()) return@withContext DeviceActionResult("Blocked: bank, payment or credential screen detected. Stopped immediately.")
            val targetPackage = if (command.value.isBlank()) {
                service.lastExternalPackageName()
            } else {
                withContext(Dispatchers.IO) { resolvePackage(context, command.value) }
            } ?: return@withContext DeviceActionResult("I couldn't confidently identify the app. Say its installed app name, then ask for its dashboard.")
            if (SafetyPolicy.isBlockedPackage(targetPackage)) return@withContext DeviceActionResult("Blocked: this app is protected by JARVIS safety policy.")
            if (service.activePackageName() != targetPackage) {
                if (!service.safeOpenApp(targetPackage)) return@withContext DeviceActionResult("Could not safely open the selected app.")
                var ready = false
                var waitAttempts = 0
                while (!ready && waitAttempts < 12) {
                    delay(250)
                    if (!service.canControlCurrentWindow()) return@withContext DeviceActionResult("Blocked: a protected bank, payment or credential screen appeared. Stopped immediately.")
                    ready = service.activePackageName() == targetPackage
                    waitAttempts++
                }
                if (!ready) return@withContext DeviceActionResult("Android accepted the app-open request, but the app screen did not become available for verification. No dashboard taps were made.")
            }
            var taps = 0
            var scrolls = 0
            repeat(9) {
                if (!service.canControlCurrentWindow()) return@withContext DeviceActionResult("Blocked: a protected bank, payment or credential screen appeared. Stopped immediately.")
                when (service.advanceDashboardNavigation()) {
                    JarvisAccessibilityService.DashboardStep.FOUND -> {
                        val snapshot = service.readDashboardSnapshot()
                        return@withContext DeviceActionResult(snapshot, sensitive = true, verified = true)
                    }
                    JarvisAccessibilityService.DashboardStep.TARGET_TAPPED,
                    JarvisAccessibilityService.DashboardStep.NAVIGATION_TAPPED -> {
                        taps++
                        if (taps >= 6) return@withContext DeviceActionResult("I couldn't verify a dashboard after six safe navigation taps. I stopped without tapping unrelated controls.")
                        delay(350)
                    }
                    JarvisAccessibilityService.DashboardStep.NOT_FOUND -> {
                        if (scrolls < 2 && service.safeScroll("down")) { scrolls++; delay(350) }
                        else return@withContext DeviceActionResult("I couldn't find a dashboard, insights, analytics or statistics entry in this app's visible navigation. I didn't guess or tap unrelated controls.")
                    }
                    JarvisAccessibilityService.DashboardStep.BLOCKED -> return@withContext DeviceActionResult("Blocked: the screen changed or became protected. Stopped immediately.")
                }
            }
            DeviceActionResult("Dashboard navigation did not reach a verified dashboard. No numbers were guessed.")
        }
    }

    fun prepare(context:Context,input:String):PreparedDeviceAction? {
        val quickCommands=DeviceCommandParser.parse(input)
        // STOP and known local commands never wait for package discovery. Unknown or ambiguous
        // short phrases use the preloaded app-label cache; PackageManager discovery runs on IO.
        val normalized=SpeechCommandNormalizer.normalizeCommand(input)
        val needsAppLookup=quickCommands==null || quickCommands.any{it.type==DeviceCommandType.CLARIFY}
        val cachedLabels = cachedInstalledAppLabels()
        val commands=(if(needsAppLookup && normalized.length<=64 && normalized.split(Regex("\\s+")).size<=6){
            cachedLabels?.let { DeviceCommandParser.parse(input, it) }?:quickCommands
        }else quickCommands)?:return null
        return PreparedDeviceAction(input,commands)
    }

    fun execute(context:Context,input:String):DeviceActionResult? = prepare(context,input)?.let { execute(context,it) }

    fun execute(context:Context,prepared:PreparedDeviceAction):DeviceActionResult {
        val input=prepared.input
        val commands=prepared.commands
        when(DeviceActionSafetyGate.evaluate(commands)) {
            DeviceActionGateDecision.STOP -> {cancelPendingActions();return DeviceActionResult("Stopping the Live session.",stopSession=true)}
            DeviceActionGateDecision.BLOCKED -> return DeviceActionResult("Blocked by JARVIS safety policy.")
            DeviceActionGateDecision.CONFIRM_REQUIRED -> {
                val notified = ActionApprovalNotifier.post(context, input)
                return DeviceActionResult(if (notified) "Approval notification sent. Action paused; nothing was executed. Review it in JARVIS." else "Approval required. Notifications are unavailable; action paused and nothing was executed.")
            }
            DeviceActionGateDecision.ALLOW -> Unit
        }
        commands.firstOrNull { it.type == DeviceCommandType.CLARIFY }?.let { return DeviceActionResult(it.value) }
        val screenActions=setOf(DeviceCommandType.BACK,DeviceCommandType.HOME,DeviceCommandType.RECENTS,DeviceCommandType.SCROLL_UP,DeviceCommandType.SCROLL_DOWN,DeviceCommandType.MOVE_LEFT,DeviceCommandType.MOVE_RIGHT,DeviceCommandType.MOVE_UP,DeviceCommandType.MOVE_DOWN,DeviceCommandType.TAP,DeviceCommandType.TYPE_TEXT,DeviceCommandType.READ_SCREEN,DeviceCommandType.READ_DASHBOARD,DeviceCommandType.OPEN_AND_PLAY,DeviceCommandType.PLAY_LAST,DeviceCommandType.PAUSE_MEDIA,DeviceCommandType.SEARCH_WEB,DeviceCommandType.SEARCH_MUSIC,DeviceCommandType.SEARCH_VIDEO)
        if(commands.any{it.type in screenActions}&&JarvisAccessibilityService.active==null)return DeviceActionResult("Enable JARVIS Accessibility in Android Settings to verify the active screen before controlling it.")

        // Parse -> bounded plan -> policy preflight -> execute -> account for each step.
        val taskPlan=DeviceCommandTaskPlanner.create(input,commands)
            ?:return DeviceActionResult("This task is empty or exceeds JARVIS's 24-step command limit.")
        val agent=AgentOrchestrator(TaskBudget(maxSteps=taskPlan.steps.size))
        if(agent.start(taskPlan,SystemClock.elapsedRealtime()).isNotEmpty())
            return DeviceActionResult("JARVIS could not create a valid bounded task plan.")
        for(command in commands){
            val proposal=DeviceCommandTaskPlanner.proposal(command)
                ?:run{agent.cancel();return DeviceActionResult("Blocked: command has no permitted action policy.")}
            if(agent.authorize(proposal)!=PolicyDecision.ALLOW){
                agent.cancel()
                return DeviceActionResult("Blocked by JARVIS agent policy.")
            }
        }

        val messages=mutableListOf<String>()
        val lastStepVerified=mutableListOf<Boolean>()
        var sensitive=false
        for ((index,command) in commands.withIndex()) {
            if(index !in taskPlan.steps.indices){
                agent.cancel()
                return DeviceActionResult("JARVIS task plan no longer matches the command chain.")
            }
            val mediaDelay=if(index>0 && commands[index-1].type==DeviceCommandType.OPEN_APP && command.type==DeviceCommandType.PLAY_LAST)900L else 0L
            val tapSnapshot=if(command.type==DeviceCommandType.TAP && command.value.isNotBlank()){
                val service=JarvisAccessibilityService.active
                    ?:return DeviceActionResult("Enable JARVIS Accessibility before tapping a screen target.")
                service.captureAgentSnapshot()
                    ?:return DeviceActionResult("Could not capture a safe screen snapshot before tapping.")
            }else null
            if(tapSnapshot!=null){
                val risk=AgentPolicyGateway.riskFor(command)?:run{agent.cancel();return DeviceActionResult("Blocked: tap has no permitted action policy.")}
                val targetProposal=ActionProposal(
                    toolName="device.tap",
                    risk=risk,
                    snapshot=tapSnapshot.ref,
                    targetNodeId=command.value
                )
                if(agent.authorize(targetProposal,tapSnapshot.ref,SystemClock.elapsedRealtime())!=PolicyDecision.ALLOW){
                    agent.cancel()
                    return DeviceActionResult("Blocked: screen target became stale before the tap.")
                }
            }
            val result=runBlocking { executeOne(context,command,mediaDelay,tapSnapshot?.ref) }
            messages+=result.message
            lastStepVerified+=result.verified
            sensitive=sensitive||result.sensitive
            if(result.stopSession){
                agent.cancel()
                return DeviceActionResult(messages.joinToString(" "),sensitive,stopSession=true)
            }
            val completed=result.stepCompleted
            if(!agent.recordStep(taskPlan.steps[index].id,completed,SystemClock.elapsedRealtime())){
                agent.cancel()
                return DeviceActionResult(messages.joinToString(" "),sensitive)
            }
        }
        if(!agent.finish())return DeviceActionResult("JARVIS task runtime did not reach a completed state.",sensitive)
        // Platform acceptance completes the plan; verified remains true only when every
        // action also has an explicit postcondition.
        val allVerified = commands.size == messages.size && messages.isNotEmpty() && lastStepVerified.all { it }
        return DeviceActionResult(
            if (messages.all { it == "OK" }) "OK" else messages.joinToString(" "),
            sensitive,
            verified = allVerified,
            stepCompleted = true
        )
    }

    private suspend fun verifiedScreenTransition(
        service: JarvisAccessibilityService,
        label: String,
        waitMs: Long,
        action: (JarvisAccessibilityService) -> Boolean
    ): DeviceActionResult {
        val before = service.captureAgentSnapshot()
            ?: return DeviceActionResult("$label blocked: a safe screen snapshot was unavailable.")
        if (!action(service)) return DeviceActionResult("Android did not accept $label.")
        delay(waitMs)
        val after = service.captureAgentSnapshot()
            ?: return DeviceActionResult("$label was accepted, but the resulting screen could not be verified.", stepCompleted=false)
        return if (com.kingston.jarvis.agent.ActionPostconditionPolicy.isActionComplete(
                com.kingston.jarvis.agent.ActionPostconditionPolicy.verifyTransition(before, after)
            )) DeviceActionResult("$label completed; a fresh screen transition was verified.", verified=true, stepCompleted=true)
        else DeviceActionResult("$label was accepted, but no visible screen change was verified. Refresh and re-plan before retrying.", stepCompleted=false)
    }

    private suspend fun executeOne(context:Context,command:DeviceCommand,mediaDelay:Long=0L,tapSnapshot:com.kingston.jarvis.agent.ScreenSnapshotRef?=null):DeviceActionResult {
        if(command.type==DeviceCommandType.BLOCKED)return DeviceActionResult("Blocked by JARVIS safety policy.")
        if(command.type==DeviceCommandType.CONFIRM_REQUIRED){
            val notified = ActionApprovalNotifier.post(context, command.value)
            return DeviceActionResult(if (notified) "Approval notification sent. Action paused; nothing was executed." else "Approval required. Notifications are unavailable; nothing was executed.")
        }
        val service=JarvisAccessibilityService.active
        fun accessibilityMissing()=DeviceActionResult("Enable JARVIS Accessibility in Android Settings to verify the active screen before controlling it.")
        // One shared preflight protects every action type, including settings actions that
        // do not themselves go through AccessibilityNodeInfo.
        if(service!=null && !service.canControlCurrentWindow())return DeviceActionResult("Blocked: this screen is protected.")
        return when(command.type){
            DeviceCommandType.BACK->verifiedScreenTransition(service ?: return accessibilityMissing(), "Back", 180L) { it.safeBack() }
            DeviceCommandType.HOME->verifiedScreenTransition(service ?: return accessibilityMissing(), "Home", 250L) { it.safeHome() }
            DeviceCommandType.RECENTS->verifiedScreenTransition(service ?: return accessibilityMissing(), "Recents", 250L) { it.safeRecents() }
            DeviceCommandType.SCROLL_UP->verifiedScreenTransition(service ?: return accessibilityMissing(), "Scroll up", 220L) { it.safeScroll("up") }
            DeviceCommandType.SCROLL_DOWN->verifiedScreenTransition(service ?: return accessibilityMissing(), "Scroll down", 220L) { it.safeScroll("down") }
            DeviceCommandType.MOVE_LEFT->verifiedScreenTransition(service ?: return accessibilityMissing(), "Swipe left", 430L) { it.safeMove("left") }
            DeviceCommandType.MOVE_RIGHT->verifiedScreenTransition(service ?: return accessibilityMissing(), "Swipe right", 430L) { it.safeMove("right") }
            DeviceCommandType.MOVE_UP->verifiedScreenTransition(service ?: return accessibilityMissing(), "Swipe up", 430L) { it.safeMove("up") }
            DeviceCommandType.MOVE_DOWN->verifiedScreenTransition(service ?: return accessibilityMissing(), "Swipe down", 430L) { it.safeMove("down") }
            DeviceCommandType.TAP->{
                if(command.value.isBlank())DeviceActionResult("Tell me the visible button or label to tap.")
                else when(tapSnapshot?.let{service?.tapAgentTargetIfFresh(it,command.value)}?:com.kingston.jarvis.agent.AgentTapOutcome.REJECTED){
                    com.kingston.jarvis.agent.AgentTapOutcome.ACCEPTED_VISIBLE_CHANGE->DeviceActionResult("Tap accepted; visible UI changed. The requested in-app effect still needs its own confirmation.",stepCompleted=true)
                    com.kingston.jarvis.agent.AgentTapOutcome.ACCEPTED_NO_VISIBLE_CHANGE->DeviceActionResult("Tap was accepted, but no postcondition was observed. Action remains incomplete; refresh the screen and re-plan before retrying.",stepCompleted=com.kingston.jarvis.agent.ActionPostconditionPolicy.isActionComplete(com.kingston.jarvis.agent.AgentTapOutcome.ACCEPTED_NO_VISIBLE_CHANGE),verified=false)
                    com.kingston.jarvis.agent.AgentTapOutcome.REJECTED->DeviceActionResult("Could not safely tap ${command.value}: target was missing, ambiguous, stale or protected.")
                }
            }
            DeviceCommandType.TYPE_TEXT->if(command.value.isBlank())DeviceActionResult("Tell me what text to type.") else if(service?.safeType(command.value)==true && service.focusedEditableText()==command.value)DeviceActionResult("Typed and verified the requested text in the focused non-password field.", verified = true) else DeviceActionResult("Could not safely type here. Check that a normal text field is focused; password and protected screens are blocked.")
            DeviceCommandType.READ_SCREEN->{
                val privateMode=context.getSharedPreferences("jarvis_settings_v1",Context.MODE_PRIVATE).getBoolean("private_mode",false)
                val snapshot=service?.captureAgentSnapshot()?:return DeviceActionResult("Could not read this screen safely. Check Accessibility permission and make sure the current screen is not protected.")
                val summary=com.kingston.jarvis.agent.ScreenUnderstandingPolicy.summarize(snapshot,privateMode)
                    ?:return DeviceActionResult("Local screen understanding is unavailable in Private Mode or on this protected/stale screen.")
                if(!com.kingston.jarvis.control.HologramOverlayService.isRunning())return DeviceActionResult("Safe local screen snapshot captured. Open Settings and use UNDERSTAND CURRENT SCREEN to view it; screen text was not sent to cloud.")
                com.kingston.jarvis.control.HologramOverlayService.publishVoiceAnswer(summary)
                DeviceActionResult("Displayed a local screen summary card. Screen text was not sent to cloud.",verified=true)
            }
            DeviceCommandType.READ_DASHBOARD->{
                val text=service?.readDashboardSnapshot()?:return accessibilityMissing()
                if(text.startsWith("Blocked:"))DeviceActionResult(text) else DeviceActionResult(text,sensitive=true,verified=true)
            }
            DeviceCommandType.SHOW_APP_DASHBOARD->DeviceActionResult("Use the verified asynchronous dashboard workflow.")
            DeviceCommandType.VOLUME_UP,DeviceCommandType.VOLUME_DOWN,DeviceCommandType.MUTE->{
                val direction=when(command.type){DeviceCommandType.VOLUME_UP->"up";DeviceCommandType.VOLUME_DOWN->"down";else->"mute"}
                val audio=context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val before=audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                val ok=if(service!=null)service.safeAdjustVolume(direction) else {
                    when(direction){"up"->audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_RAISE,0);"down"->audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_LOWER,0);else->audio.setStreamVolume(AudioManager.STREAM_MUSIC,0,0)}
                    true
                }
                val after=audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                val volumeVerified=ok && when(direction){"up"->after>before;"down"->after<before;"mute"->after==0;else->false}
                DeviceActionResult(if(volumeVerified)"OK" else "Could not verify the requested volume change.", verified = volumeVerified)
            }
            DeviceCommandType.BRIGHTNESS->{
                val value=command.value.toIntOrNull()?:return DeviceActionResult("Brightness value is invalid.")
                if(!Settings.System.canWrite(context)){
                    val intent=Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    DeviceActionResult("Android opened the Modify system settings permission. Allow it, then repeat the brightness command.")
                }else{
                    val ok=Settings.System.putInt(context.contentResolver,Settings.System.SCREEN_BRIGHTNESS,(value.coerceIn(0,100)*255)/100)
                    val expected=(value.coerceIn(0,100)*255)/100
                    val verified=ok && Settings.System.getInt(context.contentResolver,Settings.System.SCREEN_BRIGHTNESS,-1)==expected
                    DeviceActionResult(if(verified)"OK" else "Could not verify the brightness setting.", verified = verified)
                }
            }
            DeviceCommandType.OPEN_APP->{
                val active=service?:return accessibilityMissing()
                if(!active.canControlCurrentWindow())return DeviceActionResult("Blocked: this screen is protected.")
                val pkg=resolvePackage(context,command.value)?:return DeviceActionResult("Could not find an installed app named ${command.value}.")
                if(SafetyPolicy.isBlockedPackage(pkg))return DeviceActionResult("Blocked by JARVIS safety policy.")
                if(!active.safeOpenApp(pkg))return DeviceActionResult("Android did not accept the app-open request.")
                repeat(12){
                    delay(250L)
                    if(!active.canControlCurrentWindow())return DeviceActionResult("App-open stopped: the new screen is protected or unavailable.")
                    if(active.activePackageName()==pkg)return DeviceActionResult("Opened ${command.value}; foreground package verified.",verified=true,stepCompleted=true)
                }
                DeviceActionResult("Android accepted app-open, but the requested app did not become the verified foreground screen.",stepCompleted=false)
            }
            DeviceCommandType.OPEN_AND_PLAY->{
                if(service!=null && !service.canControlCurrentWindow())return DeviceActionResult("Blocked: this screen is protected.")
                val spotify=resolvePackage(context,"spotify")
                val youtube=resolvePackage(context,"youtube")
                val pkg=spotify?:youtube?:return DeviceActionResult("Spotify or YouTube is not installed. I cannot choose a media app.")
                val active=service?:return accessibilityMissing()
                if(!active.safeOpenApp(pkg))return DeviceActionResult("Android did not accept the media-app launch.")
                var opened=false
                for(attempt in 0 until 12){
                    delay(250L)
                    if(!active.canControlCurrentWindow())return DeviceActionResult("Media app launch stopped: a protected screen appeared.")
                    if(active.activePackageName()==pkg){opened=true;break}
                }
                if(!opened)return DeviceActionResult("Media app foreground state was not verified; play command was not sent.")
                dispatchMedia(context,KeyEvent.KEYCODE_MEDIA_PLAY,0L)
                delay(700L)
                val playing=(context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).isMusicActive
                val verified=MediaPlaybackPostconditionPolicy.playVerified(playing)
                DeviceActionResult(if(verified)"Media app foreground and active audio playback verified." else "Media app foreground verified, but playback did not become active.",verified=verified,stepCompleted=verified)
            }
            DeviceCommandType.PLAY_LAST->{
                val active=service?:return accessibilityMissing()
                if(!active.canControlCurrentWindow())return DeviceActionResult("Blocked: this screen is protected.")
                dispatchMedia(context,KeyEvent.KEYCODE_MEDIA_PLAY,mediaDelay)
                delay((mediaDelay+700L).coerceAtMost(5700L))
                val playing=(context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).isMusicActive
                val verified=MediaPlaybackPostconditionPolicy.playVerified(playing)
                DeviceActionResult(if(verified)"Media playback active; Android audio state verified." else "Play command was sent, but active playback was not verified.",verified=verified,stepCompleted=verified)
            }
            DeviceCommandType.PAUSE_MEDIA->{
                val active=service?:return accessibilityMissing()
                if(!active.canControlCurrentWindow())return DeviceActionResult("Blocked: this screen is protected.")
                val wasPlaying=(context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).isMusicActive
                dispatchMedia(context,KeyEvent.KEYCODE_MEDIA_PAUSE,0L)
                delay(450L)
                val isPlaying=(context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).isMusicActive
                val verified=MediaPlaybackPostconditionPolicy.pauseVerified(wasPlaying,isPlaying)
                DeviceActionResult(if(verified)"Media playback stopped; Android audio transition verified." else "Pause command was sent, but a playing-to-paused transition was not verified.",verified=verified,stepCompleted=verified)
            }
            DeviceCommandType.SEARCH_WEB->openSearch(context,"https://www.google.com/search?q=${Uri.encode(command.value)}",null,"Web",command.value)
            DeviceCommandType.SEARCH_MUSIC->openSearch(context,"https://www.youtube.com/results?search_query=${Uri.encode(command.value)}","com.google.android.youtube","YouTube",command.value)
            DeviceCommandType.SEARCH_VIDEO->openSearch(context,"https://www.youtube.com/results?search_query=${Uri.encode(command.value)}","com.google.android.youtube","YouTube",command.value)
            DeviceCommandType.STOP_SCROLL->DeviceActionResult("Scrolling stopped at the current screen position. Live listening continues.", stepCompleted=true)
            DeviceCommandType.STOP->DeviceActionResult("Stopping the Live session.",stopSession=true)
            DeviceCommandType.CLARIFY->DeviceActionResult(command.value)
            DeviceCommandType.UNDO->DeviceActionResult("Say undo while Live is active to reverse the last verified multi-step command.")
            DeviceCommandType.BLOCKED,DeviceCommandType.CONFIRM_REQUIRED->error("Handled above")
        }
    }

    @Volatile private var cachedLaunchableLabels: List<String>? = null
    @Volatile private var cachedLaunchableApps: List<Pair<String, String>>? = null
    @Volatile private var cachedLaunchableLabelsAt: Long = 0L

    /** Read only the cache here; PackageManager discovery is performed by the IO preload. */
    private fun cachedInstalledAppLabels(): List<String>? {
        val cached = cachedLaunchableLabels ?: return null
        return cached.takeIf { android.os.SystemClock.elapsedRealtime() - cachedLaunchableLabelsAt < 600_000L }
    }

    fun preloadInstalledAppLabels(context: Context) {
        if (cachedLaunchableLabels != null && android.os.SystemClock.elapsedRealtime() - cachedLaunchableLabelsAt < 600_000L) return
        synchronized(this) {
            if (cachedLaunchableLabels != null && android.os.SystemClock.elapsedRealtime() - cachedLaunchableLabelsAt < 600_000L) return
            val manager = context.packageManager
            val apps = manager.getInstalledApplications(0).mapNotNull { app ->
                val launchable = runCatching { manager.getLaunchIntentForPackage(app.packageName) != null }.getOrDefault(false)
                if (!launchable) null else manager.getApplicationLabel(app).toString().trim()
                    .takeIf { it.isNotEmpty() }?.let { label -> label to app.packageName }
            }.distinctBy { it.second }
            cachedLaunchableApps = apps
            cachedLaunchableLabels = apps.map { it.first }
            cachedLaunchableLabelsAt = android.os.SystemClock.elapsedRealtime()
        }
    }

    fun installedLaunchableAppLabels(context:Context):List<String>{
        val cached = cachedLaunchableLabels
        if (cached != null && android.os.SystemClock.elapsedRealtime() - cachedLaunchableLabelsAt < 600_000L) return cached
        preloadInstalledAppLabels(context)
        return cachedLaunchableLabels.orEmpty()
    }

    private fun resolvePackage(context:Context,query:String):String?{
        val key=query.lowercase().trim()
        val known=mapOf("spotify" to "com.spotify.music","youtube" to "com.google.android.youtube","youtube studio" to "com.google.android.apps.youtube.creator","chrome" to "com.android.chrome","maps" to "com.google.android.apps.maps","google maps" to "com.google.android.apps.maps","calculator" to "com.google.android.calculator","camera" to "com.android.camera2","settings" to "com.android.settings","whatsapp" to "com.whatsapp","telegram" to "org.telegram.messenger","facebook" to "com.facebook.katana","gmail" to "com.google.android.gm","capcut" to "com.lemon.lvoverseas")
        known[key]?.let{if(context.packageManager.getLaunchIntentForPackage(it)!=null)return it}
        val cached = cachedLaunchableApps
        if (cached != null && android.os.SystemClock.elapsedRealtime() - cachedLaunchableLabelsAt < 600_000L) {
            cached.firstOrNull { it.first.equals(key, true) || it.second.equals(key, true) }?.let { return it.second }
            fun distance(a:String,b:String):Int {
                if(kotlin.math.abs(a.length-b.length)>2)return 3
                var previous=IntArray(b.length+1){it}
                for(i in a.indices){val current=IntArray(b.length+1);current[0]=i+1;for(j in b.indices)current[j+1]=minOf(current[j]+1,previous[j+1]+1,previous[j]+if(a[i]==b[j])0 else 1);previous=current}
                return previous[b.length]
            }
            return cached.map { app -> app to distance(key,app.first.lowercase().trim()) }
                .filter { it.second <= 1 }.minByOrNull { it.second }?.first?.second
        }
        val apps = context.packageManager.getInstalledApplications(0)
        apps.firstOrNull { app ->
            val label = context.packageManager.getApplicationLabel(app).toString().lowercase().trim()
            label == key || app.packageName.equals(key, true)
        }?.packageName?.let { return it }
        return null
    }

    private suspend fun openSearch(context:Context,url:String,packageName:String?,label:String,query:String):DeviceActionResult{
        val service=JarvisAccessibilityService.active?:return DeviceActionResult("Enable JARVIS Accessibility to verify the search destination.")
        if(!service.canControlCurrentWindow())return DeviceActionResult("Blocked: this screen is protected.")
        val before=service.captureAgentSnapshot()?:return DeviceActionResult("Could not capture a safe screen snapshot before search.")
        val intent=Intent(Intent.ACTION_VIEW,Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if(packageName!=null && context.packageManager.getLaunchIntentForPackage(packageName)!=null)intent.setPackage(packageName)
        try{context.startActivity(intent)}catch(_:Exception){return DeviceActionResult("Could not open $label search.")}
        repeat(12){
            delay(250L)
            if(!service.canControlCurrentWindow())return DeviceActionResult("Search stopped: a protected screen appeared.")
            val after=service.captureAgentSnapshot()?:return@repeat
            val correctDestination=packageName==null||after.ref.packageName==packageName
            if(correctDestination&&com.kingston.jarvis.agent.ActionPostconditionPolicy.isActionComplete(com.kingston.jarvis.agent.ActionPostconditionPolicy.verifyTransition(before,after)))
                return DeviceActionResult("$label search opened; destination screen transition verified.",verified=true,stepCompleted=true)
        }
        return DeviceActionResult("Android accepted the $label search request, but the destination/results screen was not verified.",stepCompleted=false)
    }

    private fun dispatchMedia(context:Context,keyCode:Int,delay:Long){
        lateinit var task:Runnable
        task=Runnable{
            synchronized(pendingLock){pendingMediaCallbacks.remove(task)}
            if(JarvisAccessibilityService.active?.canControlCurrentWindow()!=true)return@Runnable
            val audio=context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,keyCode))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP,keyCode))
        }
        synchronized(pendingLock){pendingMediaCallbacks.add(task);mediaHandler.postDelayed(task,delay.coerceIn(0L,5000L))}
    }
}
