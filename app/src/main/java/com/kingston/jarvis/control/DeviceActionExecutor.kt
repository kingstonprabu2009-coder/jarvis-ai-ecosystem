package com.kingston.jarvis.control

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.provider.Settings
import com.kingston.jarvis.security.SafetyPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

 data class DeviceActionResult(val message:String,val sensitive:Boolean=false,val stopSession:Boolean=false)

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
        if (SafetyPolicy.isFinancialIntent(input) || SafetyPolicy.isRestrictedIntent(input) || SafetyPolicy.requiresConfirmation(input)) {
            return DeviceActionResult("Blocked by JARVIS safety policy.")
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
                        return@withContext DeviceActionResult(snapshot, sensitive = true)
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

    fun execute(context:Context,input:String):DeviceActionResult? {
        val quickCommands=DeviceCommandParser.parse(input)
        // STOP and known local commands never wait for package discovery. Only unknown or
        // ambiguous short phrases consult launchable app labels before falling through to cloud.
        val normalized=SpeechCommandNormalizer.normalizeCommand(input)
        val needsAppLookup=quickCommands==null || quickCommands.any{it.type==DeviceCommandType.CLARIFY}
        val commands=(if(needsAppLookup && normalized.length<=64 && normalized.split(Regex("\\s+")).size<=6){
            DeviceCommandParser.parse(input, installedLaunchableAppLabels(context))?:quickCommands
        }else quickCommands)?:return null
        when(DeviceActionSafetyGate.evaluate(commands)) {
            DeviceActionGateDecision.STOP -> {cancelPendingActions();return DeviceActionResult("Stopping the Live session.",stopSession=true)}
            DeviceActionGateDecision.BLOCKED -> return DeviceActionResult("Blocked by JARVIS safety policy.")
            DeviceActionGateDecision.CONFIRM_REQUIRED -> return DeviceActionResult("This action needs your confirmation. I will not call, send, post, delete, buy or share anything automatically.")
            DeviceActionGateDecision.ALLOW -> Unit
        }
        commands.firstOrNull { it.type == DeviceCommandType.CLARIFY }?.let { return DeviceActionResult(it.value) }
        val screenActions=setOf(DeviceCommandType.BACK,DeviceCommandType.HOME,DeviceCommandType.RECENTS,DeviceCommandType.SCROLL_UP,DeviceCommandType.SCROLL_DOWN,DeviceCommandType.MOVE_LEFT,DeviceCommandType.MOVE_RIGHT,DeviceCommandType.MOVE_UP,DeviceCommandType.MOVE_DOWN,DeviceCommandType.TAP,DeviceCommandType.TYPE_TEXT,DeviceCommandType.READ_SCREEN,DeviceCommandType.READ_DASHBOARD,DeviceCommandType.OPEN_AND_PLAY,DeviceCommandType.PLAY_LAST,DeviceCommandType.PAUSE_MEDIA,DeviceCommandType.SEARCH_WEB,DeviceCommandType.SEARCH_MUSIC,DeviceCommandType.SEARCH_VIDEO)
        if(commands.any{it.type in screenActions}&&JarvisAccessibilityService.active==null)return DeviceActionResult("Enable JARVIS Accessibility in Android Settings to verify the active screen before controlling it.")
        val messages=mutableListOf<String>()
        var sensitive=false
        commands.forEachIndexed { index,command ->
            val mediaDelay=if(index>0 && commands[index-1].type==DeviceCommandType.OPEN_APP && command.type==DeviceCommandType.PLAY_LAST)900L else 0L
            val result=executeOne(context,command,mediaDelay)
            messages+=result.message
            sensitive=sensitive||result.sensitive
            if(result.message.startsWith("Could not")||result.message.startsWith("Blocked")||result.message.startsWith("This action"))return DeviceActionResult(messages.joinToString(" "),sensitive)
        }
        return DeviceActionResult(if (messages.all { it == "OK" }) "OK" else messages.joinToString(" "),sensitive)
    }

    private fun executeOne(context:Context,command:DeviceCommand,mediaDelay:Long=0L):DeviceActionResult {
        if(command.type==DeviceCommandType.BLOCKED)return DeviceActionResult("Blocked by JARVIS safety policy.")
        if(command.type==DeviceCommandType.CONFIRM_REQUIRED)return DeviceActionResult("This action needs your confirmation. I will not call, send, post, delete, buy or share anything automatically.")
        val service=JarvisAccessibilityService.active
        fun accessibilityMissing()=DeviceActionResult("Enable JARVIS Accessibility in Android Settings to verify the active screen before controlling it.")
        // One shared preflight protects every action type, including settings actions that
        // do not themselves go through AccessibilityNodeInfo.
        if(service!=null && !service.canControlCurrentWindow())return DeviceActionResult("Blocked: this screen is protected.")
        return when(command.type){
            DeviceCommandType.BACK->if(service?.safeBack()==true)DeviceActionResult("OK") else accessibilityMissing()
            DeviceCommandType.HOME->if(service?.safeHome()==true)DeviceActionResult("OK") else accessibilityMissing()
            DeviceCommandType.RECENTS->if(service?.safeRecents()==true)DeviceActionResult("OK") else accessibilityMissing()
            DeviceCommandType.SCROLL_UP->if(service?.safeScroll("up")==true)DeviceActionResult("OK") else DeviceActionResult("Could not scroll up on this screen.")
            DeviceCommandType.SCROLL_DOWN->if(service?.safeScroll("down")==true)DeviceActionResult("OK") else DeviceActionResult("Could not scroll down on this screen.")
            DeviceCommandType.MOVE_LEFT->if(service?.safeMove("left")==true)DeviceActionResult("OK") else DeviceActionResult("Could not move left on this screen.")
            DeviceCommandType.MOVE_RIGHT->if(service?.safeMove("right")==true)DeviceActionResult("OK") else DeviceActionResult("Could not move right on this screen.")
            DeviceCommandType.MOVE_UP->if(service?.safeMove("up")==true)DeviceActionResult("OK") else DeviceActionResult("Could not move up on this screen.")
            DeviceCommandType.MOVE_DOWN->if(service?.safeMove("down")==true)DeviceActionResult("OK") else DeviceActionResult("Could not move down on this screen.")
            DeviceCommandType.TAP->if(command.value.isBlank())DeviceActionResult("Tell me the visible button or label to tap.") else if(service?.safeTap(command.value)==true)DeviceActionResult("OK") else DeviceActionResult("Could not safely tap ${command.value} on this screen.")
            DeviceCommandType.TYPE_TEXT->if(command.value.isBlank())DeviceActionResult("Tell me what text to type.") else if(service?.safeType(command.value)==true)DeviceActionResult("Typed the requested text into the focused non-password field.") else DeviceActionResult("Could not safely type here. Check that a normal text field is focused; password and protected screens are blocked.")
            DeviceCommandType.READ_SCREEN->{
                val text=service?.readVisibleText()?:return accessibilityMissing()
                if(text.startsWith("Blocked:"))DeviceActionResult(text) else DeviceActionResult(text.ifBlank{"No visible text found on this screen."},sensitive=true)
            }
            DeviceCommandType.READ_DASHBOARD->{
                val text=service?.readDashboardSnapshot()?:return accessibilityMissing()
                if(text.startsWith("Blocked:"))DeviceActionResult(text) else DeviceActionResult(text,sensitive=true)
            }
            DeviceCommandType.SHOW_APP_DASHBOARD->DeviceActionResult("Use the verified asynchronous dashboard workflow.")
            DeviceCommandType.VOLUME_UP,DeviceCommandType.VOLUME_DOWN,DeviceCommandType.MUTE->{
                val direction=when(command.type){DeviceCommandType.VOLUME_UP->"up";DeviceCommandType.VOLUME_DOWN->"down";else->"mute"}
                val ok=if(service!=null)service.safeAdjustVolume(direction) else {
                    val audio=context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    when(direction){"up"->audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_RAISE,0);"down"->audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_LOWER,0);else->audio.setStreamVolume(AudioManager.STREAM_MUSIC,0,0)}
                    true
                }
                DeviceActionResult(if(ok)"OK" else "Could not change volume.")
            }
            DeviceCommandType.BRIGHTNESS->{
                val value=command.value.toIntOrNull()?:return DeviceActionResult("Brightness value is invalid.")
                if(!Settings.System.canWrite(context)){
                    val intent=Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    DeviceActionResult("Android opened the Modify system settings permission. Allow it, then repeat the brightness command.")
                }else{
                    val ok=Settings.System.putInt(context.contentResolver,Settings.System.SCREEN_BRIGHTNESS,(value.coerceIn(0,100)*255)/100)
                    DeviceActionResult(if(ok)"OK" else "Could not set brightness.")
                }
            }
            DeviceCommandType.OPEN_APP->{
                if(service!=null && !service.canControlCurrentWindow())return DeviceActionResult("Blocked: this screen is protected.")
                val pkg=resolvePackage(context,command.value)?:return DeviceActionResult("Could not find an installed app named ${command.value}.")
                if(SafetyPolicy.isBlockedPackage(pkg))return DeviceActionResult("Blocked by JARVIS safety policy.")
                val launch=context.packageManager.getLaunchIntentForPackage(pkg)?:return DeviceActionResult("Could not launch ${command.value}.")
                // "OK" acknowledges that Android accepted startActivity; it does not claim
                // foreground verification or say that the app was already opened.
                return try{context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));DeviceActionResult("OK")}catch(_:Exception){DeviceActionResult("Could not open ${command.value}.")}
            }
            DeviceCommandType.OPEN_AND_PLAY->{
                if(service!=null && !service.canControlCurrentWindow())return DeviceActionResult("Blocked: this screen is protected.")
                val spotify=resolvePackage(context,"spotify")
                val youtube=resolvePackage(context,"youtube")
                val pkg=spotify?:youtube?:return DeviceActionResult("Spotify or YouTube is not installed. I cannot choose a media app.")
                val launch=context.packageManager.getLaunchIntentForPackage(pkg)?:return DeviceActionResult("Could not launch the selected media app.")
                context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                dispatchMedia(context,KeyEvent.KEYCODE_MEDIA_PLAY,900L)
                DeviceActionResult("Android accepted the media-app launch; play key queued, playback state not verified.")
            }
            DeviceCommandType.PLAY_LAST->{
                dispatchMedia(context,KeyEvent.KEYCODE_MEDIA_PLAY,mediaDelay)
                DeviceActionResult("Media play key queued; playback state is not verified.")
            }
            DeviceCommandType.PAUSE_MEDIA->{
                dispatchMedia(context,KeyEvent.KEYCODE_MEDIA_PAUSE,0L)
                DeviceActionResult("Media pause key queued; playback state is not verified.")
            }
            DeviceCommandType.SEARCH_WEB->openSearch(context,"https://www.google.com/search?q=${Uri.encode(command.value)}",null,"Web",command.value)
            DeviceCommandType.SEARCH_MUSIC->openSearch(context,"https://www.youtube.com/results?search_query=${Uri.encode(command.value)}","com.google.android.youtube","YouTube",command.value)
            DeviceCommandType.SEARCH_VIDEO->openSearch(context,"https://www.youtube.com/results?search_query=${Uri.encode(command.value)}","com.google.android.youtube","YouTube",command.value)
            DeviceCommandType.STOP_SCROLL->DeviceActionResult("Scrolling stopped at the current screen position. Live listening continues.")
            DeviceCommandType.STOP->DeviceActionResult("Stopping the Live session.",stopSession=true)
            DeviceCommandType.CLARIFY->DeviceActionResult(command.value)
            DeviceCommandType.UNDO->DeviceActionResult("Say undo while Live is active to reverse the last verified multi-step command.")
            DeviceCommandType.BLOCKED,DeviceCommandType.CONFIRM_REQUIRED->error("Handled above")
        }
    }

    @Volatile private var cachedLaunchableLabels: List<String>? = null
    @Volatile private var cachedLaunchableApps: List<Pair<String, String>>? = null
    @Volatile private var cachedLaunchableLabelsAt: Long = 0L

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

    private fun openSearch(context:Context,url:String,packageName:String?,label:String,query:String):DeviceActionResult{
        if(JarvisAccessibilityService.active?.canControlCurrentWindow()==false)return DeviceActionResult("Blocked: this screen is protected.")
        val intent=Intent(Intent.ACTION_VIEW,Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if(packageName!=null && context.packageManager.getLaunchIntentForPackage(packageName)!=null)intent.setPackage(packageName)
        return try{context.startActivity(intent);DeviceActionResult("Android accepted the $label search request; displayed results are not verified.")}catch(_:Exception){DeviceActionResult("Could not open $label search.")}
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
