package com.kingston.jarvis

import com.kingston.jarvis.search.DatasetVoiceIntent
import com.kingston.jarvis.search.ApprovedDatasetScheduler
import com.kingston.jarvis.media.CapCutVoiceWorkflow
import android.net.Uri
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.kingston.jarvis.brain.CloudBrainClient
import com.kingston.jarvis.search.SearchStore
import com.kingston.jarvis.search.SearchItem
import com.kingston.jarvis.search.SearchVoiceIntent
import com.kingston.jarvis.search.SearchSafetyPolicy
import com.kingston.jarvis.search.OpenSearchRepository
import com.kingston.jarvis.search.NightSearchScheduler
import com.kingston.jarvis.brain.KnowledgeSource
import com.kingston.jarvis.brain.BrainTask
import com.kingston.jarvis.brain.BrainTaskStore
import com.kingston.jarvis.brain.PromptLibraryEntry
import com.kingston.jarvis.brain.PromptLibraryStore
import com.kingston.jarvis.control.DeviceActionExecutor
import com.kingston.jarvis.control.ScreenCaptureService
import com.kingston.jarvis.control.SpeechCommandNormalizer
import com.kingston.jarvis.media.VideoEditor
import com.kingston.jarvis.media.EditorPreviewPolicy
import com.kingston.jarvis.media.ColorGradePolicy
import com.kingston.jarvis.media.VfxGraph
import com.kingston.jarvis.media.VfxNode
import com.kingston.jarvis.media.VfxNodeType
import com.kingston.jarvis.media.VfxGraphRuntime
import com.kingston.jarvis.media.VideoExportResult
import com.kingston.jarvis.media.VideoExportPolicy
import com.kingston.jarvis.media.VideoExportChoice
import com.kingston.jarvis.media.DeviceVideoCapabilities
import com.kingston.jarvis.media.VideoExportOverrideStore
import com.kingston.jarvis.media.VideoExportJournal
import com.kingston.jarvis.media.AudioTrack
import com.kingston.jarvis.media.AudioTrackPlanner
import com.kingston.jarvis.media.MotionKeyframe
import com.kingston.jarvis.media.BeatCutPlanner
import com.kingston.jarvis.media.ClipMotionPlanner
import com.kingston.jarvis.media.ChatAttachmentProcessor
import com.kingston.jarvis.media.VideoSegment
import com.kingston.jarvis.media.VideoTrack
import com.kingston.jarvis.media.TimedCaption
import com.kingston.jarvis.media.TimedCaptionPlanner
import com.kingston.jarvis.media.VideoEditProject
import com.kingston.jarvis.media.VideoStyleProfileStore
import com.kingston.jarvis.media.VideoStyleProfile
import com.kingston.jarvis.media.ReferenceVideoAnalyzer
import com.kingston.jarvis.media.VideoEditMediaResolver
import com.kingston.jarvis.media.VideoClipSource
import com.kingston.jarvis.media.VideoStyleApplier
import com.kingston.jarvis.media.NoReferenceReelRules
import com.kingston.jarvis.media.VideoEditChatIntent
import com.kingston.jarvis.media.CapCutReferenceStore
import com.kingston.jarvis.media.CapCutEditPlanBuilder
import com.kingston.jarvis.media.MotionGraphicsTemplateLibrary
import com.kingston.jarvis.media.MotionGraphicsPlanner
import com.kingston.jarvis.media.MotionGraphic
import com.kingston.jarvis.media.CapCutEditBrainStore
import com.kingston.jarvis.media.CapCutEditPlan
import com.kingston.jarvis.media.CapCutPreparedEdit
import com.kingston.jarvis.media.JarvisPreparedEdit
import com.kingston.jarvis.media.VideoTimelineEditor
import com.kingston.jarvis.media.VideoEditUndoHistory
import com.kingston.jarvis.media.EditProjectStore
import com.kingston.jarvis.media.MeeshoProduct
import com.kingston.jarvis.media.MeeshoReelPromptBuilder
import com.kingston.jarvis.security.SafetyPolicy
import com.kingston.jarvis.workspace.WorkspaceFolderStore
import androidx.documentfile.provider.DocumentFile
import com.kingston.jarvis.security.SecureApiKeyStore
import com.kingston.jarvis.security.CrashReportManager
import com.kingston.jarvis.ui.OrbView
import com.kingston.jarvis.ui.AttachmentThumbnail
import com.kingston.jarvis.ui.ChatMessageList
import com.kingston.jarvis.ui.LiveOrbPanel
import com.kingston.jarvis.ui.AdminInvitePanel
import com.kingston.jarvis.ui.AdminCrashReportsPanel
import com.kingston.jarvis.voice.VoiceAvailability
import com.kingston.jarvis.voice.VoiceEngine
import com.kingston.jarvis.voice.LiveVoiceForegroundService
import com.kingston.jarvis.voice.LiveSessionRuntime
import com.kingston.jarvis.voice.MicrophoneCapture
import com.kingston.jarvis.voice.TranscriptCapture
import com.kingston.jarvis.voice.LocalCommandRouter
import com.kingston.jarvis.voice.VoiceSessionGate
import com.kingston.jarvis.voice.VoiceStage
import com.kingston.jarvis.voice.LiveDiagnosticsLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import android.graphics.Bitmap
import android.graphics.BitmapFactory

private val bg=Color(0xFF030811)
private val panel=Color(0xFF0A1728)
private val cyan=Color(0xFF00D9FF)
private val muted=Color(0xFF7C9CB5)
private val green=Color(0xFF59E6B5)

internal fun loadChatHistory(context:android.content.Context):List<Pair<String,String>> = try {
    val raw=context.getSharedPreferences("jarvis_chat_history_v1",android.content.Context.MODE_PRIVATE).getString("messages","[]")?:"[]"
    val a=JSONArray(raw)
    buildList { for(i in 0 until a.length()){val o=a.optJSONObject(i)?:continue;val response=o.optString("jarvis");add(o.optString("user") to if(response=="Thinking…"||response=="thinking…")"Request interrupted before a cloud response. Please resend." else response)} }
} catch(_:Exception){emptyList()}

private fun saveChatHistory(context:android.content.Context,items:List<Pair<String,String>>){
    val a=JSONArray();items.takeLast(100).forEach{(user,jarvis)->a.put(JSONObject().put("user",user).put("jarvis",jarvis))}
    context.getSharedPreferences("jarvis_chat_history_v1",android.content.Context.MODE_PRIVATE).edit().putString("messages",a.toString()).apply()
}

private fun loadLiveHistory(context:android.content.Context):List<Pair<String,String>> = try {
    val raw=context.getSharedPreferences("jarvis_live_history_v1",android.content.Context.MODE_PRIVATE).getString("messages","[]")?:"[]"
    val a=JSONArray(raw)
    buildList { for(i in 0 until a.length()){val o=a.optJSONObject(i)?:continue;add(o.optString("user") to o.optString("jarvis"))} }
} catch(_:Exception){emptyList()}

private fun saveLiveHistory(context:android.content.Context,items:List<Pair<String,String>>){
    val a=JSONArray();items.takeLast(100).forEach{(user,jarvis)->a.put(JSONObject().put("user",user).put("jarvis",jarvis))}
    context.getSharedPreferences("jarvis_live_history_v1",android.content.Context.MODE_PRIVATE).edit().putString("messages",a.toString()).apply()
}

private fun accessibilityServiceEnabled(context:android.content.Context):Boolean{
    val enabled=android.provider.Settings.Secure.getString(context.contentResolver,android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
    val component=android.content.ComponentName(context,com.kingston.jarvis.control.JarvisAccessibilityService::class.java).flattenToString()
    return enabled.split(':').any{it.equals(component,true)}
}

private fun notificationsAllowed(context:android.content.Context):Boolean{
    val runtimeGranted=android.os.Build.VERSION.SDK_INT<33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED
    return runtimeGranted && androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
}


@Composable
private fun DashboardCardsScreen(cards:List<com.kingston.jarvis.control.DashboardCard>,onClose:()->Unit,motionEnabled:Boolean){
    Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                Text("HOLOGRAPHIC DASHBOARD",color=cyan,fontSize=17.sp)
                Text("உண்மையான வாசிப்பு மட்டும் · Read-only",color=muted,fontSize=10.sp)
            }
            TextButton(onClick=onClose){Text("CLOSE ✕",color=cyan)}
        }
        if(cards.isEmpty()){
            Column(Modifier.fillMaxWidth().weight(1f),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                Text("Dashboard data கிடைக்கல",color=Color.White,fontSize=16.sp)
                Text("Part A-la verified snapshot kidaikkumbodhu card varum.",color=muted,fontSize=11.sp)
            }
        }else{
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)){
                val cardWidth=(maxWidth-16.dp).coerceAtMost(420.dp)
                LazyRow(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=8.dp,vertical=4.dp),horizontalArrangement=Arrangement.spacedBy(14.dp)){
                    items(cards,key={it.id}){card->DashboardHolographicCard(card,Modifier.width(cardWidth).fillMaxHeight(),motionEnabled)}
                }
            }
            Text("Swipe ← → to view cards",color=muted,fontSize=9.sp,modifier=Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable
private fun DashboardHolographicCard(card:com.kingston.jarvis.control.DashboardCard,modifier:Modifier=Modifier,motionEnabled:Boolean){
    var entered by remember(card.id,motionEnabled){mutableStateOf(!motionEnabled)}
    LaunchedEffect(card.id,motionEnabled){if(motionEnabled)entered=true}
    val entryScale by animateFloatAsState(targetValue=if(entered)1f else .97f,animationSpec=if(motionEnabled)tween(420) else snap(),label="dashboard-card-entry")
    val shape=RoundedCornerShape(22.dp)
    Column(
        modifier.graphicsLayer{scaleX=entryScale;scaleY=entryScale}
            .background(Brush.linearGradient(listOf(Color(0xFF102A40),Color(0xFF101A31),Color(0xFF071522))),shape)
            .border(1.dp,Brush.linearGradient(listOf(Color(0xFF00E5FF),Color(0xFF467BFF),Color(0xFF00A7C7))),shape)
            .padding(18.dp).verticalScroll(rememberScrollState()),
        verticalArrangement=Arrangement.spacedBy(12.dp)
    ){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            Text("JARVIS / INSIGHTS",color=cyan,fontSize=9.sp)
            Text("● READ ONLY",color=Color(0xFF72E6C1),fontSize=8.sp)
        }
        Text(card.appName,color=Color.White,fontSize=26.sp,maxLines=2)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(listOf(Color.Transparent,cyan.copy(alpha=.8f),Color.Transparent))))
        Text(card.status,color=muted,fontSize=10.sp)
        if(card.appName=="JARVIS REELS"){
            Column(Modifier.fillMaxWidth().background(Color(0xFF0A1D2D),RoundedCornerShape(14.dp)).border(1.dp,Color(0xFF00D8F0).copy(alpha=.45f),RoundedCornerShape(14.dp)).padding(14.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
                Text("REELS IDEAS · HOOK · CAPTION · TITLE",color=cyan,fontSize=10.sp)
                if(card.insights.isEmpty()) Text("Data pothaadhu",color=Color(0xFFFFC36A),fontSize=20.sp)
                card.insights.forEachIndexed { i, item -> Text("${i+1}. $item",color=Color.White,fontSize=12.sp) }
                card.tips.forEach { Text(it,color=muted,fontSize=10.sp) }
            }
        }else if(card.metrics.isEmpty()){
            Column(Modifier.fillMaxWidth().background(Color(0xFF172B3C),RoundedCornerShape(14.dp)).padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Text("முடியல",color=Color(0xFFFFC36A),fontSize=20.sp)
                Text("Indha screen-la readable metric values kidaikkala. Fake numbers kaattala.",color=muted,fontSize=11.sp)
            }
        }else{
            card.metrics.chunked(2).forEach{pair->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    pair.forEach{metric->
                        Column(Modifier.weight(1f).background(Color(0xFF0A1D2D),RoundedCornerShape(14.dp)).border(1.dp,Color(0xFF1B7892).copy(alpha=.55f),RoundedCornerShape(14.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text(when(metric.key){
                                "views","product_views"->"Views · paarvaigal"
                                "reach","accounts_reached"->"Reach · serndha accounts"
                                "impressions"->"Impressions · kaattappattadhu"
                                "followers"->"Followers · pinthodarvor"
                                "subscribers"->"Subscribers"
                                "watch_time","total_watch_time","average_view_duration"->"Watch time · paarkkum neram"
                                "engagement","engaged_accounts"->"Engagement · interactions"
                                "profile_activity","profile_visits"->"Profile activity"
                                "website_taps","link_clicks","clicks"->"Clicks · tap count"
                                "likes"->"Likes · viruppangal"
                                "comments"->"Comments · karuthugal"
                                "shares"->"Shares · pagirvugal"
                                "saves"->"Saves · save count"
                                "orders"->"Orders · order count"
                                "sales"->"Sales · virpanai"
                                "revenue"->"Revenue · varumanam"
                                "commission"->"Commission · kidaikkum thogai"
                                else->metric.label.replaceFirstChar{it.uppercase()}
                            },color=muted,fontSize=10.sp,maxLines=2)
                            Text(metric.value,color=Color.White,fontSize=21.sp,maxLines=2)
                            if(metric.trend!=null)Text(metric.trend,color=when(metric.trendDirection){1->Color(0xFF72E6C1);-1->Color(0xFFFFA6A6);else->muted},fontSize=9.sp,maxLines=2)
                            else Text("Trend: innum compare data illa",color=muted,fontSize=8.sp,maxLines=2)
                        }
                    }
                    if(pair.size==1)Spacer(Modifier.weight(1f))
                }
            }
        }
        if(card.insights.isNotEmpty()){
            Column(Modifier.fillMaxWidth().background(Color(0xFF0A1D2D),RoundedCornerShape(14.dp)).border(1.dp,Color(0xFF00D8F0).copy(alpha=.45f),RoundedCornerShape(14.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
                Text("INSIGHTS · evidence only",color=cyan,fontSize=10.sp)
                card.insights.forEach { Text("• "+it,color=Color.White,fontSize=10.sp,maxLines=3) }
            }
        }
        if(card.tips.isNotEmpty()){
            Column(Modifier.fillMaxWidth().background(Color(0xFF10233A),RoundedCornerShape(14.dp)).border(1.dp,Color(0xFF537BFF).copy(alpha=.6f),RoundedCornerShape(14.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
                Text("GROWTH TIPS · OPEN MODEL",color=Color(0xFF9EBBFF),fontSize=10.sp)
                card.tips.forEachIndexed { index,tip -> Text("${index+1}. $tip",color=Color.White,fontSize=10.sp,maxLines=4) }
            }
        }
        if(card.commentsSummary.isNotBlank()){
            Column(Modifier.fillMaxWidth().background(Color(0xFF172438),RoundedCornerShape(14.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                Text("COMMENTS · READ ONLY",color=cyan,fontSize=10.sp)
                Text(card.commentsSummary,color=Color.White,fontSize=10.sp,maxLines=5)
            }
        }
        Spacer(Modifier.height(2.dp))
        Text("கடைசியாக update: "+card.lastUpdated,color=muted,fontSize=9.sp)
        if(card.dateRange.isNotBlank())Text("Period: "+card.dateRange,color=muted,fontSize=9.sp)
        Text("Read-only · Accessibility visible text · No actions",color=Color(0xFF70CFE0),fontSize=8.sp)
    }
}

@Composable private fun SettingToggle(label:String,detail:String,checked:Boolean,onChecked:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
        Column(Modifier.weight(1f)){Text(label,color=Color.White,fontSize=12.sp);Text(detail,color=muted,fontSize=9.sp)}
        Switch(checked=checked,onCheckedChange=onChecked)
    }
}

@Composable private fun SettingChoice(label:String,value:String,onClick:()->Unit){
    Row(Modifier.fillMaxWidth().padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
        Text(label,color=Color.White,fontSize=12.sp);TextButton(onClick=onClick){Text(value,color=cyan,fontSize=11.sp)}
    }
}

class MainActivity:ComponentActivity(){
    companion object {
        /** Instrumentation-only dependency seam; production defaults to Gemini Live. */
        @Volatile var voiceEngineFactoryForTests: (() -> VoiceEngine)? = null
        @Volatile var directAsrInjectionForTests: Boolean = false
        @Volatile var activityCreatedAtMs: Long = 0L
        fun isDirectAsrInjectionEnabled(): Boolean = BuildConfig.DEBUG && directAsrInjectionForTests
    }
    @Volatile var debugVoiceEngine: VoiceEngine? = null
    @Volatile var debugAsrTextInjector: ((String) -> Unit)? = null
    @Volatile var debugOrbView: OrbView? = null
    @Volatile var debugOrbFrameMs: Float = 0f
    @Volatile var debugOrbFps: Int = 0
    private var renderStatus by mutableStateOf("No render started")
    private var screenCaptureStatus by mutableStateOf(if(ScreenCaptureService.isActive)"Screen sharing active · local preview only" else "Screen sharing not active")
    private var screenCaptureActive by mutableStateOf(ScreenCaptureService.isActive)
    private var screenCaptureFrame by mutableStateOf<Bitmap?>(ScreenCaptureService.latestFrame)
    private var selectedVideoUris by mutableStateOf(emptyList<Uri>())
    private var selectedOverlayVideoUris by mutableStateOf(emptyList<Uri>())
    private var videoPickerTarget="MAIN"
    private var selectedSfxUris by mutableStateOf(emptyList<Uri>())
    private var workspaceFolderRevision by mutableIntStateOf(0)
    private val pickWorkspaceFolder=registerForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri:Uri?->
        if(uri!=null){
            val picked=runCatching{WorkspaceFolderStore.acceptPickerResult(this,uri)}
            renderStatus=if(picked.isSuccess)"Folder selected · confirmation required" else "Folder permission could not be saved"
            workspaceFolderRevision++
        }
    }
    private val pickVideo=registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris:List<Uri>->
        uris.forEach{uri->runCatching{contentResolver.takePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
        if(videoPickerTarget=="OVERLAY"){
            selectedOverlayVideoUris=uris
            renderStatus=if(uris.isEmpty())"No overlay clips selected" else "${uris.size} overlay video clip(s) selected"
        }else{
            selectedVideoUris=uris
            renderStatus=if(uris.isEmpty())"No clips selected" else "${uris.size} main video clip(s) selected · configure timeline before export"
        }
    }
    private val pickSfx=registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris:List<Uri>->
        uris.forEach{uri->runCatching{contentResolver.takePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
        selectedSfxUris=uris
        renderStatus=if(uris.isEmpty())"No SFX selected" else "${uris.size} SFX audio clip(s) selected"
    }
    private val screenCaptureLauncher=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
        val data=result.data
        if(result.resultCode==RESULT_OK&&data!=null){
            screenCaptureStatus="Starting screen sharing…"
            ScreenCaptureService.start(this,result.resultCode,data)
        }else screenCaptureStatus="Screen sharing consent declined; nothing was captured."
    }
    private fun requestScreenCapture(){
        if(!notificationsAllowed(this)){
            screenCaptureStatus="Enable notifications first so screen sharing has a visible STOP control."
            startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,packageName))
            return
        }
        val manager=getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
        screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
    }
    private fun stopScreenCapture(){ScreenCaptureService.stop(this)}
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
        activityCreatedAtMs=SystemClock.elapsedRealtime()
        val startupTrace=com.kingston.jarvis.observability.PerformanceTrace.begin("activity_startup")
        com.kingston.jarvis.observability.PerformanceTrace.memorySnapshot()
        screenCaptureActive=ScreenCaptureService.isActive
        screenCaptureFrame=ScreenCaptureService.latestFrame
        ScreenCaptureService.frameListener={bitmap->runOnUiThread{screenCaptureFrame=bitmap;screenCaptureActive=true}}
        ScreenCaptureService.statusListener={status->runOnUiThread{screenCaptureStatus=status;screenCaptureActive=ScreenCaptureService.isActive}}
        android.util.Log.i("JarvisStartup","activity_create at_elapsed_realtime_ms=$activityCreatedAtMs")
        com.kingston.jarvis.observability.PerformanceTrace.end(startupTrace,"activity_created")
        getSharedPreferences("jarvis_daily_commands_v1",MODE_PRIVATE).edit().remove("pending_action").remove("pending_number").remove("pending_text").remove("contact_candidates").apply()
        getSharedPreferences("jarvis_reference_style_library_v1",MODE_PRIVATE).edit().remove("pending_delete").apply()
        getSharedPreferences("jarvis_watch_learn_v1",MODE_PRIVATE).edit().putBoolean("discard_pending",false).putBoolean("learn_active",false).apply()
        setContent{JarvisApp(JarvisAppState(onPickVideo={videoPickerTarget="MAIN";pickVideo.launch(arrayOf("video/*"))},onPickOverlayVideo={videoPickerTarget="OVERLAY";pickVideo.launch(arrayOf("video/*"))},onPickSfx={pickSfx.launch(arrayOf("audio/*"))},onPickWorkspaceFolder={pickWorkspaceFolder.launch(null)},workspaceFolderRevision=workspaceFolderRevision,selectedVideoUris=selectedVideoUris,selectedOverlayVideoUris=selectedOverlayVideoUris,onOverlayVideoConsumed={selectedOverlayVideoUris=emptyList()},selectedSfxUris=selectedSfxUris,onExportProject={project,onResult->VideoEditor(this).exportProject(project,{status->runOnUiThread{renderStatus=status}},{result->runOnUiThread{renderStatus=if(result.isSuccess){val exported=result.getOrNull()!!;"Saved: ${exported.mediaStoreUri?:exported.file.absolutePath} · ${exported.file.length()} bytes · render time included"}else "Render error: ${result.exceptionOrNull()?.message}";onResult(result)}})},renderStatus=renderStatus,screenCaptureStatus=screenCaptureStatus,screenCaptureActive=screenCaptureActive,screenCaptureFrame=screenCaptureFrame,onStartScreenCapture={requestScreenCapture()},onStopScreenCapture={stopScreenCapture()},onOrbCreated={debugOrbView=it},onFrameMetrics={ms,f->debugOrbFrameMs=ms;debugOrbFps=f}))}}
    override fun onDestroy(){
        if(ScreenCaptureService.frameListener!=null)ScreenCaptureService.frameListener=null
        if(ScreenCaptureService.statusListener!=null)ScreenCaptureService.statusListener=null
        super.onDestroy()
    }
}

private data class JarvisAppState(
 val onPickVideo:()->Unit,val onPickOverlayVideo:()->Unit,val onPickSfx:()->Unit,val onPickWorkspaceFolder:()->Unit,
 val workspaceFolderRevision:Int,val selectedVideoUris:List<Uri>,val selectedOverlayVideoUris:List<Uri>,val onOverlayVideoConsumed:()->Unit,
 val selectedSfxUris:List<Uri>,val onExportProject:(VideoEditProject,(Result<VideoExportResult>)->Unit)->Unit,
 val renderStatus:String,val screenCaptureStatus:String,val screenCaptureActive:Boolean,val screenCaptureFrame:Bitmap?,
 val onStartScreenCapture:()->Unit,val onStopScreenCapture:()->Unit,
 val onOrbCreated:(OrbView)->Unit,val onFrameMetrics:(Float,Int)->Unit)


@Composable private fun LiveScreen(content: @Composable () -> Unit) { content() }
@Composable private fun ChatScreen(content: @Composable () -> Unit) { content() }
@Composable private fun VoiceScreen(content: @Composable () -> Unit) { content() }
@Composable private fun WorkspaceScreen(content: @Composable () -> Unit) { content() }

@Composable private fun JarvisApp(input:JarvisAppState){
 val onPickVideo=input.onPickVideo; val onPickOverlayVideo=input.onPickOverlayVideo; val onPickSfx=input.onPickSfx; val onPickWorkspaceFolder=input.onPickWorkspaceFolder
 val workspaceFolderRevision=input.workspaceFolderRevision; val selectedVideoUris=input.selectedVideoUris; val selectedOverlayVideoUris=input.selectedOverlayVideoUris; val onOverlayVideoConsumed=input.onOverlayVideoConsumed
 val selectedSfxUris=input.selectedSfxUris; val onExportProject=input.onExportProject; val renderStatus=input.renderStatus; val screenCaptureStatus=input.screenCaptureStatus; val screenCaptureActive=input.screenCaptureActive; val screenCaptureFrame=input.screenCaptureFrame; val onStartScreenCapture=input.onStartScreenCapture; val onStopScreenCapture=input.onStopScreenCapture; val onOrbCreated=input.onOrbCreated; val onFrameMetrics=input.onFrameMetrics

    val context=androidx.compose.ui.platform.LocalContext.current
    var backupStatus by remember{mutableStateOf("No local backup yet")}
    var pendingRestoreJson by remember{mutableStateOf<String?>(null)}
    var showRestoreConfirm by remember{mutableStateOf(false)}
    val createLocalBackup=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        if(uri==null){backupStatus="Backup save cancel pannitten."}else runCatching{
            val json=com.kingston.jarvis.control.LocalBackupStore.create(context)
            context.contentResolver.openOutputStream(uri,"w")?.bufferedWriter(Charsets.UTF_8)?.use{it.write(json)}?:error("File write open aagala")
            backupStatus="Backup ready · version 1 · selected location-la save aachu"
        }.onFailure{backupStatus=it.message?:"Backup create fail aachu"}
    }
    val openLocalBackup=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri==null){backupStatus="Restore file select pannala."}else runCatching{
            val raw=context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use{it.readText()}?:error("File read panna mudiyala")
            com.kingston.jarvis.control.LocalBackupStore.validate(raw)
            pendingRestoreJson=raw;showRestoreConfirm=true
            backupStatus="Backup valid · restore confirmation wait pannudhu"
        }.onFailure{pendingRestoreJson=null;showRestoreConfirm=false;backupStatus=if(it.message?.contains("JARVIS backup") == true)"Idhu JARVIS backup illa." else (it.message?:"Backup read fail aachu")}
    }
    val settingsPrefs=remember{context.getSharedPreferences("jarvis_settings_v1",android.content.Context.MODE_PRIVATE)}
    remember(context){com.kingston.jarvis.control.TamilCorrectionMemory.initialize(context)}
    val voicePrefs=remember{context.getSharedPreferences("jarvis_voice_prefs_v1",android.content.Context.MODE_PRIVATE)}
    val initialLivePauseSeconds=remember(voicePrefs){
        val alreadyMigrated=voicePrefs.getBoolean("live_pause_quick_default_6_0",false)
        val stored=if(voicePrefs.contains("live_pause_seconds"))voicePrefs.getFloat("live_pause_seconds",0.8f) else null
        // Replace the previous forced 2.5 s default once; retain other deliberate slider choices.
        val migrated=com.kingston.jarvis.voice.VoiceActivityGate.migratePauseSeconds(stored,alreadyMigrated)
        voicePrefs.edit().putFloat("live_pause_seconds",migrated).putBoolean("live_pause_quick_default_6_0",true).apply()
        migrated
    }
    var livePauseSeconds by remember{mutableFloatStateOf(initialLivePauseSeconds)}
    val livePauseMs=remember{java.util.concurrent.atomic.AtomicLong((livePauseSeconds*1000f).toLong())}
    var privateMode by remember{mutableStateOf(settingsPrefs.getBoolean("private_mode",false))}
    var liveCursorEnabled by remember{mutableStateOf(settingsPrefs.getBoolean("live_cursor_enabled",true))}
    var languageChoice by remember{mutableStateOf(settingsPrefs.getString("language","Auto detect")?:"Auto detect")}
    var modelChoice by remember{mutableStateOf(settingsPrefs.getString("model","Cloud")?:"Cloud")}
    var themeChoice by remember{mutableStateOf(settingsPrefs.getString("theme","Dark")?.let{if(it=="System")"Dark" else it}?:"Dark")}
    var animationChoice by remember{mutableStateOf(settingsPrefs.getString("animation","High")?:"High")}
    var voiceEngineStatus by remember{mutableStateOf("Gemini Live · not connected yet")}
    val cloud=remember{CloudBrainClient(context)}
    val appUpdateManager=remember(context){AppUpdateManager(context)}
    val hostActivity=context as? MainActivity
    val geminiLive: VoiceEngine = remember(context,cloud){
        (MainActivity.voiceEngineFactoryForTests?.invoke() ?: com.kingston.jarvis.voice.GeminiLiveVoiceClient(
            context,{cloud.endpoint()},{cloud.token()},
            onAuthenticationExpired={cloud.invalidateSession("gemini_live_token_401")}
        ))
            .also { hostActivity?.debugVoiceEngine=it }
    }
    fun updateVoiceStatusOnMain(block:()->Unit){android.os.Handler(android.os.Looper.getMainLooper()).post(block)}
    DisposableEffect(geminiLive) {
        geminiLive.setConnectionStatusListener { status ->
            updateVoiceStatusOnMain { voiceEngineStatus = status }
        }
        onDispose { geminiLive.setConnectionStatusListener {} }
    }
    val searchStore=remember{SearchStore(context)}
    var searchItems by remember{mutableStateOf(searchStore.latest())}
    var searchSummary by remember{mutableStateOf("Enter a topic to research public sources, or use the voice command: search <topic>.") }
    var searchBusy by remember{mutableStateOf(false)}
    var researchQuery by remember{mutableStateOf("")}
    val crashReportManager=remember(context){CrashReportManager(context).also{it.install()}}
    var pendingCrashReport by remember{mutableStateOf(crashReportManager.readPending())}
    var crashReportStatus by remember{mutableStateOf(if(pendingCrashReport==null)"No pending crash report" else "A redacted crash report is stored locally.")}
    var crashBusy by remember{mutableStateOf(false)}
    var updateBusy by remember{mutableStateOf(false)}
    var updateStatus by remember{mutableStateOf("Not checked")}
    var updateUrl by remember{mutableStateOf("")}
    var updateHash by remember{mutableStateOf("")}
    var updateDownloadBusy by remember{mutableStateOf(false)}
    var verifiedUpdateFile by remember{mutableStateOf<java.io.File?>(null)}
    val remoteContentManager=remember(context){RemoteContentUpdateManager(context)}
    var remoteContentStatus by remember{mutableStateOf("Remote feature updates not checked")}
    var remoteContentBusy by remember{mutableStateOf(false)}
    var passwordBusy by remember{mutableStateOf(false)}
    var currentPassword by remember{mutableStateOf("")}
    var newPassword by remember{mutableStateOf("")}
    var passwordStatus by remember{mutableStateOf("Password changes require the current password.")}
    var backupBusy by remember{mutableStateOf(false)}
    var advancedSettingsOpen by remember{mutableStateOf(false)}
    var showBackupConfirm by remember{mutableStateOf(false)}
    var showCrashDeleteConfirm by remember{mutableStateOf(false)}
    var showCrashSendConfirm by remember{mutableStateOf(false)}
    var auditBusy by remember{mutableStateOf(false)}
    var auditStatus by remember{mutableStateOf("Not run")}
    val voice=remember{VoiceAvailability(context)}
    val setupPrefs=remember{context.getSharedPreferences("jarvis_setup_wizard_v1",android.content.Context.MODE_PRIVATE)}
    var setupWizardActive by remember{mutableStateOf(false)}
    var setupWizardStep by remember{mutableIntStateOf(-1)}
    fun speakSetupStep(){
        if(!setupWizardActive)return
        val steps=com.kingston.jarvis.control.VoiceSetupWizard.steps(context)
        val next=(setupWizardStep.coerceAtLeast(0) until steps.size).firstOrNull{steps[it].required && !steps[it].granted}
        if(next==null){
            setupWizardActive=false;setupWizardStep=steps.size
            setupPrefs.edit().putBoolean("completed",true).apply()
            geminiLive.speak("Setup complete. JARVIS permissions status check mudinjiduchu.",
                onFirstAudio={updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live speaking"}},
                onComplete={updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live ready"}},
                onFallback={reason->updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live error · $reason"}})
            return
        }
        setupWizardStep=next
        val step=steps[next]
        val requiredCount=steps.count{it.required}
        val requiredIndex=steps.take(next+1).count{it.required}
        val prompt="Required setup step $requiredIndex of $requiredCount. ${step.prompt}. Settings open aagum; neenga permission allow pannitu JARVIS-ku thirumbi vaanga. Skip panna setup skip sollunga."
        geminiLive.speak(prompt,
            onFirstAudio={updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live speaking"}},
            onComplete={updateVoiceStatusOnMain{
                voiceEngineStatus="Gemini Live ready"
                if(setupWizardActive && setupWizardStep==next && !step.granted){runCatching{com.kingston.jarvis.control.VoiceSetupWizard.openSettings(context,step)}}
            }},
            onFallback={reason->updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live error · $reason"}})
    }
    fun startSetupWizard(restart:Boolean=false){
        setupWizardActive=true
        setupWizardStep=if(restart)0 else setupWizardStep.coerceAtLeast(0)
        setupPrefs.edit().putBoolean("started",true).apply()
        speakSetupStep()
    }
    LaunchedEffect(Unit){
        val pending=com.kingston.jarvis.safety.BackgroundResourceGuard.consumePendingSpeech(context)
        if(!pending.isNullOrBlank())geminiLive.speak(pending,
            {updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live speaking"}},
            {updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live ready"}},
            {reason->updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live error · $reason"}})
        val skipSetupForDebugInstrumentation = BuildConfig.DEBUG &&
            context.getSharedPreferences("jarvis_test_flags",android.content.Context.MODE_PRIVATE)
                .getBoolean("skip_first_run_setup_wizard",false)
        if(!skipSetupForDebugInstrumentation && !setupPrefs.getBoolean("completed",false) && !setupPrefs.getBoolean("skipped",false) && !setupPrefs.getBoolean("started",false))startSetupWizard()
    }
    var orbView by remember{mutableStateOf<OrbView?>(null)}
    var authenticated by remember{mutableStateOf(cloud.isLoggedIn())}
    var tab by remember{mutableStateOf("LIVE")}
    var dashboardReturnTab by remember{mutableStateOf("LIVE")}
    var dashboardCards by remember{mutableStateOf(emptyList<com.kingston.jarvis.control.DashboardCard>())}
    fun presentDashboardCard(appName:String,snapshot:String){
        if(!privateMode)com.kingston.jarvis.control.DashboardSnapshotCache.save(context,appName,snapshot)
        val card=com.kingston.jarvis.control.DashboardCardFactory.fromSnapshot(context,appName,snapshot)
        dashboardCards=(dashboardCards+card).takeLast(12)
        if(tab!="DASHBOARD")dashboardReturnTab=tab
        tab="DASHBOARD"
    }
    fun presentCachedDashboardCard(appName:String):String {
        if(privateMode)return "Private Mode active; dashboard cache skip panniten."
        val cached=com.kingston.jarvis.control.DashboardSnapshotCache.load(context,appName)
            ?: return "${appName} dashboard cache-la data illa. Background refresh innum setup aagala; app screen touch pannala."
        val card=com.kingston.jarvis.control.DashboardCardFactory.fromSnapshot(context,appName,cached.first)
        val ageMinutes=((System.currentTimeMillis()-cached.second).coerceAtLeast(0L)/60000L)
        val ageText=if(ageMinutes<1)"ippodhu" else "${ageMinutes} nimidam munnaadi"
        val stale=ageMinutes>=24L*60L
        val cachedCard=card.copy(lastUpdated=ageText,status=card.status+if(stale)" · DATA STALE · night refresh not configured" else " · cached snapshot")
        dashboardCards=(dashboardCards+cachedCard).takeLast(12)
        if(tab!="DASHBOARD")dashboardReturnTab=tab
        tab="DASHBOARD"
        return if(stale)"Data pazhaiyadhu. Raathiri refresh panna safe background flow innum configure aagala. Last update $ageText." else if(card.summary.isBlank())"Data pothaadhu. ${card.status}" else card.summary
    }
    var mode by remember{mutableIntStateOf(0)}
    var input by remember{mutableStateOf("")}
    var reply by remember{mutableStateOf("Use your account credentials or an owner-issued invite code.")}
    var cloudStatus by remember{mutableStateOf(if(authenticated)"CONNECTING TO CLOUD" else "SIGNED OUT")}
    var connectionStatus by remember{mutableStateOf("CLOUD URL NOT SET")}
    var modelLabel by remember{mutableStateOf("MODEL NOT CALLED YET")}
    var task by remember{mutableStateOf("No active task")}
    var chatMessages by remember{mutableStateOf(loadChatHistory(context))}
    var chatDraft by remember{mutableStateOf("")}
    var chatBusy by remember{mutableStateOf(false)}
    var chatAttachments by remember{mutableStateOf(emptyList<Uri>())}
    var pendingEditExport by remember{mutableStateOf(false)}
    var localEditSummary by remember{mutableStateOf("")}
    var localEditInProgress by remember{mutableStateOf(false)}
    var chatAttachmentStatus by remember{mutableStateOf("")}
    var chatAttachmentMenu by remember{mutableStateOf(false)}
    var previewAttachmentUri by remember{mutableStateOf<Uri?>(null)}
    val chatImageAttachments=remember{mutableStateMapOf<String,List<Uri>>()}
    var chatSources by remember{mutableStateOf(emptyList<KnowledgeSource>())}
    val chatScope=rememberCoroutineScope()
    val taskStore=remember{BrainTaskStore(context)}
    var brainTasks by remember{mutableStateOf(taskStore.load())}
    var taskDraft by remember{mutableStateOf("")}
    var workspaceFileStatus by remember{mutableStateOf("Choose one folder to browse its files only.")}
    var workspaceFolderStatus by remember{mutableStateOf(WorkspaceFolderStore.status(context))}
    var workspaceFolderName by remember{mutableStateOf(WorkspaceFolderStore.activeFolderName(context).orEmpty())}
    var pendingWorkspaceFolderName by remember{mutableStateOf(WorkspaceFolderStore.pendingFolderName(context).orEmpty())}
    var workspaceTreeFiles by remember{mutableStateOf(WorkspaceFolderStore.listFiles(context))}
    var pendingWorkspaceDelete by remember{mutableStateOf<DocumentFile?>(null)}
    fun refreshWorkspaceFolder(){
        workspaceFolderStatus=WorkspaceFolderStore.status(context)
        workspaceFolderName=WorkspaceFolderStore.activeFolderName(context).orEmpty()
        pendingWorkspaceFolderName=WorkspaceFolderStore.pendingFolderName(context).orEmpty()
        workspaceTreeFiles=WorkspaceFolderStore.listFiles(context)
    }
    LaunchedEffect(tab,workspaceFolderRevision){if(tab=="WORKSPACE"||tab=="FILES")refreshWorkspaceFolder()}
    fun updateBrainTasks(next:List<BrainTask>){brainTasks=next;taskStore.save(next)}
    val promptStore=remember{PromptLibraryStore(context)}
    var promptEntries by remember{mutableStateOf(promptStore.load())}
    var promptTitle by remember{mutableStateOf("")}
    var promptDraft by remember{mutableStateOf("")}
    var promptCategory by remember{mutableStateOf("Video")}
    var promptStatus by remember{mutableStateOf("Prompts and corrections stay on this device")}
    fun updatePromptEntries(next:List<PromptLibraryEntry>){promptEntries=next;promptStore.save(next)}
    val editProjectStore=remember{EditProjectStore(context)}
    var editProject by remember{mutableStateOf(editProjectStore.load()?:VideoEditProject())}
    val editUndoStack=remember{mutableStateListOf<VideoEditProject>()}
    var srtImportSegmentIndex by remember{mutableIntStateOf(-1)}
    var srtImportSegmentDurationMs by remember{mutableStateOf<Long?>(null)}
    var pendingSrtExportCaptions by remember{mutableStateOf<List<TimedCaption>?>(null)}
    var pendingSrtImport by remember{mutableStateOf<Triple<Int,Uri,List<TimedCaption>>?>(null)}
    var srtStatus by remember{mutableStateOf("SRT import/export stays local · selected clip times")}
    fun updateEditProject(next:VideoEditProject){
        if(next!=editProject){
            val history=VideoEditUndoHistory.record(editUndoStack.toList(),editProject,next)
            editUndoStack.clear();editUndoStack.addAll(history)
            editProject=next
        }
    }
    val importSrtLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri==null){srtStatus="SRT import cancelled."}else runCatching{
            val input=context.contentResolver.openInputStream(uri)?:error("Could not open selected SRT file.")
            val raw=input.use{com.kingston.jarvis.media.SubtitleSrtCodec.readUtf8Bounded(it)}
            val captions=com.kingston.jarvis.media.SubtitleSrtCodec.parse(raw)
            val selected=editProject.segments.getOrNull(srtImportSegmentIndex)?:error("Selected clip no longer exists.")
            srtImportSegmentDurationMs?.let{duration->require(captions.all{it.endMs<=duration}){"One or more subtitle cues exceed the selected clip duration."}}
            pendingSrtImport=Triple(srtImportSegmentIndex,selected.uri,captions)
            srtStatus="${captions.size} subtitle cue(s) parsed · waiting for your confirmation."
        }.onFailure{srtStatus="SRT import failed · ${it.message?:"invalid file"}"}
    }
    val exportSrtLauncher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-subrip")){uri->
        if(uri==null){pendingSrtExportCaptions=null;srtStatus="SRT export cancelled."}else runCatching{
            val captions=pendingSrtExportCaptions?:error("No subtitle export is pending.")
            val encoded=com.kingston.jarvis.media.SubtitleSrtCodec.encode(captions)
            context.contentResolver.openOutputStream(uri,"w")?.bufferedWriter(Charsets.UTF_8)?.use{it.write(encoded)}?:error("Could not write selected SRT file.")
            srtStatus="Exported ${captions.size} subtitle cue(s) to the selected file."
        }.onFailure{srtStatus="SRT export failed · ${it.message?:"file error"}"}
        pendingSrtExportCaptions=null
    }
    LaunchedEffect(editProject){editProjectStore.save(editProject)}
    LaunchedEffect(selectedVideoUris){
        if(selectedVideoUris.isNotEmpty()){
            val previous=editProject.segments.associateBy{it.uri}
            updateEditProject(editProject.copy(segments=selectedVideoUris.map{uri->previous[uri]?:VideoSegment(uri)}))
        }
    }
    LaunchedEffect(selectedOverlayVideoUris){
        if(selectedOverlayVideoUris.isNotEmpty()){
            val track=VideoTrack("Overlay Track ${editProject.videoTracks.size+2}",selectedOverlayVideoUris.map{VideoSegment(it)},offsetMs=0L,opacity=0.85f,scale=0.38f)
            updateEditProject(editProject.copy(videoTracks=editProject.videoTracks+track))
            onOverlayVideoConsumed()
        }
    }
    LaunchedEffect(selectedSfxUris){
        if(selectedSfxUris.isNotEmpty()){
            val existing=AudioTrackPlanner.effectiveTracks(editProject)
            val nextTrack=AudioTrack("SFX Track ${existing.size+1}",selectedSfxUris)
            val tracks=existing+nextTrack
            updateEditProject(editProject.copy(sfxUris=tracks.flatMap{it.clips}.distinct(),audioTracks=tracks))
        }
    }
    var liveTranscript by remember{mutableStateOf(loadLiveHistory(context))}
    var localScreenSummary by remember{mutableStateOf<String?>(null)}
    var lastCorrectionCandidate by remember{mutableStateOf("")}
    val permissionPrefs=remember{context.getSharedPreferences("jarvis_permission_prompts",android.content.Context.MODE_PRIVATE)}
    var micPermissionGranted by remember{mutableStateOf(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)}
    var micPermissionAsked by remember{mutableStateOf(permissionPrefs.getBoolean("microphone_asked",false))}
    var notificationPermissionGranted by remember{mutableStateOf(notificationsAllowed(context))}
    var notificationPermissionAsked by remember{mutableStateOf(permissionPrefs.getBoolean("notifications_asked",false))}
    var backgroundServiceStatus by remember{mutableStateOf(if(notificationPermissionGranted)"BACKGROUND LIVE: notification control available" else "BACKGROUND LIVE: notification permission not yet granted")}
    var accessibilityEnabled by remember{mutableStateOf(accessibilityServiceEnabled(context))}
    var writeSettingsGranted by remember{mutableStateOf(android.provider.Settings.System.canWrite(context))}
    var contactsPermissionGranted by remember{mutableStateOf(context.checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED)}
    var batteryOptimizationIgnored by remember{mutableStateOf(android.os.Build.VERSION.SDK_INT<23 || (context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager)?.isIgnoringBatteryOptimizations(context.packageName)==true)}
    var installPermissionGranted by remember{mutableStateOf(android.os.Build.VERSION.SDK_INT<26 || context.packageManager.canRequestPackageInstalls())}
    var showMicExplanation by remember{mutableStateOf(false)}
    var micStepStatus by remember{mutableStateOf(if(micPermissionGranted)"MIC: Permission granted · waiting for capture" else "MIC: Permission not granted")}
    var sttStepStatus by remember{mutableStateOf("STT: Gemini Live cloud input transcription")}
    var brainStepStatus by remember{mutableStateOf("CLOUD BRAIN: Waiting for transcript")}
    var voiceOutputStatus by remember{mutableStateOf("GEMINI LIVE: Voice output idle") }
    var audioOutputStatus by remember{mutableStateOf("AUDIO OUTPUT: Idle")}
    var neuronUsageSummary by remember{mutableStateOf("Daily budget not loaded")}
    var liveSessionActive by remember{mutableStateOf(LiveSessionRuntime.isActive)}
    var liveMicMuted by remember{mutableStateOf(false)}
    var liveStoppedByUser by remember{mutableStateOf(false)}
    var ownsLiveSession by remember{mutableStateOf(false)}
    val ownsLiveSessionState by rememberUpdatedState(ownsLiveSession)
    LaunchedEffect(Unit){
        android.util.Log.i("JarvisStartup","first_compose_render elapsed_since_activity_ms=${SystemClock.elapsedRealtime()-MainActivity.activityCreatedAtMs}")
        withContext(Dispatchers.IO){DeviceActionExecutor.preloadInstalledAppLabels(context)}
    }
    LaunchedEffect(liveSessionActive){
        if(liveSessionActive) withContext(Dispatchers.IO){DeviceActionExecutor.preloadInstalledAppLabels(context)}
    }
    LaunchedEffect(Unit){LiveSessionRuntime.activeState.collect{liveSessionActive=it}}
    LaunchedEffect(tab, authenticated, liveSessionActive, liveStoppedByUser) {
        if (authenticated && tab == "LIVE" && !liveSessionActive && !liveStoppedByUser) {
            // Warm the authenticated Gemini session while the Live screen is open,
            // before the user presses START and begins speaking.
            geminiLive.prepare()
        } else if (tab != "LIVE" && !liveSessionActive) {
            geminiLive.stopSession()
        }
    }
    var liveSessionId by remember{mutableIntStateOf(0)}
    val micCapture=remember{MicrophoneCapture()}
    val voiceSessionGate=remember{VoiceSessionGate()}
    var taskSource by remember{mutableStateOf("None")}
    var taskStatus by remember{mutableStateOf("No task submitted")}
    var taskPlan by remember{mutableStateOf(emptyList<String>())}
    var endpoint by remember{mutableStateOf(cloud.endpoint())}
    var email by remember{mutableStateOf("")}
    var name by remember{mutableStateOf("")}
    var password by remember{mutableStateOf("")}
    var invite by remember{mutableStateOf("")}
    var authBusy by remember{mutableStateOf(false)}
    var verifyBusy by remember{mutableStateOf(false)}
    var frameMs by remember{mutableFloatStateOf(0f)}
    var fps by remember{mutableIntStateOf(0)}
    var ttsFirstAudioMs by remember{mutableStateOf<Long?>(null)}
    var cloudRoundTripMs by remember{mutableStateOf<Long?>(null)}
    var cloudWorkerMs by remember{mutableStateOf<Long?>(null)}
    var liveStageTimings by remember{mutableStateOf("not measured")}
    var liveTurnStartedMs by remember{mutableLongStateOf(0L)}
    val liveReplyGeneration=remember{java.util.concurrent.atomic.AtomicLong(0L)}
    val lastCloudRequestMs=remember{java.util.concurrent.atomic.AtomicLong(0L)}
    var responseInFlight by remember{mutableStateOf(false)}
    var replyFailureNeedsSignIn by remember{mutableStateOf(false)}
    var testConnectionBusy by remember{mutableStateOf(false)}
    var testConnectionStatus by remember{mutableStateOf("Not tested")}
    var diagnosticsText by remember(context){LiveDiagnosticsLog.initialize(context);mutableStateOf(LiveDiagnosticsLog.snapshot())}
    val liveUtteranceJoiner=remember{com.kingston.jarvis.voice.LiveUtteranceJoiner()}
    val liveTurnDedupeGate=remember{com.kingston.jarvis.voice.LiveTurnDedupeGate()}
    val liveCommandDispatchGate=remember{com.kingston.jarvis.control.LiveCommandDispatchGate()}
    var localCommandLatencyMs by remember{mutableStateOf<Long?>(null)}
    val main=remember{Handler(Looper.getMainLooper())}
    fun runPublicResearch(rawQuery:String){
        val safeQuery=com.kingston.jarvis.search.SearchSafetyPolicy.safeTopic(rawQuery)
        if(safeQuery==null){searchItems=emptyList();searchSummary="Enter a safe research topic (2–80 characters).";tab="SEARCH";return}
        if(searchBusy)return
        researchQuery=safeQuery;searchBusy=true;searchSummary="Searching public open sources for: $safeQuery"
        chatScope.launch{
            val outcome=runCatching{withContext(Dispatchers.IO){com.kingston.jarvis.search.OpenSearchRepository().search(safeQuery)}}
            main.post{
                searchBusy=false
                outcome.onSuccess{items->
                    searchItems=items
                    if(!privateMode)searchStore.cacheLatest(items)
                    searchSummary=if(items.isEmpty())"No verified public-source results for '$safeQuery'. Try a narrower or different topic." else "${items.size} public-source results · review licences and source pages before reuse."
                }.onFailure{error->searchItems=emptyList();searchSummary="Research failed: ${error.message?:"public sources unavailable"}"}
                tab="SEARCH"
            }
        }
    }
    DisposableEffect(cloud,main) {
        cloud.setSessionExpiredListener {
            main.post {
                authenticated=false
                tab="LOGIN"
                cloudStatus="SESSION EXPIRED"
                reply="Cloud session expired. Sign in again; your local chat and files are still on this device."
                runCatching { geminiLive.stopSession() }
            }
        }
        onDispose { cloud.setSessionExpiredListener(null) }
    }
    fun checkForAppUpdates() {
        updateBusy=true
        updateStatus="Checking for JARVIS updates…"
        cloud.checkForUpdate(BuildConfig.VERSION_CODE){ok,message,url,hash->
            main.post {
                updateBusy=false
                updateStatus=message
                updateUrl=url
                updateHash=hash
                if(ok && url.isNotBlank() && hash.isNotBlank()) {
                    updateDownloadBusy=true
                    updateStatus="Update found. Downloading and verifying safely…"
                    appUpdateManager.downloadAndVerify(url,hash){file,detail->
                        main.post {
                            updateDownloadBusy=false
                            verifiedUpdateFile=file
                            updateStatus=detail
                        }
                    }
                }
            }
        }
    }
    fun checkForRemoteContentUpdates() {
        if(remoteContentBusy)return
        remoteContentBusy=true
        remoteContentStatus="Checking remote feature/data updates…"
        cloud.checkForRemoteContentUpdate(remoteContentManager.currentVersion()){ok,message,url,hash,version->
            main.post {
                if(!ok){remoteContentBusy=false;remoteContentStatus=message;return@post}
                if(url.isBlank()){remoteContentBusy=false;remoteContentStatus=message;return@post}
                remoteContentStatus="Downloading and verifying remote content v$version…"
                remoteContentManager.downloadVerifyAndApply(url,hash,version){applied,detail->
                    main.post { remoteContentBusy=false;remoteContentStatus=detail }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        val prefs=context.getSharedPreferences("jarvis_app_update_v1",android.content.Context.MODE_PRIVATE)
        val last=prefs.getLong("last_check_ms",0L)
        if(System.currentTimeMillis()-last >= 6L*60L*60L*1000L) {
            prefs.edit().putLong("last_check_ms",System.currentTimeMillis()).apply()
            checkForAppUpdates()
            checkForRemoteContentUpdates()
        }
    }
    val logVoiceEvent: (String,String)->Unit = remember(main) { { event, detail -> LiveDiagnosticsLog.record(event, detail); main.post { diagnosticsText = LiveDiagnosticsLog.snapshot() } } }
    fun showLiveReplyFailure(userText:String, reason:String) {
        val failure=com.kingston.jarvis.voice.LiveReplyFailurePolicy.fromError(reason)
        replyFailureNeedsSignIn=failure.requiresSignIn
        brainStepStatus="JARVIS: ${failure.message}"
        val items=liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}.toMutableList()
        val index=items.indexOfLast{it.first==userText}
        val line=userText to failure.message
        if(index>=0) items[index]=line else items.add(line)
        liveTranscript=items.takeLast(100)
        saveLiveHistory(context,liveTranscript)
        logVoiceEvent("reply_failure", "kind=${failure.kind} · recover=${failure.nextStage} · sign_in=${failure.requiresSignIn}")
    }
    val liveCommandScope=rememberCoroutineScope()
    val audioManager=remember{context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager}
    val ttsCaptureState=remember{java.util.concurrent.atomic.AtomicReference(com.kingston.jarvis.voice.TtsCaptureSnapshot())}
    fun logLiveAudioRoute(stage:String) {
        val route=if(Build.VERSION.SDK_INT>=31) audioManager.communicationDevice?.let { "${it.type}:${it.productName}" } ?: "none" else "legacy_sco=${audioManager.isBluetoothScoOn}; speaker=${audioManager.isSpeakerphoneOn}"
        val mediaVolume=audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val mediaMax=audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        logVoiceEvent("audio_route", "$stage mode=${audioManager.mode} route=$route media_volume=$mediaVolume/$mediaMax music_active=${audioManager.isMusicActive}")
    }
    fun requestLiveAudioRoute() {
        audioManager.mode=AudioManager.MODE_IN_COMMUNICATION
        if(Build.VERSION.SDK_INT>=31) {
            val bluetooth=audioManager.availableCommunicationDevices.firstOrNull { it.type==AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type==AudioDeviceInfo.TYPE_BLE_HEADSET }
            val speaker=audioManager.availableCommunicationDevices.firstOrNull { it.type==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            (bluetooth ?: speaker)?.let { audioManager.setCommunicationDevice(it) }
        } else {
            val bluetoothHeadsetConnected=audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type==AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            if(bluetoothHeadsetConnected && audioManager.isBluetoothScoAvailableOffCall) {
                @Suppress("DEPRECATION") audioManager.startBluetoothSco()
            } else {
                @Suppress("DEPRECATION") audioManager.isSpeakerphoneOn=true
            }
        }
        logLiveAudioRoute("Live microphone route selected")
    }
    fun releaseLiveAudioRoute() {
        if(Build.VERSION.SDK_INT>=31) audioManager.clearCommunicationDevice() else {
            @Suppress("DEPRECATION") audioManager.stopBluetoothSco()
            @Suppress("DEPRECATION") audioManager.isSpeakerphoneOn=false
        }
        audioManager.mode=AudioManager.MODE_NORMAL
        logLiveAudioRoute("Live route released")
    }
    var audioInterrupted by remember{mutableStateOf(false)}
    var activeSpeechText by remember{mutableStateOf<String?>(null)}
    var pendingYouTubeSongQuery by remember{mutableStateOf<String?>(null)}
    var interruptedStage by remember{mutableStateOf<VoiceStage?>(null)}
    var resumeAfterAudioFocus by remember{mutableStateOf<()->Unit>({})}
    val audioFocusRequest=remember(audioManager,main){
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener{change->main.post{
                when(change){
                    AudioManager.AUDIOFOCUS_LOSS,AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK->{
                        if(liveSessionActive){
                            audioInterrupted=true
                            interruptedStage=voiceSessionGate.currentStage()
                            if(interruptedStage==VoiceStage.SPEAKING)geminiLive.cancelTurn()
                            ttsCaptureState.set(com.kingston.jarvis.voice.TtsCaptureSnapshot())
                            logVoiceEvent("audio_focus", "focus_lost change=$change media_volume=${audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}")
                            logLiveAudioRoute("audio focus lost")
                            micStepStatus="MIC PAUSED · phone call or another audio interruption"
                        }
                    }
                    AudioManager.AUDIOFOCUS_GAIN->{
                        if(audioInterrupted && liveSessionActive){
                            audioInterrupted=false
                            logVoiceEvent("audio_focus", "focus_gained media_volume=${audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}")
                            micStepStatus="MIC RESUMING · audio focus restored"
                            resumeAfterAudioFocus()
                        }
                    }
                }
            }}
            .build()
    }
    DisposableEffect(micCapture,audioManager,audioFocusRequest,geminiLive){onDispose{
        cloud.cancelChatRequests()
        setupWizardActive=false
        if(LiveSessionRuntime.isActive && ownsLiveSessionState) LiveSessionRuntime.markActivityDisposed()
        else { geminiLive.close();audioManager.abandonAudioFocusRequest(audioFocusRequest);micCapture.shutdown() }
    }}
    val keyboard=LocalSoftwareKeyboardController.current
    val stopVoiceSession:()->Unit = {
        lastCorrectionCandidate=""
        localScreenSummary=null
        com.kingston.jarvis.control.WatchLearnStore.stop(context)
        com.kingston.jarvis.control.JarvisAccessibilityService.active?.stopWatchLearn()
        cloud.cancelDashboardRequests()
        searchBusy=false
        DeviceActionExecutor.cancelPendingActions()
        logVoiceEvent("state", "STOPPED")
        liveStoppedByUser=true
        voiceSessionGate.stop()
        liveSessionId += 1
        liveSessionActive=false
        liveMicMuted=false
        micCapture.setLiveMuted(false)
        micCapture.stopLiveSession()
        responseInFlight=false
        liveUtteranceJoiner.clear()
        liveTurnDedupeGate.clear()
        liveReplyGeneration.incrementAndGet()
        cloud.cancelVoiceRequests()
        cloud.cancelChatRequests()
        geminiLive.stopSession()
        pendingYouTubeSongQuery=null
        ttsCaptureState.set(com.kingston.jarvis.voice.TtsCaptureSnapshot())
        activeSpeechText=null
        com.kingston.jarvis.control.HologramOverlayService.clearPublishedVoiceAnswer()
        releaseLiveAudioRoute()
        audioInterrupted=false
        interruptedStage=null
        audioManager.abandonAudioFocusRequest(audioFocusRequest)
        LiveSessionRuntime.deactivate()
        LiveVoiceForegroundService.stop(context.applicationContext)
        ownsLiveSession=false
        orbView?.setVoiceAmplitude(0f)
        mode=0
        micStepStatus="MIC: Session stopped"
        sttStepStatus="STT: Stopped"
        brainStepStatus="CLOUD BRAIN: Stopped"
        voiceOutputStatus="GEMINI LIVE: Stopped"
        audioOutputStatus="AUDIO OUTPUT: Stopped"
        backgroundServiceStatus="BACKGROUND LIVE: stopped"
    }
    DisposableEffect(liveSessionActive) {
        val window = (context as? ComponentActivity)?.window
        if (liveSessionActive) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    DisposableEffect(context) {
        val owner = context as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            if(event==Lifecycle.Event.ON_STOP) localScreenSummary=null
            if(event==Lifecycle.Event.ON_RESUME){
                micPermissionGranted=context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
                notificationPermissionGranted=notificationsAllowed(context)
                if(liveSessionActive && !micPermissionGranted) { if(!LiveSessionRuntime.requestStop()) stopVoiceSession() }
                else if(liveSessionActive && !notificationPermissionGranted && LiveSessionRuntime.foregroundServiceActive) { if(!LiveSessionRuntime.requestStop()) stopVoiceSession() }
                else if(liveSessionActive && notificationPermissionGranted && !LiveSessionRuntime.foregroundServiceActive){runCatching{LiveVoiceForegroundService.start(context.applicationContext)}.onSuccess{LiveSessionRuntime.setForegroundServiceActive(true);backgroundServiceStatus="BACKGROUND LIVE: visible STOP notification active"}.onFailure{backgroundServiceStatus="BACKGROUND LIVE unavailable · session will stop when app is backgrounded"}}
                writeSettingsGranted=android.provider.Settings.System.canWrite(context)
                contactsPermissionGranted=context.checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED
                batteryOptimizationIgnored=android.os.Build.VERSION.SDK_INT<23 || (context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager)?.isIgnoringBatteryOptimizations(context.packageName)==true
                installPermissionGranted=android.os.Build.VERSION.SDK_INT<26 || context.packageManager.canRequestPackageInstalls()
                accessibilityEnabled=accessibilityServiceEnabled(context)
                if(setupWizardActive){
                    val steps=com.kingston.jarvis.control.VoiceSetupWizard.steps(context)
                    val current=steps.getOrNull(setupWizardStep)
                    if(current?.granted==true || current?.required==false){setupWizardStep++;speakSetupStep()}
                }
                val queued=com.kingston.jarvis.safety.BackgroundResourceGuard.consumePendingSpeech(context)
                if(!queued.isNullOrBlank())geminiLive.speak(queued,
                    {updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live speaking"}},
                    {updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live ready"}},
                    {reason->updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live error · $reason"}})
            }
            if (event == Lifecycle.Event.ON_STOP && liveSessionActive && !LiveSessionRuntime.foregroundServiceActive) { if(!LiveSessionRuntime.requestStop()) stopVoiceSession() }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    lateinit var startVoiceCapture: () -> Unit
    fun retryListening(sessionId: Int, delayMs: Long = 900L) {
        if (MainActivity.isDirectAsrInjectionEnabled()) {
            voiceSessionGate.transition(sessionId, VoiceStage.LISTENING)
            logVoiceEvent("state", "LISTENING · CI direct ASR text injection")
            mode=1
            micStepStatus="MIC: CI direct ASR text injection · no microphone audio"
            sttStepStatus="STT: Waiting for injected transcript"
            return
        }
        if (micCapture.isLiveSessionRunning) {
            voiceSessionGate.transition(sessionId, VoiceStage.LISTENING)
            logVoiceEvent("state", "LISTENING")
            mode=1
            micStepStatus="MIC: Listening · persistent Live session"
            return
        }
        voiceSessionGate.transition(sessionId, VoiceStage.RECOVERING)
        logVoiceEvent("state", "RECOVERING")
        if(audioInterrupted)interruptedStage=VoiceStage.RECOVERING
        main.postDelayed({ if (liveSessionActive && liveSessionId == sessionId && voiceSessionGate.isActive(sessionId) && !audioInterrupted) startVoiceCapture() }, delayMs)
    }
    fun speakLive(sessionId:Int,speechText:String, replyEpoch:Long?=null, publishToHologram:Boolean=true){
        val cleanSpeech=speechText.trim()
        if(cleanSpeech.isBlank())return
        activeSpeechText=cleanSpeech
        if(publishToHologram && liveSessionActive && liveSessionId==sessionId && (replyEpoch==null || replyEpoch==liveReplyGeneration.get()))
            com.kingston.jarvis.control.HologramOverlayService.publishVoiceAnswer(cleanSpeech)
        if(audioInterrupted){voiceOutputStatus="GEMINI LIVE PAUSED · waiting for audio focus";return}
        val replyStartedAtMs=SystemClock.elapsedRealtime()
        var retryCount=0
        fun sendGeminiTurn(){
            if(!liveSessionActive || liveSessionId!=sessionId || (replyEpoch!=null && replyEpoch!=liveReplyGeneration.get()))return
            voiceSessionGate.transition(sessionId,VoiceStage.THINKING)
            voiceOutputStatus="GEMINI LIVE: Connecting · audio pending"
            audioOutputStatus="AUDIO OUTPUT: Waiting for Gemini Live PCM"
            logVoiceEvent("gemini_text_send","chars=${cleanSpeech.length} · retry=$retryCount")
            geminiLive.speak(cleanSpeech,onFirstAudio={latency->main.post{
                if(liveSessionActive && liveSessionId==sessionId && !audioInterrupted && (replyEpoch==null || replyEpoch==liveReplyGeneration.get())){
                    ttsCaptureState.set(com.kingston.jarvis.voice.TtsCaptureSnapshot(true,SystemClock.elapsedRealtime(),cleanSpeech))
                    logLiveAudioRoute("Gemini Live first PCM chunk")
                    voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                    logVoiceEvent("state","SPEAKING · Gemini PCM written")
                    ttsFirstAudioMs=latency
                    val total=if(liveTurnStartedMs>0L)SystemClock.elapsedRealtime()-liveTurnStartedMs else -1L
                    liveStageTimings=(liveStageTimings+" · Gemini first PCM ${latency}ms"+(if(total>=0L)" · total-to-audio ${total}ms" else "")).take(700)
                    voiceOutputStatus="GEMINI LIVE: Speaking · first PCM written"
                    audioOutputStatus="AUDIO OUTPUT: Gemini Live PCM playing"
                    mode=3
                }
            }},onComplete={main.post{
                if(liveSessionActive && liveSessionId==sessionId && !audioInterrupted && (replyEpoch==null || replyEpoch==liveReplyGeneration.get())){
                    ttsCaptureState.set(com.kingston.jarvis.voice.TtsCaptureSnapshot())
                    activeSpeechText=null
                    responseInFlight=false
                    liveUtteranceJoiner.finishReply()
                    logVoiceEvent("gemini_complete","elapsed_ms=${SystemClock.elapsedRealtime()-replyStartedAtMs}")
                    voiceOutputStatus="GEMINI LIVE: Reply complete"
                    audioOutputStatus="AUDIO OUTPUT: Complete"
                    mode=0
                    retryListening(sessionId,350L)
                }
            }},onFallback={reason->main.post{
                if(liveSessionActive && liveSessionId==sessionId && (replyEpoch==null || replyEpoch==liveReplyGeneration.get())){
                    if(reason.equals("superseded",true)) return@post
                    ttsCaptureState.set(com.kingston.jarvis.voice.TtsCaptureSnapshot())
                    retryCount++
                    val retryDelay=(700L shl (retryCount-1).coerceAtMost(4)).coerceAtMost(11_200L)
                    logVoiceEvent("gemini_error","reason=$reason · auto_retry=$retryCount · delay_ms=$retryDelay")
                    voiceOutputStatus="GEMINI LIVE ERROR: $reason · auto-retry #$retryCount"
                    audioOutputStatus="AUDIO OUTPUT: Reconnecting in ${retryDelay}ms · Live retained"
                    mode=2
                    main.postDelayed({sendGeminiTurn()},retryDelay)
                }
            }})
        }
        sendGeminiTurn()
    }
    resumeAfterAudioFocus={
        if(liveSessionActive){
            val sessionId=liveSessionId
            val pending=activeSpeechText
            val previous=interruptedStage
            interruptedStage=null
            when(previous){
                VoiceStage.THINKING->{if(!pending.isNullOrBlank())speakLive(sessionId,pending)} // let the in-flight cloud request finish
                VoiceStage.SPEAKING->{if(!pending.isNullOrBlank())speakLive(sessionId,pending) else retryListening(sessionId,350L)}
                VoiceStage.LISTENING,VoiceStage.RECOVERING,null->retryListening(sessionId,350L)
                VoiceStage.STOPPED->Unit
            }
        }
    }
    val submitTranscript:(Int,TranscriptCapture,String)->Unit = submit@{ sessionId, capture, detail ->
        val transcript=SpeechCommandNormalizer.correctAsrTranscript(capture.text)
        if (BuildConfig.DEBUG) android.util.Log.i("JarvisAsrTrace", "final_normalized=${transcript.take(240)} source_chars=${capture.text.length}")
        val previousJarvisReply=liveTranscript.lastOrNull{it.second!="Listening…" && it.second!="thinking…" && it.second!="Thinking…"}?.second.orEmpty()
        val correctedCapture=capture.copy(text=transcript)
        val speechEndAtMs=capture.speechEndAtMs.takeIf{it>0L} ?: (SystemClock.elapsedRealtime()-capture.finalizationMs).coerceAtLeast(0L)
        val turnTiming=com.kingston.jarvis.voice.LiveTurnTiming().apply{
            markSpeechEnd(speechEndAtMs)
            markTranscript(SystemClock.elapsedRealtime())
        }
        if (BuildConfig.DEBUG) android.util.Log.i("JarvisPhoneLatency", "mic_end_to_transcript_ms=${turnTiming.snapshot().micEndToTranscriptMs ?: "n/a"} transcript_chars=${transcript.length} capture_ms=${capture.captureMs} finalization_ms=${capture.finalizationMs}")
        if(!liveTurnDedupeGate.accept(transcript,speechEndAtMs)){
            logVoiceEvent("duplicate_turn_dropped", "same finalized capture · chars=${transcript.length} · speech_end_ms=$speechEndAtMs")
            return@submit
        }
        val normalizedLearn=com.kingston.jarvis.control.SpeechCommandNormalizer.normalizeCommand(transcript).lowercase().trim()
        val isPurila=normalizedLearn in setOf("purila","puriyala","puriyalai","puriyavillai","enakku purila","enakku puriyala","புரியல","புரியவில்லை","எனக்கு புரியல","எனக்கு புரியவில்லை")
        val brainPrompt=if(isPurila) "The user did not understand the previous answer. Re-explain it from the beginning in very simple everyday Tamil/Tanglish, in 2-4 short sentences. Keep English words and app names in Latin script. Do not use the phrase ஆம் புரிந்து விட்டது or merely claim understanding. Previous answer: ${previousJarvisReply.ifBlank{"No previous answer is available; ask what part needs a simple explanation."}}" else transcript
        val learnStore=com.kingston.jarvis.control.WatchLearnStore
        val learnCommand=when {
            normalizedLearn in setOf("learn mode on","learn mode start","learn on","கற்றல் முறை ஆன்","learn mode aarambi")->"start"
            normalizedLearn in setOf("learn mode off","learn mode stop","learn off","கற்றல் முறை ஆஃப்")->"stop"
            normalizedLearn in setOf("approve learn notes","approve step notes","notes approve","கற்றதை ஒப்புதல் கொடு")->"approve"
            normalizedLearn in setOf("backup edu","backup create","create backup","பேக்கப் எடு")->"backup_create"
            normalizedLearn in setOf("backup restore pannu","restore backup","backup restore","பேக்கப் ரீஸ்டோர் பண்ணு")->"backup_restore"
            normalizedLearn in setOf("backup undo","undo restore","restore undo")->"backup_undo"
            normalizedLearn in setOf("aama","ஆம்","yes","confirm","சரி") && pendingRestoreJson!=null->"restore_confirm"
            normalizedLearn in setOf("illa","இல்லை","no","cancel") && pendingRestoreJson!=null->"restore_cancel"
            normalizedLearn in setOf("reels idea kudu","reel idea kudu","give reels ideas","reels ideas")->"idea"
            normalizedLearn in setOf("hook kudu","give hook","reel hook kudu")->"hook"
            normalizedLearn in setOf("caption kudu","give caption","reel caption kudu")->"caption"
            normalizedLearn in setOf("title kudu","give title","reel title kudu")->"title"
            normalizedLearn in setOf("jarvis nillu","nillu","நில்லு","நிறுத்து","ஜார்விஸ் நில்லு")->"stop_all"
            else->null
        }
        if(learnCommand!=null){
            if(learnCommand=="stop_all"){
                pendingRestoreJson=null;showRestoreConfirm=false
                if(learnStore.isActive(context)){learnStore.stop(context);com.kingston.jarvis.control.JarvisAccessibilityService.active?.stopWatchLearn()}
                // Continue through the existing global emergency-stop route below.
            }else{
                val message=when(learnCommand){
                    "start"->learnStore.start(context,privateMode)
                    "stop"->{val msg=learnStore.stop(context);msg}
                    "approve"->learnStore.approve(context)
                    "backup_create"->{if(privateMode)"Private Mode active; backup edukka mudiyadhu." else {createLocalBackup.launch("JARVIS-backup-v1.json");"Backup file picker open pannitten. Kingston save location choose pannunga; upload automatic-ah panna maatten."}}
                    "backup_restore"->{if(privateMode)"Private Mode active; restore panna mudiyadhu." else {openLocalBackup.launch(arrayOf("application/json","text/json"));"JARVIS backup file select pannunga. Restore-ku munnaadi confirmation kekkuren."}}
                    "restore_confirm"->{val raw=pendingRestoreJson;pendingRestoreJson=null;showRestoreConfirm=false;if(raw==null)"Restore file pending illa." else runCatching{com.kingston.jarvis.control.LocalBackupStore.restore(context,raw)}.getOrElse{it.message?:"Restore fail aachu"}}
                    "restore_cancel"->{pendingRestoreJson=null;showRestoreConfirm=false;"Restore cancel pannitten; current data change aagala."}
                    "backup_undo"->runCatching{com.kingston.jarvis.control.LocalBackupStore.undoRestore(context)}.getOrElse{it.message?:"Safety restore fail aachu"}
                    "discard"->learnStore.requestDiscard(context)
                    "discard_confirm"->learnStore.confirmDiscard(context)
                    "discard_cancel"->learnStore.cancelDiscard(context)
                    else->com.kingston.jarvis.brain.ReelsBrain.ideas(context,learnCommand).message
                }
                if(learnCommand in setOf("idea","hook","caption","title")){
                    val reels=com.kingston.jarvis.brain.ReelsBrain.ideas(context,learnCommand)
                    val items=if(reels.evidenceCount<2) emptyList() else listOf(reels.message)
                    val card=com.kingston.jarvis.control.DashboardCard(java.util.UUID.randomUUID().toString(),"JARVIS REELS",java.text.SimpleDateFormat("HH:mm",java.util.Locale.ROOT).format(java.util.Date()),if(reels.evidenceCount<2)"Data pothaadhu" else "Local approved learning only · no cloud call",emptyList(),"",items.ifEmpty{listOf("Data pothaadhu")},reels.message, emptyList())
                    dashboardCards=(dashboardCards+card).takeLast(12);dashboardReturnTab=tab;tab="DASHBOARD"
                }
                val replyEpoch=liveReplyGeneration.incrementAndGet()
                voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to message)).takeLast(100)
                if(!privateMode)saveLiveHistory(context,liveTranscript)
                modelLabel=if(learnCommand in setOf("idea","hook","caption","title"))"REELS BRAIN · local evidence" else "WATCH & LEARN · local only"
                brainStepStatus="No video/frame/audio saved; sanitized step notes only"
                mode=3;speakLive(sessionId,message,replyEpoch)
                return@submit
            }
        }
        val detectedSearchIntent=SearchVoiceIntent.parse(transcript)
        if(!privateMode && detectedSearchIntent==null && SearchSafetyPolicy.safeTopic(transcript)!=null){
            val learnedCommand=com.kingston.jarvis.control.DeviceCommandParser.parse(transcript)
            val commandRecognized=learnedCommand!=null && learnedCommand.none{it.type==com.kingston.jarvis.control.DeviceCommandType.CLARIFY}
            com.kingston.jarvis.control.VoiceLearningStore.recordUtterance(context, transcript, commandRecognized)
        }
        val audioSeconds=capture.audioSeconds
        if(liveSessionActive && liveSessionId==sessionId) {
            liveUtteranceJoiner.beginReply(correctedCapture)
            responseInFlight=true
            val replyEpoch=liveReplyGeneration.incrementAndGet()
            liveStageTimings="STT first partial ${capture.firstPartialMs}ms · capture ${capture.captureMs}ms · finalization ${capture.finalizationMs}ms"
            voiceSessionGate.transition(sessionId, VoiceStage.THINKING)
            logVoiceEvent("state", "THINKING")
            logVoiceEvent("finalise", "chars=${transcript.length} ms=${capture.finalizationMs}")
            sttStepStatus="STT OK: $detail"
            val base=if(liveTranscript.lastOrNull()?.second=="Listening…")liveTranscript.dropLast(1) else liveTranscript
            liveTranscript=base+(transcript to "thinking…")
            mode=2
            val correction=com.kingston.jarvis.control.VoiceCorrectionIntent.parse(transcript)
            if(correction!=null){
                val previous=lastCorrectionCandidate
                val safeCorrection=!privateMode && previous.isNotBlank() &&
                    !com.kingston.jarvis.security.SafetyPolicy.isFinancialIntent(previous) &&
                    !com.kingston.jarvis.security.SafetyPolicy.isRestrictedIntent(previous) &&
                    !com.kingston.jarvis.security.SafetyPolicy.isFinancialIntent(correction) &&
                    !com.kingston.jarvis.security.SafetyPolicy.isRestrictedIntent(correction)
                val saved=safeCorrection && com.kingston.jarvis.control.TamilCorrectionMemory.save(previous,correction)
                if(saved)com.kingston.jarvis.control.VoiceLearningStore.recordCorrection(context)
                lastCorrectionCandidate=""
                val message=if(saved)"Seri, neenga correct panna phrase local-la save panniten." else if(privateMode)"Private Mode active; correction save pannala." else "Previous phrase identify panna mudiyala; correction save pannala."
                voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                liveTranscript=liveTranscript.dropLast(1)+(transcript to message)
                if(!privateMode)saveLiveHistory(context,liveTranscript)
                mode=3;speakLive(sessionId,message,replyEpoch)
                return@submit
            } else if(!privateMode && detectedSearchIntent==null && SearchSafetyPolicy.safeTopic(transcript)!=null){
                val parsedForLearning=com.kingston.jarvis.control.DeviceCommandParser.parse(transcript)
                val commandLike=parsedForLearning?.any{it.type!=com.kingston.jarvis.control.DeviceCommandType.CLARIFY}==true ||
                    com.kingston.jarvis.control.TamilPhoneticCorrection.isCommandMode(transcript) ||
                    com.kingston.jarvis.control.DashboardVoiceIntent.parse(transcript)!=null
                lastCorrectionCandidate=transcript.takeIf{commandLike}.orEmpty()
            } else {
                lastCorrectionCandidate=""
            }
            val pendingSong = pendingYouTubeSongQuery
            val confirmation = transcript.trim().lowercase()
            if(pendingEditExport && confirmation in setOf("confirm export","export now","start export","export it")){
                pendingEditExport=false
                val confirmedProject=editProject
                onExportProject(confirmedProject){result->main.post{localEditSummary=if(result.isSuccess)"Export complete · local render verified by the editor." else "Export failed · ${result.exceptionOrNull()?.message?:"unknown error"}"}}
                voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to "OK")).takeLast(100)
                saveLiveHistory(context,liveTranscript)
                speakLive(sessionId,"OK",replyEpoch)
                return@submit
            }
            if(pendingEditExport && confirmation in setOf("cancel export","cancel the export","வேண்டாம்","ரத்து செய்")){
                pendingEditExport=false
                localEditSummary += " · Export cancelled; edit plan remains in Chat."
                voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to "OK")).takeLast(100)
                saveLiveHistory(context,liveTranscript)
                speakLive(sessionId,"OK",replyEpoch)
                return@submit
            }
            if(pendingSong!=null && confirmation in setOf("yes","yeah","yep","ஆம்","ஆமாம்","சரி","ok","okay")){
                pendingYouTubeSongQuery=null
                val confirmationStarted=SystemClock.elapsedRealtime()
                liveCommandScope.launch {
                    val action=DeviceActionExecutor.execute(context,"search video for $pendingSong")
                    val message=action?.message?:"Could not start the YouTube search."
                    main.post{
                        if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                            localCommandLatencyMs=SystemClock.elapsedRealtime()-confirmationStarted
                            voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                            liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to message)).takeLast(100)
                            saveLiveHistory(context,liveTranscript)
                            modelLabel="YOUTUBE SEARCH · confirmation received"
                            speakLive(sessionId,message,replyEpoch)
                        }
                    }
                }
                return@submit
            }
            if(pendingSong!=null && confirmation in setOf("no","nope","வேண்டாம்","இல்லை","cancel","cancel it")){
                pendingYouTubeSongQuery=null
                val message="சரி, YouTube search cancel செய்தேன்."
                voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to message)).takeLast(100)
                saveLiveHistory(context,liveTranscript)
                modelLabel="YOUTUBE SEARCH · cancelled by user"
                speakLive(sessionId,message,replyEpoch)
                return@submit
            }
            if(pendingSong!=null) pendingYouTubeSongQuery=null
            val localStarted=SystemClock.elapsedRealtime()
            val dashboardRequest=com.kingston.jarvis.control.DeviceCommandParser.parse(transcript)?.singleOrNull()
                ?.takeIf{it.type==com.kingston.jarvis.control.DeviceCommandType.SHOW_APP_DASHBOARD}
            if(dashboardRequest!=null){
                liveCommandScope.launch{
                    val appName=dashboardRequest.value.ifBlank { "current_app" }
                    val message=runCatching{presentCachedDashboardCard(appName)}.getOrElse{"Dashboard cache read panna mudiyala."}
                    main.post{
                        if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                            localCommandLatencyMs=SystemClock.elapsedRealtime()-localStarted
                            voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                            brainStepStatus="ON-DEVICE DASHBOARD · safe navigation allowlist · no cloud AI"
                            liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to message)).takeLast(100)
                            if(!privateMode)saveLiveHistory(context,liveTranscript)
                            modelLabel="LOCAL DASHBOARD CACHE · no Neurons used"
                            mode=3
                            speakLive(sessionId,message.take(420),replyEpoch)
                        }
                    }
                }
                return@submit
            }
            val screenUnderstandingRequest=com.kingston.jarvis.control.DeviceCommandParser.parse(transcript)?.singleOrNull()
                ?.takeIf{it.type==com.kingston.jarvis.control.DeviceCommandType.READ_SCREEN}
            if(screenUnderstandingRequest!=null){
                liveCommandScope.launch{
                    val action=try { com.kingston.jarvis.control.DeviceActionExecutor.execute(context,transcript) } catch (_:Exception) { null }
                    val message=action?.message?:"Screen summary unavailable. Check Accessibility and try again on a safe screen."
                    main.post{
                        if(liveSessionActive && liveSessionId==sessionId && (replyEpoch==null || replyEpoch==liveReplyGeneration.get())){
                            com.kingston.jarvis.control.HologramOverlayService.publishVoiceAnswer(message)
                            localCommandLatencyMs=SystemClock.elapsedRealtime()-localStarted
                            voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                            brainStepStatus="SCREEN UNDERSTANDING · local Accessibility tree · no screenshot/cloud upload"
                            localScreenSummary=message
                            liveTranscript=liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}
                            modelLabel="LOCAL SCREEN SUMMARY · current session only · not saved"
                            mode=3
                            // Only a generic spoken acknowledgement is sent to Gemini Live;
                            // the screen-derived summary stays local in the HUD/app card.
                            speakLive(sessionId,"Screen summary ready. HUD running-na card-la; illaina JARVIS app-la paarkalaam.",replyEpoch,publishToHologram=false)
                        }
                    }
                }
                return@submit
            }
            val datasetIntent=DatasetVoiceIntent.parse(transcript)
        if(datasetIntent!=null){
            when(datasetIntent){
                DatasetVoiceIntent.Approve->{val count=searchStore.approvePending();if(count>0){searchStore.setDatasetStatus("queued");ApprovedDatasetScheduler.start(context)};val msg=if(count>0)"${count} approved source(s). Open-license text download queue start panniten." else "Approval queue-la pending source illa.";voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg,replyEpoch)}
                DatasetVoiceIntent.Reject->{val ok=searchStore.rejectLatestPending();val msg=if(ok)"Latest pending dataset reject panniten. Download panna maatten." else "Reject panna pending dataset illa.";voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg,replyEpoch)}
                DatasetVoiceIntent.Summary->{val msg=searchStore.datasetSummary();voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg,replyEpoch)}
                DatasetVoiceIntent.Stop->{ApprovedDatasetScheduler.stop(context);searchStore.setDatasetStatus("stopped");voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,"Dataset download/filter stop panniten.",replyEpoch)}
            }
            return@submit
        }
        val searchIntent=detectedSearchIntent?.takeUnless{it==SearchVoiceIntent.More && tab!="SEARCH"}
            if(searchIntent!=null){
                when(searchIntent){
                    is SearchVoiceIntent.LiveSearch->{
                        if(privateMode || SearchSafetyPolicy.safeTopic(searchIntent.topic)==null || com.kingston.jarvis.security.SafetyPolicy.isFinancialIntent(searchIntent.topic) || com.kingston.jarvis.security.SafetyPolicy.isRestrictedIntent(searchIntent.topic)){
                            liveTranscript=liveTranscript.dropLast(1)+("Sensitive search blocked" to "Not searched or stored")
                            val message="Indha topic privacy/safety policy-la block pannirukken. Search/log pannala.";voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,message,replyEpoch);return@submit
                        }
                        searchBusy=true;searchSummary="Public open-source sources-la thedittu irukken…"
                        liveCommandScope.launch {
                            val found=runCatching{withContext(Dispatchers.IO){OpenSearchRepository().search(searchIntent.topic)}}.getOrDefault(emptyList())
                            searchStore.cacheLatest(found)
                            val prompt=found.take(10).joinToString("\n"){ "${it.provider}: ${it.title}. ${it.description.take(260)}. URL: ${it.url}. License: ${it.license}" }
                            if(found.isEmpty()){
                                main.post{searchBusy=false;searchItems=emptyList();searchSummary="ippo mudiyala";if(liveSessionActive&&liveSessionId==sessionId&&replyEpoch==liveReplyGeneration.get()){voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,"ippo mudiyala",replyEpoch)}}
                            }else cloud.summarizeOpenSearch("Topic: ${searchIntent.topic}\nSources:\n$prompt"){ok,summary,kind->main.post{
                                searchBusy=false;searchItems=found;searchSummary=if(ok)summary else "ippo mudiyala · $kind";tab="SEARCH"
                                if(liveSessionActive&&liveSessionId==sessionId&&replyEpoch==liveReplyGeneration.get()){
                                    voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3
                                    val spoken=if(ok)summary else "ippo mudiyala. Source links SEARCH card-la irukku."
                                    speakLive(sessionId,spoken.take(650),replyEpoch)
                                }
                            }}
                        }
                        return@submit
                    }
                    SearchVoiceIntent.NightOn->{
                        if(privateMode){val msg="Private Mode active; night search start pannala.";voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg,replyEpoch);return@submit}
                        searchStore.setEnabled(true);NightSearchScheduler.enable(context)
                        val msg="Night Search ON. Charging, unmetered Wi-Fi, screen off irukkumbodhu mattum metadata collect aagum. Approval illama brain-ku pogadhu."
                        voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg,replyEpoch);return@submit
                    }
                    SearchVoiceIntent.NightOff->{searchStore.setEnabled(false);NightSearchScheduler.disable(context);val msg="Night Search OFF. Background collection cancel panniten.";voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg,replyEpoch);return@submit}
                    SearchVoiceIntent.Topics->{val msg="Search topics: "+searchStore.topics().joinToString(", ");voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg.take(500),replyEpoch);return@submit}
                    is SearchVoiceIntent.AddTopic->{val next=(searchStore.topics()+searchIntent.topic).distinct().take(20);searchStore.setTopics(next);val msg=if(searchStore.topics().contains(searchIntent.topic))"Topic add panniten: ${searchIntent.topic}" else "Topic safe list-la add aagala.";voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg,replyEpoch);return@submit}
                    is SearchVoiceIntent.RemoveTopic->{val next=searchStore.topics().filterNot{it.equals(searchIntent.topic,true)};searchStore.setTopics(next);val msg="Topic list update panniten.";voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg,replyEpoch);return@submit}
                    SearchVoiceIntent.Approve->{val count=searchStore.approvePending();val msg=if(count>0)"${count} item(s) approval mark panniten. Brain/training-ku promote pannala." else "Approval queue empty.";voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg,replyEpoch);return@submit}
                    SearchVoiceIntent.MorningSummary->{
                        val pending=searchStore.pendingItems(12)
                        if(pending.isEmpty()){val msg=searchStore.summary();voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg,replyEpoch)}
                        else {
                            val prompt=pending.joinToString("\n"){ "${it.provider}: ${it.title}. ${it.description.take(220)}. URL: ${it.url}. License: ${it.license}. Topic: ${it.topic}" }
                            cloud.summarizeOpenSearch("Morning review of staged public metadata. Do not approve anything. Summarize in 3-4 short sentences and state that voice approval is still required.\n$prompt"){ok,summary,kind->main.post{
                                if(liveSessionActive&&liveSessionId==sessionId&&replyEpoch==liveReplyGeneration.get()){
                                    val msg=if(ok)summary+" Voice-la ‘approve search’ sonna mattum approval mark aagum." else "ippo mudiyala. ${pending.size} item(s) approval queue-la irukku."
                                    voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg.take(650),replyEpoch)
                                }
                            }}
                        }
                        return@submit
                    }
                    SearchVoiceIntent.More->{val msg=searchStore.latest().take(8).joinToString(". "){ "${it.provider}: ${it.title}. ${it.description.take(180)}. ${it.url}" }.ifBlank{"Search results cache-la illa."};voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,msg.take(650),replyEpoch);return@submit}
                    SearchVoiceIntent.EmergencyStop->{searchStore.setEnabled(false);NightSearchScheduler.disable(context);ApprovedDatasetScheduler.stop(context);cloud.cancelDashboardRequests();stopVoiceSession();return@submit}
                }
            }
            val dashboardIntent=com.kingston.jarvis.control.DashboardVoiceIntent.parse(transcript)
            if(dashboardIntent!=null){
                if(dashboardIntent==com.kingston.jarvis.control.DashboardVoiceIntent.OPEN_HOLOGRAM){
                    val opened=runCatching{
                        context.startActivity(Intent(context,com.kingston.jarvis.ui.HologramDashboardActivity::class.java))
                        true
                    }.getOrDefault(false)
                    LiveDiagnosticsLog.record("hologram_voice_open",if(opened)"result=opened" else "result=failed")
                    if(!opened){
                        voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3
                        speakLive(sessionId,"Hologram dashboard open aagala. App status check pannunga.",replyEpoch)
                    }
                    return@submit
                }
                if(dashboardIntent==com.kingston.jarvis.control.DashboardVoiceIntent.STOP){
                    cloud.cancelDashboardRequests()
                    stopVoiceSession()
                    return@submit
                }
                val activeCard=dashboardCards.lastOrNull()
                val appName=activeCard?.appName ?: "current_app"
                val cached=com.kingston.jarvis.control.DashboardSnapshotCache.load(context,appName)
                val currentCard=activeCard ?: cached?.let{com.kingston.jarvis.control.DashboardCardFactory.fromSnapshot(context,appName,it.first)}
                if(currentCard!=null && dashboardCards.isEmpty()){
                    dashboardCards=listOf(currentCard)
                    dashboardReturnTab=tab
                    tab="DASHBOARD"
                }
                when(dashboardIntent){
                    com.kingston.jarvis.control.DashboardVoiceIntent.TIPS -> {
                        val metricMap=currentCard?.metrics?.associate{it.key to it.value}.orEmpty()
                        val views=metricMap["views"]
                        val interactions=listOfNotNull(metricMap["likes"],metricMap["comments"],metricMap["shares"]).isNotEmpty()
                        if(privateMode || currentCard==null || views==null || !interactions){
                            val message=if(privateMode)"Private Mode active; cache/cloud tips skip panniten." else "Data pothaadhu; visible views + likes/comments/shares cache-la venum."
                            voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,message,replyEpoch);return@submit
                        }
                        val prompt="Use only these verified dashboard metrics for ${currentCard.appName}: "+currentCard.metrics.joinToString("; "){it.label+"="+it.value+it.trend?.let{" ("+it+")"}.orEmpty()}+". Give exactly four lines: TIP1: ..., TIP2: ..., TIP3: ..., IDEA: .... Natural Tamil/Thanglish. Only practical advice supported by these metrics; do not invent facts, rates, benchmarks, audience details or numeric claims. If evidence is insufficient, return only DATA_INSUFFICIENT. No posting, replying, liking or account actions."
                        cloud.askDashboardAdvice(prompt){ok,answer,kind->main.post{
                            if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                                val adviceLines=answer.lines().map{it.trim()}.filter{it.isNotBlank()}
                                val structured=adviceLines.filter{it.startsWith("TIP1:",true)||it.startsWith("TIP2:",true)||it.startsWith("TIP3:",true)||it.startsWith("IDEA:",true)}.map{it.substringAfter(':').trim()}
                                val validAdvice=ok && !answer.contains("DATA_INSUFFICIENT",true) && structured.size==4
                                val card=currentCard.copy(tips=if(validAdvice)structured else listOf(if(ok)"data pothaadhu / advice format verify aagala" else "tips ippo kedaikala"))
                                dashboardCards=(dashboardCards.filterNot{it.appName==card.appName}+card).takeLast(12)
                                if(tab!="DASHBOARD")dashboardReturnTab=tab
                                tab="DASHBOARD";modelLabel=if(ok)"DASHBOARD TIPS · open model" else "DASHBOARD TIPS · unavailable ($kind)"
                                val spoken=if(validAdvice)structured.joinToString(". ").take(420) else if(ok)"Data pothaadhu; verified tips generate panna mudiyala." else "tips ippo kedaikala"
                                voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,spoken,replyEpoch)
                            }
                        }}
                        return@submit
                    }
                    com.kingston.jarvis.control.DashboardVoiceIntent.COMMENTS -> {
                        val message="Comments cache-la visible text illa. Names/private text save pannala; comment themes and content ideas kudukka mudiyala."
                        if(currentCard!=null){val updated=currentCard.copy(commentsSummary="Cache-la verified comment text illa; analysis panna mudiyala.");dashboardCards=(dashboardCards.filterNot{it.appName==updated.appName}+updated).takeLast(12);tab="DASHBOARD"}
                        voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,message,replyEpoch);return@submit
                    }
                    com.kingston.jarvis.control.DashboardVoiceIntent.MORE -> {
                        val message=currentCard?.let{(listOf(it.summary)+it.insights+it.tips).filter{v->v.isNotBlank()}.take(8).joinToString(". ").take(650)} ?: "Dashboard cache-la data pothaadhu."
                        voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,message,replyEpoch);return@submit
                    }
                    com.kingston.jarvis.control.DashboardVoiceIntent.REFRESH -> {
                        val message="Background-la app data refresh panna verified provider/API code illa. App-a open pannala; cache unchanged."
                        voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,message,replyEpoch);return@submit
                    }
                    else -> Unit
                }
            }
            if(com.kingston.jarvis.media.CapCutVoiceWorkflow.isRequest(transcript)){
                val selectedCapCutUris=chatAttachments.toList()
                liveCommandScope.launch{
                    val prepared=runCatching{
                        withContext(Dispatchers.IO){com.kingston.jarvis.media.CapCutVoiceWorkflow.prepare(context,transcript,selectedCapCutUris)}
                    }
                    main.post{
                        if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                            val launch=context.packageManager.getLaunchIntentForPackage(com.kingston.jarvis.media.CapCutScreenMapper.CAPCUT_PACKAGE)
                            val capCutOpened=launch?.let{runCatching{context.startActivity(it);true}.getOrDefault(false)}==true
                            val message=prepared.fold(
                                onSuccess={"CapCut Brain plan ready · $it"},
                                onFailure={"${it.message?:"Reference video kidaikkala; video attach pannunga or Workspace-la add pannunga."} No edit was applied."}
                            ) + if(capCutOpened) " CapCut opened; plan-ai review pannunga. Automatic edit/export start pannala." else " CapCut app open aagala; install/status check thevai."
                            localCommandLatencyMs=SystemClock.elapsedRealtime()-localStarted
                            brainStepStatus=if(prepared.isSuccess)"CAPCUT BRAIN: reference analyzed · plan prepared · manual review required" else "CAPCUT BRAIN: waiting for a reference video"
                            liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to message)).takeLast(100)
                            saveLiveHistory(context,liveTranscript)
                            modelLabel="CAPCUT BRAIN · verified plan handoff"
                            voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3;speakLive(sessionId,message,replyEpoch)
                        }
                    }
                }
                return@submit
            }
            if(VideoEditChatIntent.isRequest(transcript)){
                val baseEditProject = editProject
                val selectedVoiceEditUris = chatAttachments.toList()
                liveCommandScope.launch{
                    val prepared=runCatching{
                        withContext(Dispatchers.IO){com.kingston.jarvis.media.NativeVideoEditWorkflow.prepare(context,transcript,baseEditProject,selectedVoiceEditUris)}
                    }
                    val message=prepared.fold(
                        onSuccess={"JARVIS native timeline ready · ${it.project.segments.size} segments · ${it.needsPart2.size} review notes. Export has not started; open EDIT to preview and confirm export."},
                        onFailure={it.message?:"Could not prepare the native JARVIS edit timeline."}
                    )
                    main.post{
                        if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                            prepared.getOrNull()?.let { result ->
                                updateEditProject(result.project)
                                pendingEditExport=result.project.segments.isNotEmpty()
                                localEditSummary=message+if(result.needsPart2.isEmpty())"" else "\nReview: "+result.needsPart2.joinToString("; ")
                            }
                            localCommandLatencyMs=SystemClock.elapsedRealtime()-localStarted
                            voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                            brainStepStatus="JARVIS EDITOR: native timeline prepared locally · export requires confirmation"
                            liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to message)).takeLast(100)
                            saveLiveHistory(context,liveTranscript)
                            modelLabel="JARVIS NATIVE EDIT BRAIN · local"
                            mode=3
                            speakLive(sessionId,message,replyEpoch)
                        }
                    }
                }
                return@submit
            }
            val setupText=transcript.lowercase(java.util.Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]")," ").trim()
            if(setupText.contains("setup thirumba kaattu") || setupText.contains("setup again") || setupText.contains("show setup")){
                startSetupWizard(true)
                voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3
                speakLive(sessionId,"Setup wizard thirumba start panniten.",replyEpoch)
                return@submit
            }
            if(setupWizardActive && (setupText=="skip" || setupText.contains("setup skip") || setupText.contains("skip setup"))){
                setupWizardActive=false;setupPrefs.edit().putBoolean("skipped",true).apply()
                voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING);mode=3
                speakLive(sessionId,"Setup skip panniten. Eppodhu venumnaalum setup thirumba kaattu sollunga.",replyEpoch)
                return@submit
            }
            val referenceLibraryIntent=com.kingston.jarvis.media.ReferenceStyleLibrary.parse(transcript)
            if(referenceLibraryIntent!=null && (referenceLibraryIntent.action!="confirm_delete" || com.kingston.jarvis.media.ReferenceStyleLibrary.hasPendingDelete(context))){
                liveCommandScope.launch {
                    val result=runCatching{withContext(Dispatchers.IO){com.kingston.jarvis.media.ReferenceStyleLibrary.execute(context,referenceLibraryIntent,privateMode,selectedVideoUris)}}
                    main.post {
                        if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                            val message=result.fold(onSuccess={it.message},onFailure={"Reference library error: ${it.message?:"operation failed"}"})
                            voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                            liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to message)).takeLast(100)
                            if(!privateMode)saveLiveHistory(context,liveTranscript)
                            modelLabel="REFERENCE STYLE LIBRARY · local only";brainStepStatus="REFERENCE LIBRARY: on-device metadata and analysis; no cloud upload";mode=3
                            speakLive(sessionId,message,replyEpoch)
                        }
                    }
                }
                return@submit
            }
            val dailyCommand=com.kingston.jarvis.control.DailyVoiceCommandExecutor.execute(context,transcript,privateMode)
            if(dailyCommand!=null){
                if(dailyCommand.stopSession){stopVoiceSession();return@submit}
                localCommandLatencyMs=SystemClock.elapsedRealtime()-localStarted
                voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                val visibleReply=if(dailyCommand.sensitive)"Sensitive action handled locally." else dailyCommand.message
                liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to visibleReply)).takeLast(100)
                if(!privateMode && !dailyCommand.sensitive)saveLiveHistory(context,liveTranscript)
                modelLabel="DAILY COMMAND · on-device"
                brainStepStatus="DAILY COMMAND: local Android action; no cloud request"
                mode=3
                speakLive(sessionId,dailyCommand.message,replyEpoch)
                return@submit
            }
            val chainedPlan=com.kingston.jarvis.control.ChainedVoiceCommandPlanner.plan(transcript)
            val isUndo=com.kingston.jarvis.control.DeviceCommandParser.parse(transcript)?.singleOrNull()?.type==com.kingston.jarvis.control.DeviceCommandType.UNDO
            if(chainedPlan!=null || isUndo){
                liveCommandScope.launch {
                    val action=if(isUndo)com.kingston.jarvis.control.VerifiedLiveCommandRunner.undo() else com.kingston.jarvis.control.VerifiedLiveCommandRunner.execute(context,chainedPlan!!)
                    main.post {
                        if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                            localCommandLatencyMs=SystemClock.elapsedRealtime()-localStarted
                            voiceSessionGate.transition(sessionId, VoiceStage.SPEAKING)
                            brainStepStatus="ON-DEVICE CONTROL: verified Live command · Accessibility checks · no screen text sent to cloud"
                            liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to action.message)).takeLast(100)
                            saveLiveHistory(context,liveTranscript)
                            modelLabel="VERIFIED LIVE ACTION · no Neurons used"
                            mode=3
                            speakLive(sessionId,action.message,replyEpoch)
                        }
                    }
                }
            }else{
            // Device commands and offline answers are resolved before any CloudBrainClient request.
            val preparedDeviceAction=DeviceActionExecutor.prepare(context,transcript)
            if(preparedDeviceAction!=null){
                liveCommandScope.launch {
                    val deviceAction=runCatching{DeviceActionExecutor.execute(context,preparedDeviceAction)}.getOrNull()
                    main.post {
                        if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                            if(deviceAction?.stopSession==true){stopVoiceSession()}else{
                                val message=deviceAction?.message?:"Could not execute that command safely."
                                if(message.contains("YouTube-ல்"))pendingYouTubeSongQuery=com.kingston.jarvis.control.DeviceCommandParser.youtubeSongQuery(transcript)?:"song"
                                localCommandLatencyMs=SystemClock.elapsedRealtime()-localStarted
                                voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                                val actionBlocked=message.startsWith("Blocked",true)||message.contains("blocked by JARVIS safety policy",true)
                                val approvalPending=message.contains("approval required",true)||message.contains("approval notification sent",true)
                                brainStepStatus=when{actionBlocked->"BLOCKED: JARVIS safety policy · no action executed";approvalPending->"APPROVAL REQUIRED: action paused · nothing executed";else->"ON-DEVICE CONTROL: handled locally · no screen text sent to cloud"}
                                liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to message)).takeLast(100)
                                if(deviceAction?.sensitive!=true)saveLiveHistory(context,liveTranscript)
                                modelLabel=when{actionBlocked->"BLOCKED · no action executed";approvalPending->"APPROVAL REQUIRED · action paused";else->"ON-DEVICE ACTION · no Neurons used"}
                                mode=3
                                speakLive(sessionId,message,replyEpoch)
                            }
                        }
                    }
                }
                return@submit
            }
            val deviceAction:com.kingston.jarvis.control.DeviceActionResult?=null
            if(deviceAction?.stopSession==true){
                stopVoiceSession()
            }else{
                val localAnswer=deviceAction?.message?:LocalCommandRouter.answer(transcript)
                val cachedAnswer=if(localAnswer==null)com.kingston.jarvis.brain.CommonAnswerCache.get(transcript) else null
                if(cachedAnswer!=null){
                    localCommandLatencyMs=SystemClock.elapsedRealtime()-localStarted
                    voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                    brainStepStatus="LOCAL CACHE: repeated general question · no cloud request"
                    liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to cachedAnswer)).takeLast(100)
                    if(!privateMode)saveLiveHistory(context,liveTranscript)
                    modelLabel="LOCAL COMMON-QUESTION CACHE · no Neurons used"
                    mode=3
                    speakLive(sessionId,cachedAnswer,replyEpoch)
                    return@submit
                }
                if(localAnswer!=null){
                    localCommandLatencyMs=SystemClock.elapsedRealtime()-localStarted
                    voiceSessionGate.transition(sessionId, VoiceStage.SPEAKING)
                    val actionBlocked = deviceAction?.message?.let { message ->
                        message.startsWith("Blocked", ignoreCase = true) || message.contains("blocked by JARVIS safety policy", ignoreCase = true)
                    } == true
                    val approvalPending = deviceAction?.message?.contains("approval required", ignoreCase = true) == true ||
                        deviceAction?.message?.contains("approval notification sent", ignoreCase = true) == true
                    brainStepStatus = when {
                        actionBlocked -> "BLOCKED: JARVIS safety policy · no action executed"
                        approvalPending -> "APPROVAL REQUIRED: action paused · nothing executed"
                        deviceAction != null -> "ON-DEVICE CONTROL: handled locally · no screen text sent to cloud"
                        else -> "LOCAL COMMAND: answered offline · no cloud request"
                    }
                    liveTranscript=(liveTranscript.filterNot{it.second=="Listening…"||it.second=="Thinking…"||it.second=="thinking…"}+(transcript to localAnswer)).takeLast(100)
                    if(deviceAction?.sensitive!=true)saveLiveHistory(context,liveTranscript)
                    modelLabel = when {
                        actionBlocked -> "BLOCKED · no action executed"
                        approvalPending -> "APPROVAL REQUIRED · action paused"
                        deviceAction != null -> "ON-DEVICE ACTION · no Neurons used"
                        else -> "LOCAL FAST PATH · no Neurons used"
                    }
                    mode=3
                    speakLive(sessionId,localAnswer,replyEpoch)
                }else{
                    brainStepStatus="CLOUD BRAIN: JARVIS thinking…"
                    voiceOutputStatus="GEMINI LIVE: Waiting for the first complete streamed sentence"
                    audioOutputStatus="AUDIO OUTPUT: Streaming reply audio"
                    val cloudStarted=SystemClock.elapsedRealtime()
                    turnTiming.markSend(cloudStarted)
                    val endSpeechToSendMs=turnTiming.snapshot().endSpeechToSendMs
                    logVoiceEvent("turn_timing", "end_speech_to_send_ms=${endSpeechToSendMs ?: "n/a"}")
                    logVoiceEvent("endpoint", "POST /v1/brain/ask/stream")
                    logVoiceEvent("send", "chars=${transcript.length}")
                    if (BuildConfig.DEBUG) android.util.Log.i("JarvisAsrTrace", "brain_input=${brainPrompt.take(320)}")
                    var firstModelTokenMs=-1L
                    val streamedReply=StringBuilder()
                    // No spoken filler acknowledgement: the first model sentence is the reply.
                    logVoiceEvent("tts_start", "stream queued")
                    val thinkingWatchdogRef=java.util.concurrent.atomic.AtomicReference<Runnable?>(null)
                    val geminiRetryCount=java.util.concurrent.atomic.AtomicInteger(0)
                    val firstSentenceText=java.util.concurrent.atomic.AtomicReference("")
                    val firstSentenceFinished=java.util.concurrent.atomic.AtomicBoolean(false)
                    val brainFinished=java.util.concurrent.atomic.AtomicBoolean(false)
                    val finalAnswer=java.util.concurrent.atomic.AtomicReference("")
                    val remainderStarted=java.util.concurrent.atomic.AtomicBoolean(false)
                    val maybeSpeakRemainder=java.util.concurrent.atomic.AtomicReference<() -> Unit>({})
                    val onGeminiFirstAudio:(Long)->Unit = {latency->
                        main.post{
                            if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                                if (brainFinished.get()) thinkingWatchdogRef.get()?.let{main.removeCallbacks(it)}
                                ttsCaptureState.set(com.kingston.jarvis.voice.TtsCaptureSnapshot(true,SystemClock.elapsedRealtime(),streamedReply.toString()))
                                logVoiceEvent("tts_start","Gemini Live first PCM chunk ${latency}ms")
                                logLiveAudioRoute("Gemini Live PCM active")
                                turnTiming.markFirstAudio(SystemClock.elapsedRealtime())
                                val phoneLatency=turnTiming.snapshot()
                                logVoiceEvent("phone_latency", "mic_end_to_first_audio_ms=${phoneLatency.endSpeechToFirstAudioMs ?: "n/a"} mic_end_to_transcript_ms=${phoneLatency.micEndToTranscriptMs ?: "n/a"} transcript_to_first_audio_ms=${phoneLatency.transcriptToFirstAudioMs ?: "n/a"} end_speech_to_send_ms=${phoneLatency.endSpeechToSendMs ?: "n/a"} send_to_first_delta_ms=${phoneLatency.sendToFirstDeltaMs ?: "n/a"} first_delta_to_first_audio_ms=${phoneLatency.firstDeltaToFirstAudioMs ?: "n/a"}")
                                if (BuildConfig.DEBUG) android.util.Log.i("JarvisPhoneLatency", "mic_end_to_first_audio_ms=${phoneLatency.endSpeechToFirstAudioMs ?: "n/a"} mic_end_to_transcript_ms=${phoneLatency.micEndToTranscriptMs ?: "n/a"} transcript_to_first_audio_ms=${phoneLatency.transcriptToFirstAudioMs ?: "n/a"} end_speech_to_send_ms=${phoneLatency.endSpeechToSendMs ?: "n/a"} send_to_first_delta_ms=${phoneLatency.sendToFirstDeltaMs ?: "n/a"} first_delta_to_first_audio_ms=${phoneLatency.firstDeltaToFirstAudioMs ?: "n/a"}")
                                liveStageTimings=(liveStageTimings+" · mic end → first audio ${phoneLatency.endSpeechToFirstAudioMs?.let{"${it}ms"}?:"n/a"}").take(700)
                                voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                                logVoiceEvent("state","SPEAKING")
                                ttsFirstAudioMs=latency
                                voiceOutputStatus="GEMINI LIVE: Gemini Live · Tamil audio"
                                audioOutputStatus="AUDIO OUTPUT: Gemini Live 24 kHz PCM"
                                mode=3
                            }
                        }
                    }
                    val onGeminiComplete:()->Unit = {
                        main.post{
                            if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                                thinkingWatchdogRef.get()?.let{main.removeCallbacks(it)}
                                ttsCaptureState.set(com.kingston.jarvis.voice.TtsCaptureSnapshot())
                                logVoiceEvent("tts_end","Gemini Live turn complete")
                                logLiveAudioRoute("Gemini Live ended")
                                activeSpeechText=null
                                responseInFlight=false
                                liveUtteranceJoiner.finishReply()
                                logVoiceEvent("reply_latency","total_ms=${SystemClock.elapsedRealtime()-cloudStarted}")
                                voiceOutputStatus="GEMINI LIVE: Gemini Live reply complete"
                                audioOutputStatus="AUDIO OUTPUT: Complete"
                                mode=0
                                micStepStatus="MIC: Listening · persistent Live session"
                                retryListening(sessionId,350L)
                            }
                        }
                    }
                    val onFirstSentenceComplete:()->Unit = {
                        firstSentenceFinished.set(true)
                        maybeSpeakRemainder.get().invoke()
                    }
                    lateinit var onGeminiFallback:(String)->Unit
                    onGeminiFallback = {reason->
                        main.post{
                            if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                                val attempt=geminiRetryCount.incrementAndGet()
                                logVoiceEvent("gemini_error","reason=$reason · retry=$attempt/1")
                                voiceOutputStatus="GEMINI LIVE ERROR: $reason · ${if(attempt<=1)"retrying" else "retry failed"}"
                                audioOutputStatus="AUDIO OUTPUT: Gemini Live unavailable"
                                val firstSentence=firstSentenceText.get()
                                val retryText=if(remainderStarted.get()) com.kingston.jarvis.voice.VoiceReplyChunker.remainder(finalAnswer.get(),firstSentence) else firstSentence.ifBlank{streamedReply.toString()}
                                val retryComplete=if(firstSentence.isNotBlank() && !remainderStarted.get()) onFirstSentenceComplete else onGeminiComplete
                                if(attempt<=1 && retryText.isNotBlank()) {
                                    main.postDelayed({
                                        if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get())
                                            geminiLive.speak(retryText,onGeminiFirstAudio,retryComplete,onGeminiFallback)
                                    },700L)
                                } else {
                                    showLiveReplyFailure(transcript,"Gemini Live audio failed: $reason")
                                    activeSpeechText=null
                                    responseInFlight=false
                                    liveUtteranceJoiner.finishReply()
                                    retryListening(sessionId,1200L)
                                }
                            }
                        }
                    }
                    maybeSpeakRemainder.set {
                        if (brainFinished.get() && firstSentenceFinished.get() && remainderStarted.compareAndSet(false,true)) {
                            val full=finalAnswer.get()
                            val first=firstSentenceText.get()
                            val remainder=if(full.startsWith(first)) com.kingston.jarvis.voice.VoiceReplyChunker.remainder(full,first) else ""
                            if (remainder.isNotBlank()) {
                                logVoiceEvent("tts_queue", "remaining reply chars=${remainder.length}")
                                if (BuildConfig.DEBUG) android.util.Log.i("JarvisAsrTrace", "gemini_live_text=${remainder.take(320)}")
                                geminiLive.speak(remainder,onGeminiFirstAudio,onGeminiComplete,onGeminiFallback)
                            } else {
                                onGeminiComplete()
                            }
                        }
                    }
                    val previousCloudRequestMs=lastCloudRequestMs.getAndSet(cloudStarted)
                    val firstDeltaTimeoutMs=com.kingston.jarvis.voice.VoiceActivityGate.firstDeltaDeadlineMs(cloudStarted,previousCloudRequestMs)
                    logVoiceEvent("reply_deadline", "first_delta_ms=$firstDeltaTimeoutMs · one automatic retry")
                    val firstDeltaReceived=java.util.concurrent.atomic.AtomicBoolean(false)
                    val thinkingWatchdog=Runnable {
                        if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get() &&
                            com.kingston.jarvis.voice.LiveThinkingRecoveryPolicy.shouldRecover(
                                SystemClock.elapsedRealtime()-cloudStarted, voiceSessionGate.currentStage(), responseInFlight
                            )) {
                            logVoiceEvent("reply_watchdog", "20s THINKING deadline reached; cancel request and recover to speech/listening")
                            cloud.cancelVoiceRequests()
                            geminiLive.cancelTurn()
                            activeSpeechText=null
                            responseInFlight=false
                            liveUtteranceJoiner.finishReply()
                            val recoveryEpoch=liveReplyGeneration.incrementAndGet()
                            val prompt="பதில் வரல, திரும்பச் சொல்லுங்க."
                            val items=liveTranscript.toMutableList()
                            val index=items.indexOfLast{it.first==transcript}
                            if(index>=0) items[index]=transcript to prompt else items.add(transcript to prompt)
                            liveTranscript=items.takeLast(100)
                            speakLive(sessionId,prompt,recoveryEpoch)
                        }
                    }
                    thinkingWatchdogRef.set(thinkingWatchdog)
                    main.postDelayed(thinkingWatchdog,com.kingston.jarvis.voice.LiveThinkingRecoveryPolicy.DEADLINE_MS)
                    cloud.askVoiceStream(
                        prompt=brainPrompt,
                        audioSeconds=audioSeconds,
                        firstDeltaTimeoutMs=firstDeltaTimeoutMs,
                        onDelta={delta->
                        if(firstDeltaReceived.compareAndSet(false,true)) {
                            turnTiming.markFirstDelta(SystemClock.elapsedRealtime())
                            val firstDeltaMetrics=turnTiming.snapshot()
                            logVoiceEvent("reply", "first SSE delta")
                            logVoiceEvent("turn_timing", "send_to_first_delta_ms=${firstDeltaMetrics.sendToFirstDeltaMs ?: "n/a"}")
                        }
                        if(liveSessionActive && liveSessionId==sessionId) {
                        if(firstModelTokenMs<0L && replyEpoch==liveReplyGeneration.get()){
                            firstModelTokenMs=SystemClock.elapsedRealtime()-cloudStarted
                            val firstToken=firstModelTokenMs
                            main.post{if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get())liveStageTimings=(liveStageTimings+" · first model token ${firstToken}ms").take(700)}
                        }
                        main.post{
                            if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                                streamedReply.append(delta)
                                if(replyEpoch==liveReplyGeneration.get()) activeSpeechText=streamedReply.toString()
                                val items=liveTranscript.toMutableList()
                                val index=items.indexOfLast{it.first==transcript && it.second!="Listening…"}
                                if(index>=0) items[index]=transcript to streamedReply.toString() else items.add(transcript to streamedReply.toString())
                                liveTranscript=items.takeLast(100)
                                if (firstSentenceText.get().isBlank()) {
                                    val firstSentence=com.kingston.jarvis.voice.VoiceReplyChunker.firstCompleteSentence(streamedReply.toString())
                                    if (firstSentence!=null && firstSentenceText.compareAndSet("",firstSentence)) {
                                        val sentenceReadyMs=SystemClock.elapsedRealtime()-cloudStarted
                                        logVoiceEvent("tts_queue", "first complete sentence ready ${sentenceReadyMs}ms · chars=${firstSentence.length}")
                                        if (BuildConfig.DEBUG) {
                                            android.util.Log.i("JarvisPhoneLatency", "brain_first_sentence_ready_ms=$sentenceReadyMs")
                                            android.util.Log.i("JarvisAsrTrace", "gemini_live_text=${firstSentence.take(320)}")
                                        }
                                        geminiLive.speak(firstSentence,onGeminiFirstAudio,onFirstSentenceComplete,onGeminiFallback)
                                    }
                                }
                            }
                        }
                        }
                    },
                    onRetry={attempt,reason->
                        logVoiceEvent("retry", "attempt=$attempt · first delta timeout · $reason")
                        main.post{if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get())brainStepStatus="JARVIS: Server slow; retrying once before returning to listening."}
                    },
                    callback={brainOk,answer,model,_,workerModelMs->
                        val roundTrip=SystemClock.elapsedRealtime()-cloudStarted
                        main.post{
                            if(liveSessionActive && liveSessionId==sessionId && replyEpoch==liveReplyGeneration.get()){
                                cloudRoundTripMs=roundTrip
                                cloudWorkerMs=workerModelMs.takeIf{it>=0L}
                                liveStageTimings=(liveStageTimings+" · cloud stream complete ${roundTrip}ms"+(if(workerModelMs>=0L)" · Worker model ${workerModelMs}ms" else " · Worker model unreported")).take(700)
                                if(!brainOk){
                                    logVoiceEvent("reply_latency", "total_ms=$roundTrip")
                                    main.removeCallbacks(thinkingWatchdog)
                                    logVoiceEvent("error", answer)
                                    logVoiceEvent("tts_end", "cancelled by cloud error")
                                    activeSpeechText=null
                                    showLiveReplyFailure(transcript,answer)
                                    modelLabel="CLOUD ERROR · no complete model reply"
                                    mode=0
                                    responseInFlight=false
                                    liveUtteranceJoiner.finishReply()
                                    voiceOutputStatus="GEMINI LIVE: No reply audio queued"
                                    retryListening(sessionId,900L)
                                }else{
                                    com.kingston.jarvis.brain.CommonAnswerCache.put(transcript, answer)
                                    logVoiceEvent("reply", "complete ${roundTrip}ms")
                                    replyFailureNeedsSignIn=false
                                    brainStepStatus="CLOUD BRAIN STREAM OK: $model · ${roundTrip} ms"
                                    val items=liveTranscript.toMutableList()
                                    val index=items.indexOfLast{it.first==transcript && it.second!="Listening…"}
                                    if(index>=0) items[index]=transcript to answer else items.add(transcript to answer)
                                    liveTranscript=items.takeLast(100)
                                    saveLiveHistory(context,liveTranscript)
                                    modelLabel="STREAMING MODEL RESPONSE · $model"
                                    if(replyEpoch==liveReplyGeneration.get()) activeSpeechText=answer
                                    streamedReply.setLength(0)
                                    streamedReply.append(answer)
                                    finalAnswer.set(answer)
                                    brainFinished.set(true)
                                    if(replyEpoch==liveReplyGeneration.get()) {
                                        mode=3
                                        if (firstSentenceText.get().isNotBlank()) {
                                            maybeSpeakRemainder.get().invoke()
                                        } else {
                                            if (BuildConfig.DEBUG) android.util.Log.i("JarvisAsrTrace", "gemini_live_text=${answer.take(320)}")
                                            geminiLive.speak(answer,onGeminiFirstAudio,onGeminiComplete,onGeminiFallback)
                                        }
                                    }
                                }
                            }
                        }
                    })
                }
            }
            }
        }
    }
    DisposableEffect(geminiLive, liveSessionActive, liveSessionId) {
        if(liveSessionActive) {
            val inputSession=liveSessionId
            geminiLive.setInputTranscriptListener { raw -> main.post {
                val transcript=raw.trim()
                if(transcript.isNotBlank() && liveSessionActive && liveSessionId==inputSession) {
                    logVoiceEvent("gemini_input_transcription", "chars=${transcript.length}")
                    val parsed=com.kingston.jarvis.control.DeviceCommandParser.parse(transcript)
                    val hasLocalCommand=(parsed?.any{it.type!=com.kingston.jarvis.control.DeviceCommandType.CLARIFY}==true) ||
                        com.kingston.jarvis.control.DeviceCommandParser.youtubeSongQuery(transcript)!=null ||
                        com.kingston.jarvis.control.ChainedVoiceCommandPlanner.plan(transcript)!=null ||
                        com.kingston.jarvis.control.DailyVoiceCommandParser.parse(transcript)!=null
                    if(!hasLocalCommand || liveCommandDispatchGate.acceptTranscript(transcript)) {
                        if(hasLocalCommand) {
                            // Let the local reply supersede the model turn after the action is verified.
                            logVoiceEvent("instant_command_dispatch", "source=final_input_transcription local=true")
                        }
                        // submitTranscript owns the single transcript row and updates it in place.
                        // Pre-inserting here duplicated every Gemini Live input transcription.
                        submitTranscript(inputSession, TranscriptCapture(transcript,0.0,-1L,0L,0L,SystemClock.elapsedRealtime()), "Gemini Live input transcription · 16 kHz PCM")
                    } else {
                        logVoiceEvent("duplicate_command_suppressed", "source=transcription matched_prior_tool_call=true")
                    }
                }
            } }
            geminiLive.setFunctionCallListener { id, name, args -> main.post {
                if(name!="execute_device_command" || id.isBlank()) return@post
                val spokenCommand=args.optString("command").trim()
                if(!liveCommandDispatchGate.acceptToolCall(spokenCommand)) {
                    logVoiceEvent("duplicate_command_suppressed", "source=function_call matched_prior_transcription=true")
                    geminiLive.sendFunctionResponse(id,name,"JARVIS already handled this spoken command locally. Do not repeat the action.")
                    return@post
                }
                val song=com.kingston.jarvis.control.DeviceCommandParser.youtubeSongQuery(spokenCommand)
                val executable=if(song!=null) "search on youtube $song" else spokenCommand
                val prepared=DeviceActionExecutor.prepare(context,executable)
                if(prepared==null){
                    geminiLive.sendFunctionResponse(id,name,"Could not execute that command safely.")
                    return@post
                }
                liveCommandScope.launch {
                    val result=runCatching{DeviceActionExecutor.execute(context,prepared)}.getOrNull()
                    main.post {
                        val message=result?.message?:"Could not execute that command safely."
                        logVoiceEvent("gemini_function_call", "name=$name · accepted=${result!=null} · result_chars=${message.length}")
                        geminiLive.sendFunctionResponse(id,name,message)
                    }
                }
            } }
        }
        onDispose { geminiLive.setInputTranscriptListener {}; geminiLive.setFunctionCallListener { _, _, _ -> } }
    }
    DisposableEffect(hostActivity, liveSessionActive, liveSessionId, MainActivity.isDirectAsrInjectionEnabled()) {
        if (hostActivity != null && MainActivity.isDirectAsrInjectionEnabled() && liveSessionActive) {
            val injectionSessionId=liveSessionId
            hostActivity.debugAsrTextInjector = { rawText ->
                main.post {
                    val injected=rawText.trim()
                    if (injected.isNotBlank() && liveSessionActive && liveSessionId==injectionSessionId) {
                        submitTranscript(
                            injectionSessionId,
                            com.kingston.jarvis.voice.TranscriptCapture(injected,0.0,1L,1L,1L,SystemClock.elapsedRealtime()),
                            "CI direct ASR text injection"
                        )
                    }
                }
            }
        } else if (hostActivity != null) {
            hostActivity.debugAsrTextInjector=null
        }
        onDispose { hostActivity?.debugAsrTextInjector=null }
    }
    startVoiceCapture = capture@{
        val sessionId=liveSessionId
        if(liveSessionActive && voiceSessionGate.isActive(sessionId)) {
            liveTurnStartedMs=SystemClock.elapsedRealtime()
            val focus=audioManager.requestAudioFocus(audioFocusRequest)
            logVoiceEvent("audio_focus", "request_result=$focus granted=${focus==AudioManager.AUDIOFOCUS_REQUEST_GRANTED} media_volume=${audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}")
            if(focus!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){
                audioInterrupted=true
                micStepStatus="MIC PAUSED · waiting for phone-call/audio focus to return"
                main.postDelayed({if(liveSessionActive && liveSessionId==sessionId && audioInterrupted)startVoiceCapture()},1200L)
                return@capture
            }
            audioInterrupted=false
            requestLiveAudioRoute()
            voiceSessionGate.transition(sessionId, VoiceStage.LISTENING)
            logVoiceEvent("state", "LISTENING")
            val granted=context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
            micPermissionGranted=granted
            if(!granted) {
                micStepStatus="MIC BLOCKED: Android RECORD_AUDIO permission is not granted."
            } else {
                mode=1
                micStepStatus="MIC: Direct 16 kHz PCM stream to Gemini Live"
                sttStepStatus="STT: Gemini Live input transcription"
                brainStepStatus="CLOUD BRAIN: Waiting for Gemini transcription"
                voiceOutputStatus="GEMINI LIVE: Listening for audio input"
                audioOutputStatus="AUDIO OUTPUT: Idle"
                if (!micCapture.isLiveSessionRunning) {
                    micCapture.startPcmLiveSession(
                        configuredSilenceMs={livePauseMs.get().coerceIn(500L,3000L)},
                        onSpeechStarted={
                            geminiLive.startAudioInput(
                                onFirstAudio={latency->main.post {
                                    if(liveSessionActive && liveSessionId==sessionId) {
                                        voiceSessionGate.transition(sessionId,VoiceStage.SPEAKING)
                                        voiceOutputStatus="GEMINI LIVE: Speaking · direct audio response"
                                        audioOutputStatus="AUDIO OUTPUT: Gemini Live PCM playing"
                                        ttsFirstAudioMs=latency
                                        ttsCaptureState.set(com.kingston.jarvis.voice.TtsCaptureSnapshot(true,SystemClock.elapsedRealtime(),""))
                                    }
                                }},
                                onComplete={main.post {
                                    if(liveSessionActive && liveSessionId==sessionId) {
                                        ttsCaptureState.set(com.kingston.jarvis.voice.TtsCaptureSnapshot())
                                        retryListening(sessionId,250L)
                                    }
                                }},
                                onFallback={reason->main.post {
                                    if(liveSessionActive && liveSessionId==sessionId) {
                                        voiceOutputStatus="GEMINI LIVE ERROR: $reason · reconnecting"
                                        logVoiceEvent("gemini_audio_input_error", reason)
                                    }
                                }}
                            )
                            main.post {
                                if(liveSessionActive && liveSessionId==sessionId) {
                                    if(responseInFlight) {
                                        ttsCaptureState.set(com.kingston.jarvis.voice.TtsCaptureSnapshot())
                                        activeSpeechText=null
                                        logVoiceEvent("barge_in", "direct PCM input resumed")
                                    }
                                    voiceSessionGate.transition(sessionId,VoiceStage.LISTENING)
                                }
                            }
                        },
                        onPcm={pcm->geminiLive.sendAudioPcm16k(pcm)},
                        onAudioEnd={speechEndAtMs->geminiLive.endAudioInput(speechEndAtMs)},
                        onAmplitude={amp->main.post{if(liveSessionActive && liveSessionId==sessionId)orbView?.setVoiceAmplitude(amp)}},
                        onFailure={error->main.post {
                            if(liveSessionActive && liveSessionId==sessionId) {
                                micStepStatus="MIC STREAM FAILED: ${error.message?:error.javaClass.simpleName}"
                                logVoiceEvent("mic_stream_error", error.javaClass.simpleName)
                                retryListening(sessionId,1200L)
                            }
                        }}
                    )
                }

            }
        }
    }
    fun beginListeningAfterStart() {
        if (MainActivity.isDirectAsrInjectionEnabled()) {
            voiceSessionGate.transition(liveSessionId,VoiceStage.LISTENING)
            logVoiceEvent("state","LISTENING · CI direct ASR text injection")
            mode=1
            micStepStatus="MIC: CI direct ASR text injection · no microphone audio"
            sttStepStatus="STT: Waiting for injected transcript"
            brainStepStatus="CLOUD BRAIN: Waiting for injected transcript"
        } else startVoiceCapture()
    }
    lateinit var requestNotificationPermissionThenStart: () -> Unit
    val notificationPermissionLauncher=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        notificationPermissionGranted=notificationsAllowed(context)
        if(!liveSessionActive){
            LiveSessionRuntime.setForegroundServiceActive(false)
            backgroundServiceStatus="BACKGROUND LIVE: stopped"
        }else{
            if(notificationPermissionGranted){
                runCatching{LiveVoiceForegroundService.start(context.applicationContext)}.onSuccess{LiveSessionRuntime.setForegroundServiceActive(true);backgroundServiceStatus="BACKGROUND LIVE: visible STOP notification active"}.onFailure{LiveSessionRuntime.setForegroundServiceActive(false);backgroundServiceStatus="BACKGROUND LIVE unavailable · session will stop when app is backgrounded"}
            }else{
                LiveSessionRuntime.setForegroundServiceActive(false)
                backgroundServiceStatus="BACKGROUND LIVE: notifications denied · session stops when app is backgrounded"
            }
            if(ownsLiveSession) beginListeningAfterStart()
        }
    }
    requestNotificationPermissionThenStart={
        val needsNotificationPermission=Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
        val notificationsAvailable=notificationsAllowed(context)
        if(notificationsAvailable){
            runCatching{LiveVoiceForegroundService.start(context.applicationContext)}.onSuccess{LiveSessionRuntime.setForegroundServiceActive(true);backgroundServiceStatus="BACKGROUND LIVE: visible STOP notification active"}.onFailure{LiveSessionRuntime.setForegroundServiceActive(false);backgroundServiceStatus="BACKGROUND LIVE unavailable · session will stop when app is backgrounded"}
            beginListeningAfterStart()
        }else if(needsNotificationPermission && !notificationPermissionAsked){
            notificationPermissionAsked=true
            permissionPrefs.edit().putBoolean("notifications_asked",true).apply()
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }else{
            LiveSessionRuntime.setForegroundServiceActive(false)
            backgroundServiceStatus="BACKGROUND LIVE unavailable: enable JARVIS notifications in Android App info. Live will stop when app is backgrounded."
            beginListeningAfterStart()
        }
    }
    val micPermissionLauncher=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        micPermissionGranted=context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
        micPermissionAsked=true
        permissionPrefs.edit().putBoolean("microphone_asked",true).apply()
        if(granted&&micPermissionGranted && liveSessionActive && ownsLiveSession) {
            micStepStatus="MIC: Permission granted · starting capture"
            requestNotificationPermissionThenStart()
        } else {
            if(!LiveSessionRuntime.requestStop()) stopVoiceSession()
            micStepStatus="MIC BLOCKED: Open App info → Permissions → Microphone to allow access."
        }
    }
    val toggleLiveSession: () -> Unit = {
        if(liveSessionActive) {
            stopVoiceSession()
        } else if(!authenticated) {
            reply="Sign in to activate the authenticated JARVIS Live session."
            tab="LOGIN"
        } else {
            liveStoppedByUser=false
            liveMicMuted=false
            micCapture.setLiveMuted(false)
            liveSessionId=voiceSessionGate.start()
            liveSessionActive=true
            ownsLiveSession=true
            geminiLive.prepare()
            LiveSessionRuntime.activate(
                stop={stopVoiceSession()},
                releaseWhenDisposed={geminiLive.close();micCapture.shutdown()}
            )
            if(MainActivity.isDirectAsrInjectionEnabled() || context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) requestNotificationPermissionThenStart()
            else if(micPermissionAsked) {
                stopVoiceSession()
                micStepStatus="MIC BLOCKED: Open App info → Permissions → Microphone to allow access."
            } else showMicExplanation=true
        }
    }
    LaunchedEffect(liveSessionActive,liveCursorEnabled) {
        com.kingston.jarvis.control.JarvisAccessibilityService.active?.setLiveCursorActive(liveSessionActive && liveCursorEnabled)
    }

    val chatAttachmentPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){selected->
        selected.forEach{uri->runCatching{context.contentResolver.takePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
        chatAttachments=(chatAttachments+selected).distinct().take(4)

        chatAttachmentStatus=if(selected.isEmpty())"" else "${chatAttachments.size} file(s) selected locally"
    }
    LaunchedEffect(tab,authenticated){
        if(authenticated && endpoint.isNotBlank()) {
            while(tab=="LIVE") {
                cloud.checkHealth{ok,status->main.post{
                    connectionStatus=status
                    cloudStatus=if(ok)"CLOUD CONNECTED" else if(status.contains("SESSION INVALID"))"SESSION INVALID" else if(status.contains("SIGNED OUT"))"SIGNED OUT" else "CONNECTION ERROR"
                }}
                delay(20_000)
            }
        }
    }
    LaunchedEffect(privateMode){
        if(privateMode)com.kingston.jarvis.search.DailyNewsScheduler.disable(context)
        else com.kingston.jarvis.search.DailyNewsScheduler.ensureScheduled(context)
    }
    LaunchedEffect(tab){
        while(tab=="LIVE") {
            val actual=context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
            micPermissionGranted=actual
            if(actual && micStepStatus.startsWith("MIC: Permission not granted")) micStepStatus="MIC: Permission granted · tap the microphone button to record"
            if(!actual && !micStepStatus.startsWith("MIC BLOCKED")) micStepStatus="MIC: Permission not granted · tap microphone to request it"
            delay(750)
        }
    }
    LaunchedEffect(tab){
        while(tab=="DEBUGLOG"){
            diagnosticsText=LiveDiagnosticsLog.snapshot()
            delay(500)
        }
    }
    LaunchedEffect(tab,authenticated,advancedSettingsOpen){
        if(authenticated && (tab=="NEURON_USAGE" || (tab=="SET" && advancedSettingsOpen))){
            neuronUsageSummary="Loading shared daily Neuron budget…"
            cloud.loadNeuronUsage{ok,summary->main.post{neuronUsageSummary=if(ok)summary else "Unavailable · $summary"}}
        }
    }
    BackHandler(enabled=tab=="DASHBOARD"){tab=dashboardReturnTab}
    BackHandler(enabled=tab=="SET" && advancedSettingsOpen){advancedSettingsOpen=false}
    val activeBackground=if(themeChoice=="Deep Space")Color(0xFF061525) else bg
    val activeSurface=if(themeChoice=="Deep Space")Color(0xFF0B2035) else panel
    MaterialTheme(colorScheme=darkColorScheme(background=activeBackground,surface=activeSurface,primary=cyan,onBackground=Color.White,onSurface=Color.White)){
        Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color(0xFF0C2940),activeBackground),radius=1500f)).imePadding().padding(horizontal=16.dp, vertical=10.dp).animateContentSize()){
            Box(Modifier.size(1.dp).testTag("jarvis-app-ready"))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                Column { Text("J A R V I S",color=cyan,fontSize=23.sp) }
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(if(authenticated)"● $cloudStatus" else "● LOCAL MODE",color=if(authenticated&&cloudStatus=="CLOUD CONNECTED")green else Color(0xFFFFC36A),fontSize=9.sp)
                    TextButton(
                        onClick={context.startActivity(Intent(context,com.kingston.jarvis.ui.HologramDashboardActivity::class.java))},
                        modifier=Modifier.testTag("open_hologram_hud"),
                    ){Text("HOLOGRAM HUD",color=cyan,fontSize=10.sp)}
                    TextButton(onClick={advancedSettingsOpen=false;tab="SET"}){Text("⚙",color=cyan,fontSize=23.sp)}
                }
            }
            Spacer(Modifier.height(6.dp))
            if(showRestoreConfirm && pendingRestoreJson!=null) androidx.compose.material3.AlertDialog(onDismissRequest={showRestoreConfirm=false;pendingRestoreJson=null;backupStatus="Restore cancel pannitten."},title={Text("Restore JARVIS backup?")},text={Text("Ippo irukkura data-va maathidatuma? Restore-ku munnaadi safety copy save aagum. Voice-la Aama / Illa sollalaam.")},confirmButton={TextButton(onClick={val raw=pendingRestoreJson;pendingRestoreJson=null;showRestoreConfirm=false;backupStatus=runCatching{com.kingston.jarvis.control.LocalBackupStore.restore(context,raw?:"")}.getOrElse{it.message?:"Restore fail aachu"}}){Text("RESTORE")}},dismissButton={TextButton(onClick={pendingRestoreJson=null;showRestoreConfirm=false;backupStatus="Restore cancel pannitten."}){Text("CANCEL")}})
            if(showBackupConfirm) androidx.compose.material3.AlertDialog(onDismissRequest={showBackupConfirm=false},title={Text("Export cloud backup?")},text={Text("A redacted backup will be requested and saved on this device. Continue only if you want this export.")},confirmButton={TextButton(onClick={showBackupConfirm=false;backupBusy=true;backupStatus="Exporting redacted cloud backup…";cloud.exportCloudBackup{ok,result->main.post{backupBusy=false;if(ok){runCatching{val dir=context.getExternalFilesDir("backups")?:File(context.filesDir,"backups");dir.mkdirs();val file=File(dir,"jarvis-cloud-backup-${System.currentTimeMillis()}.json");file.writeText(result);backupStatus="Backup saved to ${file.absolutePath}"}.onFailure{backupStatus="Backup received but local save failed: ${it.message}"}}else backupStatus="Backup failed · $result"}}}){Text("EXPORT")}},dismissButton={TextButton(onClick={showBackupConfirm=false}){Text("CANCEL")}})
            if(showCrashDeleteConfirm) androidx.compose.material3.AlertDialog(onDismissRequest={showCrashDeleteConfirm=false},title={Text("Delete crash report?")},text={Text("The pending local crash report will be permanently deleted from this device.")},confirmButton={TextButton(onClick={showCrashDeleteConfirm=false;crashReportManager.clear();pendingCrashReport=null;crashReportStatus="Pending report deleted from this device."}){Text("DELETE")}},dismissButton={TextButton(onClick={showCrashDeleteConfirm=false}){Text("CANCEL")}})
            if(showCrashSendConfirm) androidx.compose.material3.AlertDialog(onDismissRequest={showCrashSendConfirm=false},title={Text("Send redacted crash report?")},text={Text("This uploads the locally stored, redacted crash report to JARVIS cloud for review. Continue only if you approve sharing it.")},confirmButton={TextButton(onClick={showCrashSendConfirm=false;crashBusy=true;cloud.submitCrashReport(com.kingston.jarvis.BuildConfig.VERSION_NAME,pendingCrashReport!!){ok,message->main.post{crashBusy=false;crashReportStatus=message;if(ok){crashReportManager.clear();pendingCrashReport=null}}}}){Text("SEND REPORT")}},dismissButton={TextButton(onClick={showCrashSendConfirm=false}){Text("CANCEL")}})
            Box(Modifier.weight(1f).fillMaxWidth()){
                when(tab){
                    "DASHBOARD"->DashboardCardsScreen(cards=dashboardCards,onClose={tab=dashboardReturnTab},motionEnabled=android.animation.ValueAnimator.areAnimatorsEnabled())
                    "SEARCH"->SearchResultsScreen(items=searchItems,summary=searchSummary,busy=searchBusy,query=researchQuery,onQueryChange={researchQuery=it},onSearch={runPublicResearch(researchQuery)})
                    "LOGIN"->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).animateContentSize(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Spacer(Modifier.height(24.dp))
                        Text("J A R V I S",color=cyan,fontSize=30.sp)
                        Text("CLOUD IDENTITY GATEWAY",color=muted,fontSize=11.sp)
                        Text("INVITE-ONLY ACCESS · MAXIMUM 10 INVITED USERS",color=green,fontSize=9.sp)
                        Text(connectionStatus,color=muted,fontSize=10.sp)
                        Button(onClick={
                            if(!verifyBusy){verifyBusy=true;connectionStatus="CHECKING CLOUD CONNECTION…";cloud.check{ok,s->main.post{verifyBusy=false;connectionStatus=if(ok)s else "Connection failed: $s"}}}
                        },modifier=Modifier.fillMaxWidth(),enabled=!verifyBusy){
                            if(verifyBusy){CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp);Spacer(Modifier.width(8.dp))}
                            Text(if(verifyBusy)"VERIFYING…" else "VERIFY CLOUD CONNECTION")
                        }
                        OutlinedTextField(value=email,onValueChange={email=it},modifier=Modifier.fillMaxWidth(),label={Text("Email")},singleLine=true)
                        OutlinedTextField(value=password,onValueChange={password=it},modifier=Modifier.fillMaxWidth(),label={Text("Password · 10+ characters")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
                        OutlinedTextField(value=name,onValueChange={name=it},modifier=Modifier.fillMaxWidth(),label={Text("Name · invite registration")},singleLine=true)
                        OutlinedTextField(value=invite,onValueChange={invite=it},modifier=Modifier.fillMaxWidth(),label={Text("Invite code · registration only")},singleLine=true)
                        Text("For background Live, open Android Settings → Apps → JARVIS → Battery and allow background activity where available. Allow notifications; the persistent Live notification provides STOP. Menu names vary by Android version and manufacturer.",color=muted,fontSize=9.sp)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Button(onClick={
                                if(!authBusy){
                                    when { email.isBlank()->reply="Enter your email address.";password.isBlank()->reply="Enter your password.";else->{
                                        authBusy=true;reply="Signing in securely…"
                                        cloud.login(email.trim(),password){ok,msg->main.post{
                                            authBusy=false
                                            reply=if(ok)"Signed in successfully. Welcome to JARVIS." else when { msg.contains("Invalid credentials",true)->"Email or password is incorrect.";msg.contains("Unable to resolve",true)||msg.contains("timeout",true)->"No connection. Check your internet and try again.";else->"Sign-in failed: $msg" }
                                            if(ok){authenticated=true;tab="LIVE";cloudStatus="VERIFYING SESSION";modelLabel="MODEL NOT CALLED YET"}
                                        }}
                                    }}
                                }
                            },modifier=Modifier.weight(1f),enabled=!authBusy){
                                if(authBusy){CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp);Spacer(Modifier.width(6.dp))}
                                Text(if(authBusy)"PLEASE WAIT" else "SIGN IN")
                            }
                            Button(onClick={
                                if(!authBusy){
                                    when { email.isBlank()->reply="Enter your email address.";name.isBlank()->reply="Enter your name.";password.length<10->reply="Password must be at least 10 characters.";invite.isBlank()->reply="Enter your owner-issued invite code.";else->{
                                        authBusy=true;reply="Creating your account securely…"
                                        cloud.register(email.trim(),name.trim(),password,invite){ok,msg->main.post{
                                            authBusy=false
                                            reply=if(ok)"Account created. Welcome to JARVIS." else when { msg.contains("Invite code",true)->"That invite code is invalid or expired.";msg.contains("already exist",true)->"That email is already registered.";msg.contains("timeout",true)||msg.contains("Unable to resolve",true)->"No connection. Check your internet and try again.";else->"Registration failed: $msg" }
                                            if(ok){authenticated=true;tab="LIVE";cloudStatus="VERIFYING SESSION";modelLabel="MODEL NOT CALLED YET"}
                                        }}
                                    }}
                                }
                            },modifier=Modifier.weight(1f),enabled=!authBusy){
                                if(authBusy){CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp);Spacer(Modifier.width(6.dp))}
                                Text(if(authBusy)"PLEASE WAIT" else "JOIN WITH INVITE")
                            }
                        }
                        TextButton(onClick={reply="Password reset is not enabled on this cloud account yet. Contact the JARVIS owner for account recovery."},enabled=!authBusy){Text("Forgot password?",color=cyan)}
                        Text(reply,color=if(reply.contains("failed",true)||reply.contains("incorrect",true)||reply.contains("invalid",true)||reply.contains("not enabled",true))Color(0xFFFFA6A6) else muted,fontSize=11.sp)
                        Spacer(Modifier.height(24.dp))
                    }
                    "LIVE"->LiveScreen {
                        val liveTranscriptScroll=rememberScrollState()
                        LaunchedEffect(liveTranscript){ liveTranscriptScroll.animateScrollTo(liveTranscriptScroll.maxValue) }
                        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        LiveOrbPanel(
                            mode = mode,
                            animationChoice = animationChoice,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            onOrbCreated = { view -> orbView = view; onOrbCreated(view) },
                            onFrameMetrics = { ms, f -> onFrameMetrics(ms, f); frameMs = ms; fps = f },
                            onOrbTap = toggleLiveSession,
                        )
                        com.kingston.jarvis.ui.HologramHud(
                            mode = mode,
                            sessionActive = liveSessionActive,
                            fps = fps,
                            frameMs = frameMs,
                        )
                        com.kingston.jarvis.ui.HologramModuleMap()
                        if(!localScreenSummary.isNullOrBlank()) Column(
                            Modifier.fillMaxWidth().background(Color(0xFF071B2A),RoundedCornerShape(12.dp)).padding(10.dp),
                            verticalArrangement=Arrangement.spacedBy(6.dp)
                        ){
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                                Text("LOCAL SCREEN SUMMARY",color=cyan,fontSize=10.sp)
                                TextButton(onClick={localScreenSummary=null;com.kingston.jarvis.control.HologramOverlayService.clearPublishedVoiceAnswer()}){Text("CLEAR",color=muted,fontSize=9.sp)}
                            }
                            Text(localScreenSummary.orEmpty(),color=Color.White,fontSize=12.sp,lineHeight=17.sp,maxLines=8)
                            Text("CURRENT SESSION ONLY · NOT SAVED OR UPLOADED",color=muted,fontSize=9.sp)
                        }
                        Text(when(mode){1->"LISTENING";2->"THINKING";3->"SPEAKING";4->"WORKING";5->"ERROR";else->"IDLE"},color=if(mode==5)Color(0xFFFF6675) else cyan,fontSize=12.sp)
                        if(brainStepStatus.startsWith("JARVIS:")) Text(brainStepStatus.removePrefix("JARVIS: "),color=Color(0xFFFFA6A6),fontSize=10.sp)
                        if(replyFailureNeedsSignIn) OutlinedButton(onClick={tab="LOGIN"},modifier=Modifier.fillMaxWidth()){Text("SIGN IN AGAIN") }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                            Text("SESSION TRANSCRIPT",color=cyan,fontSize=11.sp)
                            Text("LOCAL HISTORY",color=muted,fontSize=9.sp)
                            TextButton(onClick={liveTranscript=emptyList();saveLiveHistory(context,emptyList())},enabled=liveTranscript.isNotEmpty()){Text("CLEAR",color=muted,fontSize=9.sp)}
                        }
                        Column(
                            Modifier.fillMaxWidth().heightIn(min=96.dp,max=220.dp)
                                .background(Color(0xFF07111E),RoundedCornerShape(22.dp))
                                .padding(horizontal=10.dp,vertical=10.dp)
                                .verticalScroll(liveTranscriptScroll),
                            verticalArrangement=Arrangement.spacedBy(10.dp)
                        ){
                            if(liveTranscript.isEmpty())Text("Tap the orb to start a conversation",color=muted,fontSize=12.sp)
                            liveTranscript.takeLast(20).forEach{(userText,jarvisText)->
                                if(userText.isNotBlank()) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
                                    Column(horizontalAlignment=Alignment.End) {
                                        Text("YOU",color=cyan,fontSize=9.sp)
                                        Surface(color=Color(0xFFE6F0FF),shape=RoundedCornerShape(topStart=20.dp,topEnd=20.dp,bottomStart=20.dp,bottomEnd=5.dp),modifier=Modifier.widthIn(max=320.dp)){
                                            Text(userText,color=Color(0xFF172334),fontSize=15.sp,lineHeight=21.sp,modifier=Modifier.padding(horizontal=15.dp,vertical=11.dp))
                                        }
                                    }
                                }
                                if(jarvisText.isNotBlank()) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Start){
                                    Column(horizontalAlignment=Alignment.Start) {
                                        Text("JARVIS",color=cyan,fontSize=9.sp)
                                        Surface(color=Color(0xFF14243A),shape=RoundedCornerShape(topStart=20.dp,topEnd=20.dp,bottomStart=5.dp,bottomEnd=20.dp),modifier=Modifier.widthIn(max=330.dp)){
                                            Text(jarvisText,color=Color(0xFFF2F6FC),fontSize=15.sp,lineHeight=21.sp,modifier=Modifier.padding(horizontal=15.dp,vertical=11.dp))
                                        }
                                    }
                                }
                            }
                        }
                        if(liveSessionActive) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            OutlinedButton(onClick={
                                liveMicMuted=!liveMicMuted
                                micCapture.setLiveMuted(liveMicMuted)
                            },modifier=Modifier.weight(1f)){Text(if(liveMicMuted)"UNMUTE" else "MUTE")}
                            Button(onClick={if(!LiveSessionRuntime.requestStop())stopVoiceSession()},modifier=Modifier.weight(1f)){Text("END LIVE")}
                        } else {
                            Text("TAP THE ORB TO START LIVE",color=cyan,fontSize=11.sp,modifier=Modifier.fillMaxWidth())
                            if(!authenticated) OutlinedButton(onClick={tab="LOGIN"},modifier=Modifier.fillMaxWidth()){Text("SIGN IN TO ACTIVATE LIVE")}
                        }
                        if(showMicExplanation) AlertDialog(
                            onDismissRequest={showMicExplanation=false;stopVoiceSession()},
                            title={Text("Microphone permission")},
                            text={Text("JARVIS streams microphone audio directly to Gemini Live for Tamil/Tanglish input transcription while Live is active. Allow microphone access to continue.")},
                            confirmButton={TextButton(onClick={showMicExplanation=false;micPermissionAsked=true;permissionPrefs.edit().putBoolean("microphone_asked",true).apply();micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)}){Text("CONTINUE")}},
                            dismissButton={TextButton(onClick={showMicExplanation=false;stopVoiceSession()}){Text("CANCEL")}}
                        )
                    } }
                    "CHAT"->ChatScreen { Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                            Text("CHAT · TEXT + MEDIA",color=cyan,fontSize=18.sp)
                            TextButton(onClick={advancedSettingsOpen=true;tab="SET"}){Text("ADVANCED",color=cyan,fontSize=9.sp)}
                        }
                        Text("Local history · photo, video, PDF and text-file attachments · shared cloud brain",color=muted,fontSize=10.sp)
                        ChatMessageList(
                            messages = chatMessages,
                            imageAttachments = chatImageAttachments.toMap(),
                            sources = chatSources,
                            busy = chatBusy,
                            panel = panel,
                            cyan = cyan,
                            green = green,
                            muted = muted,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            onPreview = { uri -> previewAttachmentUri = uri },
                            onOpenSource = { url -> runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))) } },
                            onRetry = { retryPrompt ->
                                val retryUris = chatAttachments.toList()
                                chatBusy = true
                                chatScope.launch {
                                    try {
                                        val retryPayloads = withContext(Dispatchers.IO) { ChatAttachmentProcessor.prepare(context, retryUris) }
                                        cloud.ask(retryPrompt, retryPayloads) { ok, answer, model, plan, sources -> main.post {
                                            chatBusy = false
                                            chatSources = if (ok) sources else emptyList()
                                            val updated = chatMessages.toMutableList()
                                            val index = updated.indexOfLast { it.first == retryPrompt }
                                            if (index >= 0) updated[index] = retryPrompt to if (ok) answer else "Cloud error: ${if (answer.contains("HTTP 503", true)) "Cloud AI is temporarily unavailable (HTTP 503). No answer was generated; please retry." else answer}"
                                            chatMessages = updated
                                            if (!privateMode) saveChatHistory(context, chatMessages)
                                            if (ok) { chatAttachments = emptyList(); chatAttachmentStatus = ""; reply = answer; modelLabel = "CLOUD · $model"; taskStatus = "Completed · real cloud response received"; mode = 3 }
                                            else { chatDraft = retryPrompt; chatAttachmentStatus = "Cloud request failed again. Your message and selected files remain here; tap RETRY again when ready." }
                                        } }
                                    } catch (error: Exception) {
                                        chatBusy = false
                                        chatAttachmentStatus = "Retry could not prepare the selected attachment: ${error.message ?: "unsupported file"}"
                                    }
                                }
                            }
                        )
                        if(chatAttachments.isNotEmpty()){
                            Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                Text("SELECTED ATTACHMENTS",color=cyan,fontSize=9.sp)
                                chatAttachments.forEach{uri->
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                                        if(context.contentResolver.getType(uri)?.startsWith("image/")==true){
                                            AttachmentThumbnail(uri=uri,onClick={previewAttachmentUri=uri})
                                        }
                                        Text(ChatAttachmentProcessor.displayName(context,uri),color=Color.White,fontSize=10.sp,modifier=Modifier.weight(1f),maxLines=1)
                                        TextButton(onClick={chatAttachments=chatAttachments.filterNot{it==uri};chatAttachmentStatus="${chatAttachments.size} file(s) selected locally"}){Text("REMOVE",fontSize=9.sp)}
                                    }
                                }
                                if(VideoEditChatIntent.isRequest(chatDraft)||localEditInProgress){
                                    Text("LOCAL VIDEO EDIT MODE · selected videos and Workspace clips stay on this device; no cloud AI or upload is used.",color=green,fontSize=9.sp)
                                }else{
                                    Text("On SEND, selected content is sent to Cloudflare Workers AI. Videos are analyzed as up to 3 still frames (no audio); PDFs are rendered as up to 3 page previews. TXT, MD, CSV and JSON are supported. Do not attach passwords, OTPs, banking or other private data.",color=muted,fontSize=9.sp)
                                }
                            }
                        }
                        previewAttachmentUri?.let { previewUri ->
                            Dialog(onDismissRequest={previewAttachmentUri=null}) {
                                Surface(shape=RoundedCornerShape(16.dp),color=panel) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp),horizontalAlignment=Alignment.End) {
                                        TextButton(onClick={previewAttachmentUri=null}) { Text("CLOSE") }
                                        AttachmentThumbnail(uri=previewUri,onClick={previewAttachmentUri=null},large=true)
                                    }
                                }
                            }
                        }
                        if(chatAttachmentStatus.isNotBlank())Text(chatAttachmentStatus,color=muted,fontSize=10.sp)
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            Box{
                                OutlinedButton(onClick={chatAttachmentMenu=true},enabled=!chatBusy){Text("+")}
                                DropdownMenu(expanded=chatAttachmentMenu,onDismissRequest={chatAttachmentMenu=false}){
                                    DropdownMenuItem(text={Text("Photo")},onClick={chatAttachmentMenu=false;chatAttachmentPicker.launch(arrayOf("image/*"))})
                                    DropdownMenuItem(text={Text("Video")},onClick={chatAttachmentMenu=false;chatAttachmentPicker.launch(arrayOf("video/*"))})
                                    DropdownMenuItem(text={Text("File")},onClick={chatAttachmentMenu=false;chatAttachmentPicker.launch(arrayOf("*/*"))})
                                }
                            }
                            OutlinedTextField(value=chatDraft,onValueChange={chatDraft=it},modifier=Modifier.weight(1f).testTag("chat-draft-input"),placeholder={Text("Message JARVIS…")},singleLine=false,maxLines=3)
                            Button(onClick={
                                val typedPrompt=chatDraft.trim()
                                val selectedUris=chatAttachments.toList()
                                val prompt=typedPrompt.ifBlank{"Please inspect and summarize the attached media or file."}
                                val displayPrompt=prompt+(if(selectedUris.isNotEmpty())"\nAttachments: "+selectedUris.joinToString{ChatAttachmentProcessor.displayName(context,it)} else "")
                                val selectedImages=selectedUris.filter{context.contentResolver.getType(it)?.startsWith("image/")==true}
                                if(selectedImages.isNotEmpty())chatImageAttachments[displayPrompt]=selectedImages
                                if((typedPrompt.isNotEmpty()||selectedUris.isNotEmpty())&&!chatBusy){
                                    val localDeviceCommand=if(selectedUris.isEmpty())com.kingston.jarvis.control.DeviceCommandParser.parse(prompt)?.singleOrNull() else null
                                    val dashboardRequest=localDeviceCommand?.takeIf{it.type==com.kingston.jarvis.control.DeviceCommandType.SHOW_APP_DASHBOARD}
                                    if(dashboardRequest!=null){
                                        chatBusy=true;chatSources=emptyList();taskSource="On-device dashboard cache";taskStatus="Reading local verified cache only · active app untouched";mode=2
                                        chatMessages=chatMessages+(displayPrompt to "Checking cached dashboard locally…")
                                        chatDraft="";keyboard?.hide()
                                        chatScope.launch{
                                            val appName=dashboardRequest.value.ifBlank { "current_app" }
                                            val message=runCatching{presentCachedDashboardCard(appName)}.getOrElse{"Dashboard cache read panna mudiyala."}
                                            main.post{
                                                chatBusy=false
                                                val updated=chatMessages.toMutableList();if(updated.isNotEmpty())updated[updated.lastIndex]=displayPrompt to message;chatMessages=updated
                                                if(!privateMode)saveChatHistory(context,chatMessages)
                                                taskStatus="Local cache only · active app untouched"
                                                modelLabel="LOCAL DASHBOARD CACHE · no Neurons used";reply=message;mode=3
                                            }
                                        }
                                    }
                                    else if(localDeviceCommand!=null){
                                        chatBusy=true;chatSources=emptyList();taskSource="On-device command";taskStatus="Running deterministic device command · no Cloud AI";mode=2
                                        chatMessages=chatMessages+(displayPrompt to "Handling this command locally…")
                                        chatDraft="";keyboard?.hide()
                                        val commandStartedAtMs=SystemClock.elapsedRealtime()
                                        chatScope.launch{
                                            val result=runCatching{DeviceActionExecutor.execute(context,prompt)}.getOrNull()
                                            main.post{
                                                chatBusy=false
                                                val message=result?.message?:"I couldn't complete that command safely."
                                                LiveDiagnosticsLog.record("reply_latency", "total_ms=${SystemClock.elapsedRealtime()-commandStartedAtMs}")
                                                val updated=chatMessages.toMutableList();if(updated.isNotEmpty())updated[updated.lastIndex]=displayPrompt to message;chatMessages=updated
                                                if(!privateMode)saveChatHistory(context,chatMessages)
                                                taskStatus=if(message.startsWith("Blocked")||message.startsWith("Could not"))"Stopped safely · no cloud request" else "Handled locally · no cloud request"
                                                modelLabel="LOCAL DEVICE COMMAND · no Neurons used";reply=message;mode=if(taskStatus.startsWith("Stopped"))5 else 3
                                                if(result?.stopSession==true)stopVoiceSession()
                                            }
                                        }
                                    }
                                    else if(!SafetyPolicy.authorizeChat(prompt)){taskStatus="Blocked by safety policy";taskSource="Chat";mode=5}
                                    else if(VideoEditChatIntent.isRequest(prompt)){
                                        chatBusy=true;localEditInProgress=true;chatSources=emptyList();taskSource="JARVIS native editor · local Edit Brain";taskStatus="Analysing source/reference clips and preparing native timeline locally";task=prompt;taskPlan=listOf("Resolve selected or Workspace source clips","Analyze source/reference video locally","Build a non-destructive JARVIS timeline","Preview and verify before export")
                                        chatMessages=chatMessages+(displayPrompt to "Thinking locally…")
                                        if(!privateMode)saveChatHistory(context,chatMessages)
                                        chatDraft="";keyboard?.hide()
                                        val baseEditProject=editProject
                                        val referenceRequested=prompt.contains("reference",true)||prompt.contains("same style",true)||prompt.contains("same as this",true)||prompt.contains("match this video",true)||prompt.contains("copy this style",true)||VideoEditChatIntent.requestsLatestReference(prompt)||prompt.contains("capcut correction",true)
                                        chatScope.launch{
                                            try{
                                                val prepared=withContext(Dispatchers.IO){
                                                    val preferWorkspaceReference=prompt.contains("reference videos",true)||prompt.contains("reference video in workspace",true)||prompt.contains("workspace reference",true)||(prompt.contains("workspace folder",true)&&prompt.contains("reference",true))
                                                    val latestReference=VideoEditChatIntent.requestsLatestReference(prompt)
                                                    val inputs=VideoEditMediaResolver.resolve(context,selectedUris,referenceRequested,preferWorkspaceReference,latestReference)
                                                    val analyzer=ReferenceVideoAnalyzer(context)
                                                    inputs.referenceUri?.let{CapCutReferenceStore(context).remember(it)}
                                                    val profile=if(inputs.referenceUri!=null){
                                                        analyzer.analyze(inputs.referenceUri).also{profile->
                                                            val profileStore=VideoStyleProfileStore(context)
                                                            profileStore.save(profile)
                                                            WorkspaceFolderStore.saveTextFile(context,"JARVIS-style-profile-${System.currentTimeMillis()}.json","application/json",profile.toJson())
                                                        }
                                                    }else NoReferenceReelRules.profile(VideoEditChatIntent.requestedDurationMs(prompt))
                                                    val referenceKey=inputs.referenceUri?.let{VideoStyleProfileStore(context).cacheKey(it,profile.durationMs)}
                                                    val capCutPlan=if(referenceKey!=null){
                                                        val brain=CapCutEditBrainStore(context)
                                                        val correction=CapCutVoiceWorkflow.correctionText(prompt)
                                                        if(correction!=null){brain.approveCorrection(referenceKey,correction);brain.clearCachedPlan(referenceKey)}
                                                        val cached=if(correction==null)brain.cachedPlan(referenceKey)?.let{CapCutEditPlan.fromJson(it)} else null
                                                        val selectedPlan=cached?:brain.saveReference(referenceKey,profile,CapCutEditPlanBuilder.from(referenceKey,profile))
                                                        if(cached==null)WorkspaceFolderStore.saveTextFile(context,"JARVIS-CapCut-plan-${referenceKey.take(16)}.json","application/json",selectedPlan.toJson())
                                                        selectedPlan
                                                    }else CapCutEditPlanBuilder.from("no-reference",profile)
                                                    val nativeClips=inputs.clipUris.mapNotNull{uri->analyzer.durationMs(uri).takeIf{it>0L}?.let{VideoClipSource(uri,it)}}
                                                    val nativePlan=if(nativeClips.isNotEmpty())VideoStyleApplier.apply(profile,nativeClips,baseEditProject) else null
                                                    JarvisPreparedEdit(CapCutPreparedEdit(capCutPlan,inputs.clipUris.size,inputs.referenceUri?.let{ChatAttachmentProcessor.displayName(context,it)}),nativePlan)
                                                }
                                                main.post{
                                                    val plan=prepared.capCut
                                                    val nativePlan=prepared.nativePlan
                                                    if(nativePlan!=null){
                                                        updateEditProject(nativePlan.project)
                                                        pendingEditExport=nativePlan.project.segments.isNotEmpty()
                                                    }else pendingEditExport=false
                                                    val supported=plan.editPlan.steps.count{it.supported}
                                                    val unknown=plan.editPlan.steps.count{!it.supported}
                                                    localEditSummary=if(nativePlan!=null){
                                                        "JARVIS native timeline ready · "+nativePlan.project.segments.size+" segments · export awaits confirmation."+
                                                            (if(nativePlan.needsPart2.isEmpty())"" else "\nReview: "+nativePlan.needsPart2.joinToString("; "))
                                                    }else{
                                                        "Reference plan saved, but no source clips were available for the native timeline. Add source clips in Workspace or Chat. "+supported+" directly mapped CapCut notes; "+unknown+" require visual confirmation."
                                                    }+
                                                        (plan.referenceName?.let{"\nReference: "+it} ?: "")+
                                                        "\nSource clips found: "+plan.sourceClipCount+
                                                        (if(plan.editPlan.unresolved.isEmpty())"" else "\nReference notes: "+plan.editPlan.unresolved.joinToString("; "))
                                                    val updated=chatMessages.toMutableList();if(updated.isNotEmpty())updated[updated.lastIndex]=displayPrompt to "OK";chatMessages=updated
                                                    if(!privateMode)saveChatHistory(context,chatMessages)
                                                    taskStatus=if(nativePlan!=null)"JARVIS native edit timeline prepared · export awaits confirmation" else "Reference plan saved · source clips required for native editing"
                                                    taskPlan=listOf("Analyze selected/reference footage locally","Build a non-destructive native JARVIS timeline","Preview and verify the timeline before export")+
                                                        (nativePlan?.needsPart2?:emptyList())+plan.editPlan.steps.map{it.instruction}
                                                    chatBusy=false;localEditInProgress=false;chatAttachments=emptyList()
                                                    chatAttachmentStatus=if(nativePlan!=null)"Native JARVIS timeline saved locally · no cloud AI or upload · export not started" else "Reference plan saved locally · add source clips to build the native timeline"
                                                }
                                            }catch(error:Exception){
                                                main.post{
                                                    chatBusy=false;localEditInProgress=false
                                                    val message=error.message?:"Could not build the local video edit plan."
                                                    val updated=chatMessages.toMutableList();if(updated.isNotEmpty())updated[updated.lastIndex]=displayPrompt to "Local edit error: $message";chatMessages=updated
                                                    if(!privateMode)saveChatHistory(context,chatMessages)
                                                    chatAttachmentStatus="Local edit failed · $message"
                                                    taskStatus="Local video edit failed · no cloud request was made"
                                                }
                                            }
                                        }
                                    }
                                    else{
                                        chatBusy=true;chatSources=emptyList();taskSource="Chat";taskStatus="Preparing user-selected attachments";task=prompt;taskPlan=listOf("Process selected files locally","Send explicit user-selected content to Cloudflare Workers AI","Check and display the real response");mode=2
                                        chatMessages=chatMessages+(displayPrompt to "Thinking…")
                                        if(!privateMode)saveChatHistory(context,chatMessages)
                                        chatDraft="";keyboard?.hide()
                                        chatScope.launch{
                                            try{
                                                chatAttachmentStatus=if(selectedUris.isEmpty())"" else "Preparing attachments locally…"
                                                val payloads=withContext(Dispatchers.IO){ChatAttachmentProcessor.prepare(context,selectedUris)}
                                                chatAttachmentStatus=if(selectedUris.isEmpty())"" else "Sending ${selectedUris.size} selected file(s) · no file copy is stored by JARVIS"
                                                val chatRequestStartedAtMs=SystemClock.elapsedRealtime()
                                                cloud.ask(prompt,payloads){ok,answer,model,plan,sources->main.post{
                                                    LiveDiagnosticsLog.record("reply_latency", "total_ms=${SystemClock.elapsedRealtime()-chatRequestStartedAtMs}")
                                                    chatBusy=false
                                                    chatSources=if(ok)sources else emptyList()
                                                    if(!ok && (answer.contains("Session expired",true)||answer.contains("Login required",true)))cloudStatus="SESSION INVALID"
                                                    val userFacingCloudError=when {
                                                        answer.contains("HTTP 503",true) || answer.contains("temporarily unavailable",true) -> "Cloud AI is temporarily unavailable (HTTP 503). No answer was generated; please retry."
                                                        answer.contains("HTTP 502",true) || answer.contains("HTTP 504",true) || answer.contains("timeout",true) -> "Cloud connection timed out or the server is temporarily unavailable. JARVIS retried once; tap SEND to retry again. Local device commands still work."
                                                        answer.contains("HTTP 413",true) -> "The selected image set exceeds the cloud request size limit. Choose fewer or smaller images."
                                                        answer.contains("HTTP 400",true) && answer.contains("image",true) -> "The cloud could not accept this image format or size. Choose a JPEG/PNG/WebP image and retry."
                                                        else -> answer
                                                    }
                                                    val updated=chatMessages.toMutableList()
                                                    if(updated.isNotEmpty())updated[updated.lastIndex]=displayPrompt to if(ok)answer else "Cloud error: $userFacingCloudError"
                                                    chatMessages=updated
                                                    if(!privateMode)saveChatHistory(context,chatMessages)
                                                    if(ok){
                                                        chatAttachments=emptyList();chatAttachmentStatus=""
                                                        val steps=plan?.optJSONArray("steps")
                                                        taskPlan=if(steps!=null)buildList{for(i in 0 until steps.length()){val step=steps.optJSONObject(i)?:continue;add(step.optString("description").ifBlank{"Step ${i+1}"})}}else listOf("Understand request","Send to shared Cloud Brain","Check the real response")
                                                        reply=answer
                                                        modelLabel=if(model=="LOCAL CACHE")"LOCAL COMMON-QUESTION CACHE" else "CLOUD · $model"
                                                        cloudStatus=if(model=="LOCAL CACHE")cloudStatus else "CLOUD CONNECTED"
                                                        taskStatus=if(model=="LOCAL CACHE")"Answered from local cache · no cloud request" else "Completed · real cloud response received"
                                                        mode=3
                                                    }else{chatDraft=prompt;chatAttachmentStatus=if(userFacingCloudError.contains("temporarily unavailable",true))"Cloud is temporarily unavailable. Your message and selected files remain here; the app already retried once. Tap SEND to retry again." else "Cloud request failed. Your message and selected files remain here; tap SEND to retry.";reply=userFacingCloudError;taskStatus="Failed · $userFacingCloudError";modelLabel="CLOUD ERROR";cloudStatus="CLOUD ERROR";mode=5}
                                                }}
                                            }catch(e:Exception){main.post{
                                                chatBusy=false;chatDraft=prompt;chatAttachmentStatus="Attachment/request error: ${e.message?:"unsupported file"} · correct the message or tap SEND to retry"
                                                val updated=chatMessages.toMutableList();if(updated.isNotEmpty())updated[updated.lastIndex]=displayPrompt to "Attachment error: ${e.message?:"unsupported file"}"
                                                chatMessages=updated;if(!privateMode)saveChatHistory(context,chatMessages);taskStatus="Attachment processing failed";mode=5
                                            }}
                                        }
                                    }
                                }
                            },enabled=!chatBusy&&(chatDraft.isNotBlank()||chatAttachments.isNotEmpty())){
                                if(chatBusy)CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp) else Text("SEND")
                            }
                        }
                        if(localEditSummary.isNotBlank())Text(localEditSummary,color=cyan,fontSize=10.sp,modifier=Modifier.fillMaxWidth().background(panel,RoundedCornerShape(8.dp)).padding(8.dp))
                        if(VideoEditor.isExportRunning()) OutlinedButton(onClick={VideoEditor.cancelCurrentExport()},modifier=Modifier.fillMaxWidth()){Text("CANCEL CURRENT EXPORT")}
                        if(pendingEditExport){
                            Text("EDIT PLAN READY · export has not started",color=green,fontSize=10.sp)
                            Button(onClick={
                                val confirmedProject=editProject
                                pendingEditExport=false
                                localEditSummary += "\nExport started after your confirmation."
                                onExportProject(confirmedProject){result->localEditSummary=if(result.isSuccess)localEditSummary+"\nExport complete." else localEditSummary+"\nExport failed: "+(result.exceptionOrNull()?.message?:"unknown error")}
                            },modifier=Modifier.fillMaxWidth()){Text("CONFIRM & EXPORT")}
                            OutlinedButton(onClick={pendingEditExport=false;localEditSummary += "\nExport cancelled; project remains editable."},modifier=Modifier.fillMaxWidth()){Text("CANCEL EXPORT")}
                        }
                        if(chatBusy)Text(if(localEditInProgress)"JARVIS is analysing the reference and preparing CapCut steps locally…" else "JARVIS is processing the request and contacting the real cloud brain…",color=muted,fontSize=10.sp)
                    } }
                    "EDIT"->VideoEditorScreen(
                        editProject=editProject,
                        onUpdateProject={next->updateEditProject(next)},
                        onPickVideo=onPickVideo,
                        onPickOverlayVideo=onPickOverlayVideo,
                        onPickSfx=onPickSfx,
                        onExportProject=onExportProject,
                        renderStatus=renderStatus,
                        canUndo=editUndoStack.isNotEmpty(),
                        onUndo={VideoEditUndoHistory.undo(editUndoStack.toList())?.let{snapshot->editUndoStack.clear();editUndoStack.addAll(snapshot.remainingHistory);editProject=snapshot.project;editProjectStore.save(editProject)}},
                        onSaveProject={editProjectStore.save(editProject);taskStatus="Edit project autosaved locally"},
                        pendingSrtImport=pendingSrtImport,
                        srtStatus=srtStatus,
                        onImportSrt={index,durationMs->srtImportSegmentIndex=index;srtImportSegmentDurationMs=durationMs;importSrtLauncher.launch(arrayOf("application/x-subrip","text/plain","application/octet-stream"))},
                        onExportSrt={index->
                            val captions=editProject.segments.getOrNull(index)?.timedCaptions.orEmpty()
                            if(captions.isEmpty())srtStatus="Selected clip has no captions to export."
                            else{pendingSrtExportCaptions=captions;exportSrtLauncher.launch("jarvis-clip-${index+1}.srt")}
                        },
                        onConfirmSrtImport={
                            val pending=pendingSrtImport
                            if(pending==null){srtStatus="No pending SRT import."}else{
                                val index=pending.first
                                val current=editProject.segments.getOrNull(index)
                                if(current==null||current.uri!=pending.second)srtStatus="Selected clip changed or no longer exists; project unchanged." else runCatching{
                                    val merged=com.kingston.jarvis.media.SubtitleSrtCodec.merge(current.timedCaptions,pending.third)
                                    val updated=editProject.segments.toMutableList();updated[index]=current.copy(timedCaptions=merged)
                                    updateEditProject(editProject.copy(segments=updated))
                                    srtStatus="Imported ${pending.third.size} cue(s) into clip ${index+1}; existing captions preserved."
                                }.onFailure{srtStatus="Could not apply SRT · ${it.message?:"invalid captions"}"}
                            }
                            pendingSrtImport=null
                        },
                        onCancelSrtImport={pendingSrtImport=null;srtStatus="SRT import cancelled; project unchanged."},
                        onBack={tab="WORKSPACE"}
                    )
                    "MEMORY"->com.kingston.jarvis.ui.LocalMemoryScreen(privateMode=privateMode,onBack={tab="WORKSPACE"})
                    "VOICE"->VoiceScreen { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        Text("GEMINI LIVE VOICE",color=cyan,fontSize=18.sp)
                        Text("SELECTED · GEMINI LIVE · ta-IN",color=green,fontSize=12.sp)
                        Text("Tamil, Tanglish and English use the same authenticated Gemini Live voice session.",color=muted,fontSize=11.sp)
                        Text("Status: $voiceEngineStatus",color=muted,fontSize=10.sp)
                        OutlinedButton(onClick={
                            geminiLive.speak("வணக்கம். Hello. Naan JARVIS. Your app is ready.",
                                onFirstAudio={updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live speaking"}},
                                onComplete={updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live ready"}},
                                onFallback={reason->updateVoiceStatusOnMain{voiceEngineStatus="Gemini Live error · $reason"}})
                        },modifier=Modifier.fillMaxWidth()){Text("TEST GEMINI LIVE VOICE · TAMIL + ENGLISH")}
                        Text("English words stay in English; Tamil and Tanglish are sent as written. No local voice fallback or second English-only voice is selected.",color=muted,fontSize=10.sp)
                        Text("Tamil STT: ${voice.tamilStt().message}",color=muted,fontSize=10.sp)
                        Text("Gemini Live needs an authenticated cloud session. Errors are shown; no local TTS fallback is used.",color=green,fontSize=10.sp)
                    } }
                    "TASKS"->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        TextButton(onClick={tab="WORKSPACE"}){Text("← WORKSPACE",color=cyan)}
                        Text("TASK CONTROL · OFFLINE LIST",color=cyan,fontSize=18.sp)
                        Text("SOURCE · $taskSource",color=green,fontSize=10.sp)
                        Text(task.ifBlank{"No task submitted"},color=Color.White,fontSize=13.sp)
                        Text("STATUS · $taskStatus",color=muted,fontSize=11.sp)
                        Text("PLANNER STEPS",color=cyan,fontSize=12.sp)
                        taskPlan.forEachIndexed{i,step->Text("${i+1}. $step",color=Color.White,fontSize=11.sp)}
                        OutlinedButton(onClick={if(taskPlan.isNotEmpty()){val additions=taskPlan.map{BrainTask(title=it)};updateBrainTasks(brainTasks+additions);taskStatus="${additions.size} plan step(s) saved locally"}},modifier=Modifier.fillMaxWidth(),enabled=taskPlan.isNotEmpty()){Text("SAVE PLAN AS LOCAL TASKS")}
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(muted.copy(alpha=.25f)))
                        Text("MY TASKS · ${brainTasks.count{!it.done}} OPEN / ${brainTasks.size} TOTAL",color=cyan,fontSize=12.sp)
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            OutlinedTextField(value=taskDraft,onValueChange={taskDraft=it},modifier=Modifier.weight(1f),label={Text("Add a task")},singleLine=true)
                            Button(onClick={val title=taskDraft.trim();if(title.isNotBlank()){updateBrainTasks(listOf(BrainTask(title=title))+brainTasks);taskDraft=""}},enabled=taskDraft.isNotBlank()){Text("ADD")}
                        }
                        brainTasks.forEach{savedTask->
                            Row(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(8.dp)).padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                                Checkbox(checked=savedTask.done,onCheckedChange={done->updateBrainTasks(brainTasks.map{if(it.id==savedTask.id)it.copy(done=done)else it})})
                                Text(savedTask.title,color=if(savedTask.done)muted else Color.White,fontSize=11.sp,modifier=Modifier.weight(1f))
                                TextButton(onClick={updateBrainTasks(brainTasks.filterNot{it.id==savedTask.id})}){Text("DELETE",color=Color(0xFFFF9B9B),fontSize=9.sp)}
                            }
                        }
                        Text("Tasks are stored locally and work offline. Planner output is a suggested checklist only; JARVIS does not claim to have executed the steps.",color=muted,fontSize=10.sp)
                    }
                    "KNOWLEDGE"->KnowledgeReviewScreen(context,"guest",false,onClose={tab="WORKSPACE"})
                    "REEL_STUDIO"->com.kingston.jarvis.ui.ReelStudioScreen(privateMode=privateMode,onOpenNews={tab="DAILY_NEWS"},onOpenEditor={tab="EDIT"},onBack={tab="WORKSPACE"})
                    "SELF_IMPROVEMENT"->com.kingston.jarvis.ui.DailySelfImprovementScreen(privateMode=privateMode,onBack={tab="WORKSPACE"})
                    "DAILY_TOOLS"->com.kingston.jarvis.ui.DailyToolsScreen(privateMode=privateMode,onBack={tab="WORKSPACE"})
                    "DAILY_NEWS"->com.kingston.jarvis.ui.DailyNewsScreen(privateMode=privateMode,onBack={tab="WORKSPACE"})
                    "WORKSPACE"->WorkspaceScreen { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        Text("WORKSPACE",color=cyan,fontSize=20.sp,modifier=Modifier.testTag("workspace-screen-title"))
                        OutlinedButton(onClick={tab="KNOWLEDGE"},modifier=Modifier.fillMaxWidth()){Text("KNOWLEDGE REVIEW · SOURCE APPROVAL")}
                        OutlinedButton(onClick={tab="REEL_STUDIO"},modifier=Modifier.fillMaxWidth()){Text("OPEN REEL STUDIO")}
                        OutlinedButton(onClick={tab="CHAT";chatDraft="Prepare a non-destructive local edit plan for my selected source clips. Do not export until I explicitly confirm."},modifier=Modifier.fillMaxWidth()){Text("OPEN EDITING BRAIN")}
                        OutlinedButton(onClick={tab="SELF_IMPROVEMENT"},modifier=Modifier.fillMaxWidth()){Text("DAILY SELF-IMPROVEMENT")}
                        OutlinedButton(onClick={tab="DAILY_TOOLS"},modifier=Modifier.fillMaxWidth()){Text("ALARMS · REMINDERS · CALENDAR")}
                        OutlinedButton(onClick={tab="DAILY_NEWS"},modifier=Modifier.fillMaxWidth()){Text("DAILY NEWS · BACKGROUND RESEARCH")}
                        OutlinedButton(onClick={tab="SEARCH"},modifier=Modifier.fillMaxWidth()){Text("RESEARCH · PUBLIC SOURCES")}
                        Text("Private files stored on this device.",color=muted,fontSize=11.sp)
                        Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(12.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            Text("FILES",color=cyan,fontSize=13.sp)
                            Text(if(workspaceFolderStatus==WorkspaceFolderStore.Status.CHOSEN)"Using: $workspaceFolderName" else workspaceFolderStatus.name.replace('_',' '),color=muted,fontSize=10.sp)
                            if(pendingWorkspaceFolderName.isNotBlank()){
                                Text("Using: $pendingWorkspaceFolderName",color=Color.White,fontSize=11.sp)
                                Button(onClick={if(WorkspaceFolderStore.confirmPending(context)){refreshWorkspaceFolder();workspaceFileStatus="Folder confirmed. Files are limited to this folder."}else{refreshWorkspaceFolder();workspaceFileStatus="Folder permission unavailable. Choose it again."}},modifier=Modifier.fillMaxWidth()){Text("USE THIS FOLDER")}
                            }
                            Button(onClick=onPickWorkspaceFolder,modifier=Modifier.fillMaxWidth()){Text(if(workspaceFolderName.isBlank()&&pendingWorkspaceFolderName.isBlank())"CHOOSE FOLDER" else "CHANGE FOLDER")}
                            Button(onClick={tab="FILES"},modifier=Modifier.fillMaxWidth()){Text("OPEN FILES")}
                        }
                    } }
                    "FILES"->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)){
                        TextButton(onClick={tab="WORKSPACE"}){Text("← WORKSPACE",color=cyan)}
                        Text("WORKSPACE FILES · ON DEVICE",color=cyan,fontSize=18.sp)
                        Text("JARVIS lists and opens files only inside the folder you choose. It does not scan other phone storage.",color=muted,fontSize=10.sp)
                        if(pendingWorkspaceFolderName.isNotBlank()){
                            Text("Using: $pendingWorkspaceFolderName",color=Color.White,fontSize=11.sp)
                            Button(onClick={if(WorkspaceFolderStore.confirmPending(context)){refreshWorkspaceFolder();workspaceFileStatus="Folder confirmed."}else{refreshWorkspaceFolder();workspaceFileStatus="Could not confirm folder access."}},modifier=Modifier.fillMaxWidth()){Text("USE THIS FOLDER")}
                        }
                        Button(onClick=onPickWorkspaceFolder,modifier=Modifier.fillMaxWidth()){
                            Text(if(workspaceFolderName.isBlank()&&pendingWorkspaceFolderName.isBlank())"CHOOSE FOLDER" else "CHANGE FOLDER")
                        }
                        Text(workspaceFileStatus,color=muted,fontSize=10.sp)
                        when(workspaceFolderStatus){
                            WorkspaceFolderStore.Status.NONE_CHOSEN->Text("No folder chosen. Choose a folder to list its files.",color=muted,fontSize=11.sp)
                            WorkspaceFolderStore.Status.PERMISSION_LOST->Text("Folder permission was lost. Choose the folder again.",color=Color(0xFFFFC36A),fontSize=11.sp)
                            WorkspaceFolderStore.Status.FOLDER_DELETED->Text("The chosen folder no longer exists. Choose another folder.",color=Color(0xFFFFC36A),fontSize=11.sp)
                            WorkspaceFolderStore.Status.CHOSEN->{
                                Text("Using: $workspaceFolderName",color=green,fontSize=11.sp)
                                if(workspaceTreeFiles.isEmpty())Text("No files in this folder.",color=muted,fontSize=11.sp)
                                workspaceTreeFiles.forEach{file->
                                    Row(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(9.dp)).padding(9.dp),verticalAlignment=Alignment.CenterVertically){
                                        Column(Modifier.weight(1f)){
                                            Text(file.name.orEmpty(),color=Color.White,fontSize=11.sp)
                                            Text("${(file.length()/1024).coerceAtLeast(0)} KB · selected folder",color=muted,fontSize=9.sp)
                                        }
                                        TextButton(onClick={if(!WorkspaceFolderStore.openFile(context,file))workspaceFileStatus="No app can open this file."}){Text("OPEN",color=cyan,fontSize=9.sp)}
                                        TextButton(onClick={pendingWorkspaceDelete=file}){Text("DELETE",color=Color(0xFFFF9B9B),fontSize=9.sp)}
                                    }
                                }
                            }
                        }
                    }
                    "NEURON_USAGE"->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        TextButton(onClick={tab="SET"}){Text("← SETTINGS",color=cyan)}
                        Text("NEURON USAGE",color=cyan,fontSize=22.sp)
                        Text("Shared daily cloud budget · account-scoped usage.",color=muted,fontSize=11.sp)
                        Text(neuronUsageSummary,color=Color.White,fontSize=13.sp)
                        OutlinedButton(onClick={
                            if(authenticated){neuronUsageSummary="Refreshing…";cloud.loadNeuronUsage{ok,summary->main.post{neuronUsageSummary=if(ok)summary else "Unavailable · $summary"}}}
                            else neuronUsageSummary="Sign in to view cloud Neuron usage."
                        },modifier=Modifier.fillMaxWidth()){Text("REFRESH USAGE")}
                    }
                    "PERMISSIONS"->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        TextButton(onClick={tab="SET"}){Text("← SETTINGS",color=cyan)}
                        Text("APP PERMISSIONS",color=cyan,fontSize=20.sp,modifier=Modifier.semantics { heading() })
                        Text("Android controls each permission. JARVIS reads the real grant state and refreshes it when this screen resumes; tapping a button never marks a permission as granted.",color=muted,fontSize=10.sp)
                        Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text("MICROPHONE · ${if(micPermissionGranted)"ALLOWED" else "NOT ALLOWED"}",color=if(micPermissionGranted)green else Color(0xFFFFC36A),fontSize=12.sp)
                            if(!micPermissionGranted)Button(onClick={if(micPermissionAsked)context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+context.packageName)))else{micPermissionAsked=true;permissionPrefs.edit().putBoolean("microphone_asked",true).apply();micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)}},modifier=Modifier.fillMaxWidth()){Text("ALLOW MICROPHONE")}
                        }
                        Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text("NOTIFICATIONS · ${if(notificationPermissionGranted)"ALLOWED" else "NOT ALLOWED"}",color=if(notificationPermissionGranted)green else Color(0xFFFFC36A),fontSize=12.sp)
                            Button(onClick={if(Build.VERSION.SDK_INT>=33&&!notificationPermissionGranted&&!notificationPermissionAsked){notificationPermissionAsked=true;permissionPrefs.edit().putBoolean("notifications_asked",true).apply();notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)}else context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,context.packageName))},modifier=Modifier.fillMaxWidth()){Text(if(notificationPermissionGranted)"OPEN NOTIFICATION SETTINGS" else "ALLOW NOTIFICATIONS")}
                        }
                        Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text("ACCESSIBILITY SERVICE · ${if(accessibilityEnabled)"ENABLED" else "NOT ENABLED"}",color=if(accessibilityEnabled)green else Color(0xFFFFC36A),fontSize=12.sp)
                            Button(onClick={context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))},modifier=Modifier.fillMaxWidth()){Text(if(accessibilityEnabled)"REVIEW ACCESSIBILITY SETTINGS" else "ALLOW ACCESSIBILITY")}
                        }
                        Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text("MODIFY SYSTEM SETTINGS · ${if(writeSettingsGranted)"ALLOWED" else "NOT ALLOWED"}",color=if(writeSettingsGranted)green else Color(0xFFFFC36A),fontSize=12.sp)
                            Text("Optional: brightness voice commands mattum indha access use pannum.",color=muted,fontSize=10.sp)
                            Button(onClick={context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+context.packageName)))},modifier=Modifier.fillMaxWidth()){Text(if(writeSettingsGranted)"REVIEW SYSTEM SETTINGS" else "ALLOW SYSTEM SETTINGS")}
                        }
                        Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text("CONTACTS · ${if(contactsPermissionGranted)"ALLOWED" else "NOT ALLOWED"} · OPTIONAL",color=if(contactsPermissionGranted)green else Color(0xFFFFC36A),fontSize=12.sp)
                            Text("Only contact lookup feature-ku thevai. Core Live Voice / Cursor-ku thevai illai.",color=muted,fontSize=10.sp)
                            Button(onClick={context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+context.packageName)))},modifier=Modifier.fillMaxWidth()){Text("OPEN CONTACT PERMISSION SETTINGS")}
                        }
                        Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text("BACKGROUND BATTERY · ${if(batteryOptimizationIgnored)"UNRESTRICTED" else "OPTIMIZATION ACTIVE"} · OPTIONAL",color=if(batteryOptimizationIgnored)green else Color(0xFFFFC36A),fontSize=12.sp)
                            Text("Long-running Live reliability improve panna optional setting. Android permission grant-nu idhai count panna maattom.",color=muted,fontSize=10.sp)
                            Button(onClick={com.kingston.jarvis.control.VoiceSetupWizard.openSettings(context,com.kingston.jarvis.control.VoiceSetupWizard.steps(context).first{it.id=="battery"})},modifier=Modifier.fillMaxWidth()){Text("OPEN BATTERY SETTINGS")}
                        }
                        Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text("CURSOR OVERLAY · ${if(accessibilityEnabled)"ACCESSIBILITY OVERLAY READY" else "ACCESSIBILITY REQUIRED"}",color=if(accessibilityEnabled)green else Color(0xFFFFC36A),fontSize=12.sp)
                            Text("JARVIS cursor TYPE_ACCESSIBILITY_OVERLAY use pannum. Separate Display-over-other-apps permission thevai illai; Accessibility user Settings-la enable pannanum.",color=muted,fontSize=10.sp)
                        }
                        Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text("APK UPDATE INSTALL · ${if(installPermissionGranted)"ALLOWED" else "NOT ALLOWED"} · OPTIONAL",color=if(installPermissionGranted)green else Color(0xFFFFC36A),fontSize=12.sp)
                            Text("Only for JARVIS in-app APK updater. Android still shows its own install confirmation; JARVIS cannot silently install an APK.",color=muted,fontSize=10.sp)
                            Button(onClick={context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+context.packageName)))},modifier=Modifier.fillMaxWidth()){Text(if(installPermissionGranted)"REVIEW APK INSTALL ACCESS" else "OPEN APK INSTALL ACCESS SETTINGS")}
                        }
                        Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
                            Text("LIVE SCREEN SHARING · ${if(screenCaptureActive)"ACTIVE" else "ON DEMAND"}",color=if(screenCaptureActive)green else cyan,fontSize=12.sp)
                            Text("Android-oda per-session screen-share consent use pannum. Preview local device memory-la mattum irukkum; JARVIS indha service-la irundhu screen-ai cloud-ku auto-upload pannaadhu. Ongoing notification-la STOP control irukkum.",color=muted,fontSize=10.sp)
                            Text(screenCaptureStatus,color=if(screenCaptureActive)green else muted,fontSize=10.sp)
                            screenCaptureFrame?.let{frame->Image(bitmap=frame.asImageBitmap(),contentDescription="Live screen preview",modifier=Modifier.fillMaxWidth().heightIn(max=180.dp),contentScale=ContentScale.Fit)}
                            Button(onClick={if(screenCaptureActive)onStopScreenCapture() else onStartScreenCapture()},modifier=Modifier.fillMaxWidth()){Text(if(screenCaptureActive)"STOP LIVE SCREEN SHARING" else "START LIVE SCREEN SHARING")}
                            Text("LOCAL SCREEN UNDERSTANDING · Accessibility labels only. No screenshot/OCR/cloud upload.",color=muted,fontSize=10.sp)
                            Button(onClick={
                                val snapshot=com.kingston.jarvis.control.JarvisAccessibilityService.active?.captureAgentSnapshot()
                                val summary=com.kingston.jarvis.agent.ScreenUnderstandingPolicy.summarize(snapshot,privateMode)
                                localScreenSummary=summary?:"Could not capture a safe screen snapshot. Check Accessibility, Private Mode and protected-screen status."
                                if(summary!=null)com.kingston.jarvis.control.HologramOverlayService.publishVoiceAnswer(summary)
                            },enabled=accessibilityEnabled&&!privateMode,modifier=Modifier.fillMaxWidth()){Text("UNDERSTAND CURRENT SCREEN · LOCAL")}
                            if(privateMode)Text("Private Mode active · screen understanding is disabled.",color=Color(0xFFFFC36A),fontSize=10.sp)
                            localScreenSummary?.let{summary->
                                Text(summary,color=Color.White,fontSize=11.sp,lineHeight=15.sp)
                                TextButton(onClick={localScreenSummary=null;com.kingston.jarvis.control.HologramOverlayService.clearPublishedVoiceAnswer()}){Text("CLEAR SCREEN SUMMARY",color=muted,fontSize=9.sp)}
                            }
                        }
                        var pluginGrantRows by remember(cloud.currentUserNamespace()){mutableStateOf(com.kingston.jarvis.plugins.PluginConsentStore(context,cloud.currentUserNamespace()).grants())}
                        var pluginIdInput by remember(cloud.currentUserNamespace()){mutableStateOf("")}
                        var pluginScopesInput by remember(cloud.currentUserNamespace()){mutableStateOf("")}
                        var pluginConsentStatus by remember(cloud.currentUserNamespace()){mutableStateOf("No new plugin access is granted automatically.")}
                        Text("PLUGIN PERMISSION CENTER",color=cyan,fontSize=13.sp,modifier=Modifier.semantics { heading() })
                        OutlinedTextField(pluginIdInput,{pluginIdInput=it},Modifier.fillMaxWidth().semantics { contentDescription = "Connected plugin identifier" },label={Text("Connected plugin ID")},singleLine=true)
                        OutlinedTextField(pluginScopesInput,{pluginScopesInput=it},Modifier.fillMaxWidth().semantics { contentDescription = "Exact plugin permission scopes, separated by commas" },label={Text("Exact scopes · comma separated")},singleLine=true)
                        if(cloud.currentUserId()<=0L)Text("Sign in to manage account-scoped plugin permissions.",color=Color(0xFFFFC17A),fontSize=10.sp)
                        Button(onClick={val scopes=pluginScopesInput.split(',').map{it.trim()}.filter{it.isNotBlank()}.toSet();val ok=com.kingston.jarvis.plugins.PluginConsentStore(context,cloud.currentUserNamespace()).grant(pluginIdInput,scopes);pluginConsentStatus=if(ok)"Scoped consent saved for 30 days. Plugin calls must match these exact scopes." else "Grant rejected. Check plugin ID and scope names.";pluginGrantRows=com.kingston.jarvis.plugins.PluginConsentStore(context,cloud.currentUserNamespace()).grants()},modifier=Modifier.fillMaxWidth().semantics { contentDescription = "Grant the listed exact plugin scopes for 30 days" },enabled=cloud.currentUserId()>0L&&pluginIdInput.isNotBlank()&&pluginScopesInput.isNotBlank()){Text("GRANT SCOPED ACCESS · 30 DAYS")}
                        Text(pluginConsentStatus,color=muted,fontSize=10.sp,modifier=Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        Text("Each plugin must receive explicit, scoped, expiring consent. Revoking a grant blocks future calls and is written to the local audit log.",color=muted,fontSize=10.sp)
                        if(pluginGrantRows.isEmpty())Text("No plugin permissions granted. Plugins remain disabled until an explicit consent flow grants a scope.",color=muted,fontSize=11.sp)
                        pluginGrantRows.forEach{grant->Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text(grant.pluginId,color=Color.White,fontSize=12.sp)
                            Text("Scopes: ${grant.scopes.joinToString()} · ${if(grant.revoked)"REVOKED" else "EXPIRES ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(grant.expiresAtMs))}"}",color=muted,fontSize=10.sp)
                            Button(onClick={com.kingston.jarvis.plugins.PluginConsentStore(context,cloud.currentUserNamespace()).revoke(grant.pluginId);pluginGrantRows=com.kingston.jarvis.plugins.PluginConsentStore(context,cloud.currentUserNamespace()).grants()},modifier=Modifier.fillMaxWidth().semantics { contentDescription = "Revoke plugin access for ${grant.pluginId}" },enabled=!grant.revoked&&cloud.currentUserId()>0L){Text("REVOKE PLUGIN ACCESS")}
                        }}
                        val recentPluginAudit=com.kingston.jarvis.plugins.PluginConsentStore(context,cloud.currentUserNamespace()).audit().takeLast(5).asReversed()
                        Text("PLUGIN AUDIT · ${com.kingston.jarvis.plugins.PluginConsentStore(context,cloud.currentUserNamespace()).audit().size} recent events retained",color=cyan,fontSize=10.sp)
                        recentPluginAudit.forEach{event->Text("${event.action} · ${event.pluginId} · ${event.scope} · ${if(event.allowed)"ALLOWED" else "DENIED"}",color=muted,fontSize=9.sp)}
                        Text("Return here after changing an Android setting. Status is re-read from Android; JARVIS never fakes a grant. Required for Live: Microphone + Accessibility. Notifications enable panna visible background STOP control kidaikkum.",color=muted,fontSize=10.sp)
                    }
                    "DIAGNOSTICS"->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)){
                        TextButton(onClick={advancedSettingsOpen=true;tab="SET"}){Text("← ADVANCED SETTINGS",color=cyan)}
                        Text("DIAGNOSTICS",color=cyan,fontSize=20.sp,modifier=Modifier.semantics { heading() })
                        OutlinedButton(onClick={if(!testConnectionBusy){testConnectionBusy=true;testConnectionStatus="Checking /health + authenticated profile…";cloud.testConnection{ok,result->main.post{testConnectionBusy=false;testConnectionStatus=result;logVoiceEvent("connection_test",if(ok)"OK · $result" else result)}}}},modifier=Modifier.fillMaxWidth(),enabled=!testConnectionBusy){Text(if(testConnectionBusy)"TESTING CONNECTION…" else "TEST CONNECTION")}
                        Text("Test connection: $testConnectionStatus",color=muted,fontSize=10.sp)
                        TextButton(onClick={val clipboard=context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager;clipboard.setPrimaryClip(android.content.ClipData.newPlainText("JARVIS voice diagnostics",LiveDiagnosticsLog.snapshot()))}){Text("COPY LAST 200 EVENTS",color=cyan,fontSize=10.sp)}
                        Text(diagnosticsText.takeLast(6000).ifBlank{"No voice events recorded yet."},color=muted,fontSize=8.sp)
                        Text("Connection: $connectionStatus\nSpeech recognition: Gemini Live input transcription\nMicrophone: $micStepStatus\nSpeech recognition: $sttStepStatus\nBrain: $brainStepStatus\nVoice output: $voiceOutputStatus\nAudio: $audioOutputStatus\nCloud RTT: ${cloudRoundTripMs?.let{"$it ms"}?:"not measured"} · Worker model: ${cloudWorkerMs?.let{"$it ms"}?:"not reported"}\nLocal command: ${localCommandLatencyMs?.let{"$it ms"}?:"not used"}\nRender: $renderStatus",color=muted,fontSize=9.sp)
                        Text("LIVE device performance · NEEDS-USER-TEST",color=cyan,fontSize=11.sp)
                        Text("Orb FPS: ${if(fps>0) "$fps FPS · ${"%.1f".format(frameMs)} ms/frame" else "waiting for live render"}\nMic-end → first audio write: ${ttsFirstAudioMs?.let{"$it ms"}?:"not measured on this device"}\nCloud RTT: ${cloudRoundTripMs?.let{"$it ms"}?:"not measured"} · Worker: ${cloudWorkerMs?.let{"$it ms"}?:"not reported"}\nLIVE stages: $liveStageTimings",color=muted,fontSize=9.sp)
                        TextButton(onClick={orbView?.resetFrameSamples()}){Text("RESET FPS SAMPLE RECORDING",color=cyan,fontSize=9.sp)}
                    }
                    "DEBUGLOG"->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        TextButton(onClick={tab="SET"}){Text("← SETTINGS",color=cyan)}
                        Text("DEBUG LOG",color=cyan,fontSize=20.sp)
                        Text("On-device Live voice events · newest events appear automatically. No ADB required.",color=muted,fontSize=10.sp)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            OutlinedButton(onClick={diagnosticsText=LiveDiagnosticsLog.snapshot()},modifier=Modifier.weight(1f)){Text("REFRESH")}
                            OutlinedButton(onClick={val clipboard=context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager;clipboard.setPrimaryClip(android.content.ClipData.newPlainText("JARVIS Debug log",LiveDiagnosticsLog.snapshot()))},modifier=Modifier.weight(1f)){Text("COPY LOG")}
                        }
                        Text(diagnosticsText.takeLast(12000).ifBlank{"No voice events recorded yet. Start Live microphone to capture events."},color=Color.White,fontSize=10.sp)
                    }
                    "SET"->{
                        if(!advancedSettingsOpen) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).animateContentSize(),verticalArrangement=Arrangement.spacedBy(12.dp)){
                            Text("SETTINGS",color=cyan,fontSize=22.sp,modifier=Modifier.semantics { heading() })
                            Text(if(authenticated)"Cloud account · signed in" else "Cloud account · signed out",color=muted,fontSize=10.sp)
                            if(!authenticated) OutlinedButton(onClick={tab="LOGIN"},modifier=Modifier.fillMaxWidth()){Text("SIGN IN TO CLOUD BRAIN")}
                            OutlinedButton(onClick={tab="NEURON_USAGE"},modifier=Modifier.fillMaxWidth()){Text("NEURON USAGE  →")}
                            OutlinedButton(onClick={tab="PERMISSIONS"},modifier=Modifier.fillMaxWidth()){Text("ANDROID PERMISSIONS  →")}
                            Text("VOICE · GEMINI LIVE · ta-IN",color=cyan,fontSize=13.sp)
                            Text("Status: $voiceEngineStatus",color=muted,fontSize=10.sp)
                            OutlinedButton(onClick={tab="DEBUGLOG"},modifier=Modifier.fillMaxWidth()){Text("DEBUG LOG  →")}
                            Text("THEME",color=cyan,fontSize=13.sp)
                            SettingChoice("Appearance",themeChoice){themeChoice=if(themeChoice=="Dark")"Deep Space" else "Dark";settingsPrefs.edit().putString("theme",themeChoice).apply()}
                            Text("ANIMATION",color=cyan,fontSize=13.sp)
                            SettingChoice("Animation level",animationChoice){animationChoice=when(animationChoice){"High"->"Balanced";"Balanced"->"Low";else->"High"};settingsPrefs.edit().putString("animation",animationChoice).apply();orbView?.setQualityLevel(when(animationChoice){"Low"->0;"Balanced"->1;else->2})}
                            Text("LIVE CURSOR",color=cyan,fontSize=13.sp)
                            SettingToggle("Automatic action cursor","Show when Live starts; animate to tap, type, scroll and swipe targets. Requires JARVIS Accessibility permission.",liveCursorEnabled){enabled->liveCursorEnabled=enabled;settingsPrefs.edit().putBoolean("live_cursor_enabled",enabled).apply();com.kingston.jarvis.control.JarvisAccessibilityService.active?.setLiveCursorActive(liveSessionActive&&enabled)}
                            Text("PRIVACY",color=cyan,fontSize=13.sp)
                            SettingToggle("Private mode","Keep new chat history off on this device.",privateMode){privateMode=it;settingsPrefs.edit().putBoolean("private_mode",it).apply();if(it){searchStore.setEnabled(false);NightSearchScheduler.disable(context);ApprovedDatasetScheduler.stop(context);com.kingston.jarvis.search.DailyNewsScheduler.disable(context);com.kingston.jarvis.control.WatchLearnStore.stop(context);localScreenSummary=null;com.kingston.jarvis.control.HologramOverlayService.clearPublishedVoiceAnswer()}else com.kingston.jarvis.search.DailyNewsScheduler.ensureScheduled(context)}
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick={advancedSettingsOpen=true},modifier=Modifier.fillMaxWidth()) { Text("ADVANCED SETTINGS  →") }
                        } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).animateContentSize(),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            TextButton(onClick={advancedSettingsOpen=false}){Text("← SETTINGS",color=cyan)}
                        Text("ADVANCED SETTINGS",color=cyan,fontSize=20.sp,modifier=Modifier.semantics { heading() })
                        OutlinedButton(onClick={tab="DIAGNOSTICS"},modifier=Modifier.fillMaxWidth()){Text("OPEN DIAGNOSTICS  →")}
                        OutlinedButton(onClick={tab="DEBUGLOG"},modifier=Modifier.fillMaxWidth()){Text("OPEN DEBUG LOG  →")}
                        Text("Workspace",color=cyan,fontSize=14.sp)
                        OutlinedButton(onClick={tab="WORKSPACE"},modifier=Modifier.fillMaxWidth()){Text("OPEN WORKSPACE FILES")}
                        OutlinedButton(onClick={tab="PERMISSIONS"},modifier=Modifier.fillMaxWidth()){Text("MANAGE ALL APP PERMISSIONS") }
                        Text("Account",color=cyan,fontSize=14.sp)
                        Text(if(authenticated)"Signed in · cloud account active" else "Signed out",color=Color.White,fontSize=11.sp)
                        Text("Voice · Gemini Live · ta-IN",color=cyan,fontSize=14.sp)
                        Text("Voice status: $voiceEngineStatus",color=muted,fontSize=9.sp)
                        Text("Live end-of-speech pause · ${"%.1f".format(livePauseSeconds)} s",color=cyan,fontSize=12.sp)
                        Slider(
                            value=livePauseSeconds,
                            onValueChange={value->
                                livePauseSeconds=com.kingston.jarvis.voice.VoiceActivityGate.quantizePauseSeconds(value)
                                livePauseMs.set((livePauseSeconds*1000f).toLong())
                                voicePrefs.edit().putFloat("live_pause_seconds",livePauseSeconds).apply()
                            },
                            valueRange=0.5f..3.0f,
                            steps=9,
                            modifier=Modifier.fillMaxWidth().testTag("live-pause-slider")
                        )
                        Text("Default 0.8 s · 0.25 s slider steps · lower pause gives faster replies",color=muted,fontSize=9.sp)
                        Text("Tamil/Tanglish auto-correction · ON DEVICE · automatic backend active",color=green,fontSize=11.sp)
                        Text(com.kingston.jarvis.control.VoiceLearningStore.dailySummary(context)+" · stored on this phone only; no cloud sync or code edits",color=muted,fontSize=9.sp)
                        Text("Model",color=cyan,fontSize=14.sp)
                        SettingChoice("Inference mode",modelChoice){modelChoice=if(modelChoice=="Cloud")"Local (not ready)" else "Cloud";settingsPrefs.edit().putString("model",modelChoice).apply()}

                        Text("Hidden Search · voice only",color=cyan,fontSize=13.sp)
                        Text("Search: ‘search <topic>’ · Night mode: ‘night search on/off’ · Topics: ‘search topic add/remove <topic>’ · Morning: ‘morning search summary’ · Approval: ‘approve search’. Night collection only 10 PM–7 AM, charging + unmetered Wi-Fi + screen off + cool thermal state. Private Mode disables it.",color=muted,fontSize=10.sp)
                        OutlinedButton(onClick={tab="DAILY_NEWS"},modifier=Modifier.fillMaxWidth()){Text("DAILY NEWS SETTINGS  →")}
                        Text("Night Search: ${if(searchStore.enabled()&&!privateMode)"ON · pending ${searchStore.pendingCount()}" else "OFF"} · ${searchItems.size} latest live results",color=muted,fontSize=9.sp)
                        Text("Background Live",color=cyan,fontSize=13.sp)
                        Text("Android Settings → Apps → JARVIS → Battery: allow background activity where available. Allow notifications. Menu names vary by Android version and manufacturer; the persistent Live notification provides STOP.",color=muted,fontSize=10.sp)
                        Text("JARVIS blocks protected/restricted apps and credential screens. Calls, messages, posts, deletes, purchases and shares require user confirmation.",color=muted,fontSize=9.sp)
                        Text("App updater",color=cyan,fontSize=14.sp)
                        Button(onClick={checkForAppUpdates()},enabled=!updateBusy&&!updateDownloadBusy,modifier=Modifier.fillMaxWidth()) { if(updateBusy||updateDownloadBusy)CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp) else Text("CHECK FOR UPDATES") }
                        Text("$updateStatus",color=muted,fontSize=9.sp)
                        if(verifiedUpdateFile!=null) {
                            Button(onClick={runCatching{updateStatus=appUpdateManager.installOrRequestPermission(verifiedUpdateFile!!)}.onFailure{updateStatus=it.message?: "Could not start Android installer."}},modifier=Modifier.fillMaxWidth()) { Text("INSTALL JARVIS UPDATE") }
                            Text("Verified APK ready · existing app data and settings stay in place.",color=green,fontSize=9.sp)
                        }
                        Text("Automatic check every 6 hours. APK checksum, package name, version and permanent JARVIS signing certificate are verified before Android installer opens.",color=muted,fontSize=9.sp)
                        Button(onClick={checkForRemoteContentUpdates()},enabled=!remoteContentBusy,modifier=Modifier.fillMaxWidth()) { if(remoteContentBusy)CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp) else Text("CHECK REMOTE FEATURE UPDATES") }
                        Text(remoteContentStatus,color=muted,fontSize=9.sp)
                        Text("Remote data/feature packs apply inside this installed app. Native Kotlin/Android source changes still require a signed APK update.",color=muted,fontSize=9.sp)
                        Text("Password security",color=cyan,fontSize=14.sp)
                        OutlinedTextField(value=currentPassword,onValueChange={currentPassword=it},modifier=Modifier.fillMaxWidth(),label={Text("Current password")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
                        OutlinedTextField(value=newPassword,onValueChange={newPassword=it},modifier=Modifier.fillMaxWidth(),label={Text("New password · 10+ characters")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
                        Button(onClick={passwordBusy=true;cloud.changePassword(currentPassword,newPassword){ok,message->main.post{passwordBusy=false;passwordStatus=message;if(ok){currentPassword="";newPassword=""}}}},enabled=authenticated&&!passwordBusy&&currentPassword.isNotBlank()&&newPassword.length>=10,modifier=Modifier.fillMaxWidth()){if(passwordBusy)CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp)else Text("CHANGE PASSWORD")}
                        Text("$passwordStatus\nForgot-password email delivery is BLOCKED until a verified free-tier sender/domain is configured. No email is sent.",color=muted,fontSize=9.sp)
                        Text("Private crash reports",color=cyan,fontSize=14.sp)
                        Text("$crashReportStatus\nCrash details stay in app-private storage. Nothing uploads automatically; the Worker redacts contact details, credentials and URLs again.",color=muted,fontSize=9.sp)
                        if(pendingCrashReport!=null){
                            Button(onClick={showCrashSendConfirm=true},enabled=authenticated&&!crashBusy,modifier=Modifier.fillMaxWidth()){if(crashBusy)CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp)else Text("SEND REDACTED CRASH REPORT")}
                            OutlinedButton(onClick={showCrashDeleteConfirm=true},modifier=Modifier.fillMaxWidth()){Text("DELETE LOCAL CRASH REPORT")}
                        }
                        if(cloud.isAdmin()){
                            Text("ADMIN CLOUD TOOLS",color=cyan,fontSize=14.sp)
                            Button(onClick={auditBusy=true;auditStatus="Running…";cloud.runSecurityAudit{ok,result->main.post{auditBusy=false;auditStatus=if(ok)result else "Audit failed · $result"}}},enabled=!auditBusy,modifier=Modifier.fillMaxWidth()){if(auditBusy)CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp)else Text("RUN SECURITY AUDIT")}
                            Text(auditStatus,color=muted,fontSize=9.sp)
                            Button(onClick={createLocalBackup.launch("JARVIS-backup-v1.json")},modifier=Modifier.fillMaxWidth()){Text("CREATE LOCAL BACKUP")}
                            Button(onClick={openLocalBackup.launch(arrayOf("application/json","text/json"))},modifier=Modifier.fillMaxWidth()){Text("RESTORE LOCAL BACKUP")}
                            Text(backupStatus,color=muted,fontSize=9.sp)
                            Button(onClick={showBackupConfirm=true},enabled=!backupBusy,modifier=Modifier.fillMaxWidth()){if(backupBusy)CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp)else Text("EXPORT CLOUD BACKUP")}
                            AdminInvitePanel(cloud=cloud)
                            AdminCrashReportsPanel(cloud=cloud)
                        }
                        Text("THIRD-PARTY AI · LOCKED",color=cyan,fontSize=13.sp)
                        Text("API Key Vault is preserved but hidden. Third-party AI remains disabled; Kingston approval is required before exposing or changing this vault.",color=muted,fontSize=10.sp)
                        Text("About",color=cyan,fontSize=14.sp)
                        Text("JARVIS ${com.kingston.jarvis.BuildConfig.VERSION_NAME} · versionCode ${com.kingston.jarvis.BuildConfig.VERSION_CODE} · build ${com.kingston.jarvis.BuildConfig.BUILD_NUMBER} · Cloud-first Android assistant",color=muted,fontSize=10.sp)
                        Button(onClick={if(cloud.setEndpoint(endpoint)){verifyBusy=true;connectionStatus="CHECKING CLOUD CONNECTION…";cloud.check{ok,s->main.post{verifyBusy=false;connectionStatus=s;cloudStatus=if(ok)"CLOUD CONNECTED" else "CONNECTION ERROR"}}}else connectionStatus="INVALID ENDPOINT · HTTPS required"},modifier=Modifier.fillMaxWidth(),enabled=!verifyBusy){if(verifyBusy)CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp);else Text("VERIFY CLOUD CONNECTION")}
                        if(authenticated)OutlinedButton(onClick={stopVoiceSession();cloud.logout();authenticated=false;tab="LIVE";cloudStatus="SIGNED OUT";reply="Signed out from Cloud Brain."},modifier=Modifier.fillMaxWidth()){Text("SIGN OUT")}
                        }
                    }
                    else->Column(Modifier.fillMaxSize().padding(bottom=8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Text("CLOUD BRAIN CONNECTION",color=cyan,fontSize=18.sp)
                        Text("Cloud-first · Cloudflare Workers AI + D1. The app never invents offline replies.",color=muted,fontSize=11.sp)
                        Text("ADVANCED",color=cyan,fontSize=14.sp)
                        OutlinedTextField(value=endpoint,onValueChange={endpoint=it},modifier=Modifier.fillMaxWidth(),label={Text("Cloud Brain URL")},singleLine=true)
                        Button(onClick={if(cloud.setEndpoint(endpoint)){verifyBusy=true;connectionStatus="CHECKING CLOUD CONNECTION…";cloud.check{ok,s->main.post{verifyBusy=false;connectionStatus=s;cloudStatus=if(ok)"CLOUD CONNECTED" else "CONNECTION ERROR"}}}else connectionStatus="INVALID ENDPOINT · HTTPS required"},modifier=Modifier.fillMaxWidth(),enabled=!verifyBusy){if(verifyBusy)CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp);else Text("VERIFY CLOUD CONNECTION")}
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(muted.copy(alpha=.25f)))
                        Text("ACCOUNT",color=cyan,fontSize=14.sp)
                        Text(if(authenticated)"Signed in to the cloud brain." else "Signed out.",color=muted,fontSize=11.sp)
                        if(authenticated)Button(onClick={stopVoiceSession();cloud.logout();authenticated=false;tab="LIVE";cloudStatus="SIGNED OUT";reply="Signed out from Cloud Brain."},modifier=Modifier.fillMaxWidth()){Text("SIGN OUT")}
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(muted.copy(alpha=.25f)))
                        Text("Banking/payment actions: BLOCKED",color=green,fontSize=11.sp)
                    }
                }
            }
            com.kingston.jarvis.ui.JarvisPrimaryNavigation(
                selectedTab=tab,
                onTabSelected={label->tab=label;mode=if(label=="LIVE")0 else if(label=="VOICE")1 else 0},
            )
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){Image(painterResource(R.drawable.kingston_logo),contentDescription="Kingston creator logo",modifier=Modifier.size(18.dp));Spacer(Modifier.width(5.dp));Text("Made by Kingston",color=muted,fontSize=10.sp)}
        }
    }
    pendingWorkspaceDelete?.let{file->
        AlertDialog(
            onDismissRequest={pendingWorkspaceDelete=null},
            title={Text("Delete this file?")},
            text={Text("Delete ${file.name.orEmpty()} from the selected folder? This cannot be undone.")},
            confirmButton={TextButton(onClick={val deleted=WorkspaceFolderStore.deleteFile(context,file.uri);pendingWorkspaceDelete=null;refreshWorkspaceFolder();workspaceFileStatus=if(deleted)"File deleted." else "File could not be deleted."}){Text("DELETE",color=Color(0xFFFF9B9B))}},
            dismissButton={TextButton(onClick={pendingWorkspaceDelete=null}){Text("CANCEL")}}
        )
    }
}


@Composable
private fun KnowledgeReviewScreen(context:android.content.Context,accountNamespace:String,authenticated:Boolean,onClose:()->Unit){
    val store=remember(context,accountNamespace){com.kingston.jarvis.brain.KnowledgeStagingStore(context,accountNamespace)}
    var title by remember(accountNamespace){mutableStateOf("")};var content by remember(accountNamespace){mutableStateOf("")};var sourceName by remember(accountNamespace){mutableStateOf("")};var sourceUrl by remember(accountNamespace){mutableStateOf("")};var licence by remember(accountNamespace){mutableStateOf("")}
    var pending by remember(accountNamespace){mutableStateOf(store.pending())};var status by remember(accountNamespace){mutableStateOf("Knowledge is staged locally; nothing is learned until you approve it.")}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Text("KNOWLEDGE REVIEW",color=cyan,fontSize=18.sp);TextButton(onClick=onClose){Text("CLOSE",color=cyan)}}
        Text("SOURCE + LICENCE REQUIRED · USER APPROVAL REQUIRED",color=muted,fontSize=10.sp)
        if(!authenticated)Text("Sign in first. Each account and cloud endpoint has a separate local knowledge queue.",color=Color(0xFFFFC17A),fontSize=10.sp)
        OutlinedTextField(title,{title=it},Modifier.fillMaxWidth(),label={Text("Knowledge title")},singleLine=true)
        OutlinedTextField(content,{content=it},Modifier.fillMaxWidth(),label={Text("Knowledge content")},minLines=3,maxLines=6)
        OutlinedTextField(sourceName,{sourceName=it},Modifier.fillMaxWidth(),label={Text("Source name")},singleLine=true)
        OutlinedTextField(sourceUrl,{sourceUrl=it},Modifier.fillMaxWidth(),label={Text("HTTPS source URL")},singleLine=true)
        OutlinedTextField(licence,{licence=it},Modifier.fillMaxWidth(),label={Text("Licence / permission")},singleLine=true)
        Button(onClick={val item=store.stage(title,content,sourceName,sourceUrl,licence);if(item==null)status="Could not stage: check content, HTTPS provenance and licence." else{status="Staged ${item.id.take(8)} · SHA-256 recorded · pending approval";title="";content="";sourceName="";sourceUrl="";licence="";pending=store.pending()}},modifier=Modifier.fillMaxWidth(),enabled=authenticated){Text("STAGE FOR REVIEW")}
        Text(status,color=muted,fontSize=11.sp)
        Text("PENDING APPROVAL · ${pending.size}",color=cyan,fontSize=13.sp)
        pending.forEach{item->Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(12.dp)).border(1.dp,cyan.copy(alpha=.25f),RoundedCornerShape(12.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(item.title,color=Color.White,fontSize=14.sp);Text("${item.sourceName} · ${item.licence}",color=muted,fontSize=10.sp);Text(item.sourceUrl,color=cyan,fontSize=9.sp,maxLines=2);Text("SHA-256 ${item.contentSha256.take(16)}…",color=muted,fontSize=9.sp)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Button(onClick={status=if(store.approve(item.id))"Approved; available to knowledge consumers." else "Approval failed; item unchanged.";pending=store.pending()},enabled=authenticated){Text("APPROVE")};OutlinedButton(onClick={status=if(store.reject(item.id))"Rejected; excluded from approved knowledge." else "Reject failed.";pending=store.pending()},enabled=authenticated){Text("REJECT")}}
        }}
        Button(onClick={val clipboard=context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager;clipboard.setPrimaryClip(android.content.ClipData.newPlainText("JARVIS approved knowledge",store.exportApproved()));status="Approved knowledge export copied. Pending/rejected entries excluded."},modifier=Modifier.fillMaxWidth(),enabled=authenticated){Text("EXPORT APPROVED KNOWLEDGE ONLY")}
        Text("Approved: ${store.approved().size} · Rejected entries can be cleared from local review storage.",color=muted,fontSize=10.sp)
    }
}

@Composable
private fun VideoEditorScreen(
    editProject:VideoEditProject,
    onUpdateProject:(VideoEditProject)->Unit,
    onPickVideo:()->Unit,
    onPickOverlayVideo:()->Unit,
    onPickSfx:()->Unit,
    onExportProject:(VideoEditProject,(Result<VideoExportResult>)->Unit)->Unit,
    renderStatus:String,
    canUndo:Boolean,
    onUndo:()->Unit,
    onSaveProject:()->Unit,
    pendingSrtImport:Triple<Int,Uri,List<TimedCaption>>?,
    srtStatus:String,
    onImportSrt:(Int,Long?)->Unit,
    onExportSrt:(Int)->Unit,
    onConfirmSrtImport:()->Unit,
    onCancelSrtImport:()->Unit,
    onBack:()->Unit
){
    val context=androidx.compose.ui.platform.LocalContext.current
    val scope=androidx.compose.runtime.rememberCoroutineScope()
    val firstPreviewUri=editProject.segments.firstOrNull()?.uri
    var meeshoPrompt by remember{mutableStateOf("")}
    var lastExportUri by remember{mutableStateOf<Uri?>(null)}
    var editorMessage by remember{mutableStateOf("")}
    var backgroundRenderStatus by remember{mutableStateOf("No background render queued")}
    LaunchedEffect(Unit){
        while(true){
            val work=withContext(Dispatchers.IO){runCatching{androidx.work.WorkManager.getInstance(context).getWorkInfosForUniqueWork(com.kingston.jarvis.media.VideoRenderWorker.UNIQUE_NAME).get().firstOrNull()}.getOrNull()}
            if(work!=null){
                backgroundRenderStatus=when(work.state){
                    androidx.work.WorkInfo.State.ENQUEUED->"Queued · waiting for render worker"
                    androidx.work.WorkInfo.State.RUNNING->work.progress.getString("status")?:"Rendering in background"
                    androidx.work.WorkInfo.State.SUCCEEDED->"Background export completed · ${work.outputData.getString("output")?:"output path unavailable"}"
                    androidx.work.WorkInfo.State.FAILED->"Background export failed · ${work.outputData.getString("error")?:"unknown error"}"
                    androidx.work.WorkInfo.State.CANCELLED->"Background export cancelled"
                    else->work.state.name
                }
            }
            delay(1000L)
        }
    }
    var exportOverride by remember{mutableStateOf(VideoExportOverrideStore.get(context))}
    var detectedExportChoice by remember{mutableStateOf<VideoExportChoice?>(null)}
    var detectedCapabilities by remember{mutableStateOf<DeviceVideoCapabilities?>(null)}
    var sourceAnalysis by remember(firstPreviewUri){mutableStateOf<VideoStyleProfile?>(null)}
    var sourceAnalysisStatus by remember(firstPreviewUri){mutableStateOf("")}
    var analysisRequest by remember(firstPreviewUri){mutableIntStateOf(0)}
    LaunchedEffect(analysisRequest,firstPreviewUri) {
        val uri=firstPreviewUri
        if(analysisRequest>0 && uri!=null){
            sourceAnalysisStatus="Analyzing source frames and audio locally…"
            val result=withContext(Dispatchers.IO){runCatching{ReferenceVideoAnalyzer(context).analyze(uri)}}
            sourceAnalysis=result.getOrNull()
            sourceAnalysisStatus=result.fold({"Analysis ready · ${it.shots.size} shots · ${it.transitions.size} scene boundaries"},{"Analysis failed · ${it.message?:"unknown error"}"})
        }
    }
    LaunchedEffect(exportOverride,editProject.aspectRatio) {
        val detected = withContext(Dispatchers.IO) { runCatching { VideoExportPolicy.detect(context) }.getOrNull() }
        detectedCapabilities = detected
        detectedExportChoice = detected?.let { runCatching { VideoExportPolicy.choose(it,editProject.aspectRatio,exportOverride) }.getOrNull() }
    }
    var previewPlayheadMs by remember(firstPreviewUri){mutableLongStateOf(0L)}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        pendingSrtImport?.let{pending->androidx.compose.material3.AlertDialog(
            onDismissRequest=onCancelSrtImport,
            title={Text("ADD SRT CAPTIONS TO CLIP ${pending.first+1}?")},
            text={Text("${pending.third.size} clip-local subtitle cue(s) are ready. Existing captions will be preserved and duplicates removed. Apply this edit?")},
            confirmButton={TextButton(onClick=onConfirmSrtImport){Text("ADD CAPTIONS")}},
            dismissButton={TextButton(onClick=onCancelSrtImport){Text("CANCEL")}}
        )}
        TextButton(onClick=onBack){Text("← WORKSPACE",color=cyan)}
        Text("VIDEO WORKBENCH · ADAPTIVE EXPORT",color=cyan,fontSize=18.sp)
        Text("SRT · $srtStatus",color=muted,fontSize=9.sp)
        Text("EXECUTABLE VFX GRAPH · ${editProject.vfxGraphs.size} graph(s)",color=cyan,fontSize=10.sp)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            OutlinedButton(onClick={onUpdateProject(editProject.copy(vfxGraphs=editProject.vfxGraphs+VfxGraph(listOf(VfxNode("in",VfxNodeType.INPUT),VfxNode("grade",VfxNodeType.COLOR,listOf("in"),mapOf("saturation" to 12f,"lightness" to 2f)),VfxNode("out",VfxNodeType.OUTPUT,listOf("grade"))),"out")))},modifier=Modifier.weight(1f),enabled=editProject.vfxGraphs.size<8){Text("ADD COLOR GRAPH")}
            OutlinedButton(onClick={onUpdateProject(editProject.copy(vfxGraphs=editProject.vfxGraphs+VfxGraph(listOf(VfxNode("in",VfxNodeType.INPUT),VfxNode("transform",VfxNodeType.TRANSFORM,listOf("in"),mapOf("scale" to 1.08f,"x" to 0f,"y" to 0f)),VfxNode("out",VfxNodeType.OUTPUT,listOf("transform"))),"out")))},modifier=Modifier.weight(1f),enabled=editProject.vfxGraphs.size<8){Text("ADD TRANSFORM")}
            OutlinedButton(onClick={onUpdateProject(editProject.copy(vfxGraphs=editProject.vfxGraphs.dropLast(1)))},modifier=Modifier.weight(1f),enabled=editProject.vfxGraphs.isNotEmpty()){Text("REMOVE LAST")}
        }
        val existingBlurNode=editProject.vfxGraphs.firstOrNull{graph->graph.nodes.any{it.type==VfxNodeType.BLUR}}?.nodes?.firstOrNull{it.type==VfxNodeType.BLUR}
        OutlinedButton(onClick={onUpdateProject(editProject.copy(vfxGraphs=editProject.vfxGraphs+VfxGraphRuntime.blurGraph()))},modifier=Modifier.fillMaxWidth(),enabled=existingBlurNode==null&&editProject.vfxGraphs.size<8){Text("ADD GAUSSIAN BLUR · EXPORT")}
        if(existingBlurNode!=null){
            Text("Gaussian blur · ${"%.1f".format(VfxGraphRuntime.normalizedBlurSigma(existingBlurNode.parameters["sigma"]?:4f))} px sigma",color=Color.White,fontSize=10.sp)
            Slider(value=VfxGraphRuntime.normalizedBlurSigma(existingBlurNode.parameters["sigma"]?:4f),valueRange=0.5f..16f,onValueChange={sigma->onUpdateProject(editProject.copy(vfxGraphs=VfxGraphRuntime.withBlur(editProject.vfxGraphs,sigma)))})
            OutlinedButton(onClick={onUpdateProject(editProject.copy(vfxGraphs=VfxGraphRuntime.withoutBlur(editProject.vfxGraphs)))},modifier=Modifier.fillMaxWidth()){Text("REMOVE BLUR")}
        }
        Text("VFX graphs apply during export; live preview parity is not available yet.",color=muted,fontSize=9.sp)
        editProject.vfxGraphs.forEachIndexed{index,graph->Text("Graph ${index+1}: ${graph.nodes.joinToString(" → "){it.type.name}} · ${VfxGraphRuntime.exportability(graph)?:"EXPORT READY"}",color=muted,fontSize=9.sp)}
        Text("APP COMPATIBILITY · NOT DEVICE-VERIFIED",color=cyan,fontSize=10.sp)
        com.kingston.jarvis.media.AppCompatibilityPolicy.defaultMatrix().forEach{entry->Text("${entry.packageName} · ${entry.workflow} · ${entry.status.name}",color=muted,fontSize=9.sp)}
        OutlinedButton(onClick={backgroundRenderStatus="Checking background render queue…";scope.launch(Dispatchers.IO){val outcome=runCatching{com.kingston.jarvis.media.VideoRenderWorker.enqueue(context,editProject)};withContext(Dispatchers.Main){backgroundRenderStatus=when{outcome.isFailure->"Could not queue isolated render · ${outcome.exceptionOrNull()?.message?:"error"}";outcome.getOrNull()==true->"Queued · isolated render process will recover after process restart";else->"A background render is already queued or running; existing project was preserved."}}}},modifier=Modifier.fillMaxWidth(),enabled=editProject.segments.isNotEmpty()&&!backgroundRenderStatus.startsWith("Checking")&&!backgroundRenderStatus.startsWith("Queued")&&!backgroundRenderStatus.startsWith("Rendering")){Text("QUEUE BACKGROUND RENDER")}
        if(backgroundRenderStatus.startsWith("Queued")||backgroundRenderStatus.startsWith("Rendering")) OutlinedButton(onClick={com.kingston.jarvis.media.VideoRenderWorker.cancel(context);backgroundRenderStatus="Cancelling isolated render…"},modifier=Modifier.fillMaxWidth()){Text("CANCEL BACKGROUND RENDER")}
        Text(backgroundRenderStatus,color=muted,fontSize=10.sp)
        Text("Device codec detection · automatic quality · local autosave + undo",color=muted,fontSize=10.sp)
        Text("Export quality override",color=Color.White,fontSize=10.sp)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(2.dp)) {
            listOf(VideoExportPolicy.AUTO to "AUTO",VideoExportPolicy.FULL_HD_30 to "1080p30",VideoExportPolicy.FULL_HD_60 to "1080p60",VideoExportPolicy.HD_30 to "720p30").forEach { (value,label) ->
                TextButton(onClick={exportOverride=value;VideoExportOverrideStore.set(context,value)},modifier=Modifier.weight(1f)) { Text(label,color=if(exportOverride==value)cyan else muted,fontSize=9.sp) }
            }
        }
        if(Build.VERSION.SDK_INT<29) Text("This Android version does not expose hardware-codec flags; Media3 uses the platform encoder selector.",color=muted,fontSize=9.sp)
        detectedCapabilities?.let { caps ->
            val largest = (caps.h264Encoders + caps.hevcEncoders).maxByOrNull { it.maxWidth.toLong()*it.maxHeight }
            val largestDecoder = caps.videoDecoders.maxByOrNull { it.maxWidth.toLong()*it.maxHeight }
            Text("Codec inventory: ${caps.h264Encoders.count{it.hardware==true}} known hardware H.264 encoders · ${caps.hevcEncoders.count{it.hardware==true}} known hardware HEVC encoders · ${caps.h264Decoders.count{it.hardware==true}} known H.264 decoders · ${caps.hevcDecoders.count{it.hardware==true}} known HEVC decoders · RAM class ${caps.memoryClassMb} MiB",color=muted,fontSize=9.sp)
            if(largest!=null)Text("Reported encoder maximum: ${largest.maxWidth}×${largest.maxHeight} · max 1080p ${largest.maxFps1080}fps · max any-size ${largest.maxFps}fps",color=muted,fontSize=9.sp)
            if(largestDecoder!=null)Text("Reported decoder maximum: ${largestDecoder.maxWidth}×${largestDecoder.maxHeight} · up to ${largestDecoder.maxFps}fps",color=muted,fontSize=9.sp)
        }
        detectedExportChoice?.let { choice -> Text("Selected: ${choice.width}×${choice.height} · ${choice.fps}fps · ${if(choice.mime==android.media.MediaFormat.MIMETYPE_VIDEO_HEVC)"HEVC" else "H.264"} · ${when(choice.preferredHardware){true->"hardware preferred";false->"software fallback";null->"platform selector"}} · ${if(choice.weakDevice)"conservative device profile" else "full device profile"}",color=cyan,fontSize=10.sp) }
        if(VideoExportJournal(context).needsRecovery() && editProject.segments.isNotEmpty() && !VideoEditor.isExportRunning()) {
            Text(VideoExportJournal(context).recoveryMessage().orEmpty(),color=Color(0xFFFFC66D),fontSize=10.sp)
            OutlinedButton(onClick={onExportProject(editProject){result->editorMessage=if(result.isSuccess)"Recovered export completed." else "Resume failed: ${result.exceptionOrNull()?.message?:"unknown error"}"}},modifier=Modifier.fillMaxWidth()){Text("RESUME INTERRUPTED EXPORT · RESTART FROM BEGINNING")}
        }
        if(renderStatus.contains("Rendering",true) && VideoEditor.isExportRunning()) OutlinedButton(onClick={VideoEditor::cancelCurrentExport},modifier=Modifier.fillMaxWidth()){Text("CANCEL EXPORT") }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            Button(onClick=onPickVideo,modifier=Modifier.weight(1f)){Text("MAIN CLIPS",fontSize=10.sp)}
            OutlinedButton(onClick=onPickOverlayVideo,modifier=Modifier.weight(1f)){Text("ADD VIDEO TRACK",fontSize=10.sp)}
            OutlinedButton(onClick=onPickSfx,modifier=Modifier.weight(1f)){Text("ADD SFX",fontSize=10.sp)}
        }
        Text("${editProject.segments.size} main clip(s) · ${editProject.videoTracks.size} parallel overlay video track(s) · ${AudioTrackPlanner.effectiveTracks(editProject).size} SFX audio track(s) · source audio ${if(editProject.muteSourceAudio||editProject.meeshoMode)"muted" else "kept"}",color=Color.White,fontSize=11.sp)
        editProject.segments.firstOrNull()?.let{segment->
            OutlinedButton(onClick={analysisRequest++},modifier=Modifier.fillMaxWidth(),enabled=analysisRequest==0 || !sourceAnalysisStatus.startsWith("Analyzing") ){Text("ANALYZE SOURCE · SCENES + BEATS")}
            if(sourceAnalysisStatus.isNotBlank())Text(sourceAnalysisStatus,color=if(sourceAnalysis!=null)cyan else muted,fontSize=10.sp)
            sourceAnalysis?.let{profile->
                Text("Detected ${profile.shots.size} shots · ${profile.transitions.size} boundaries · ${profile.audio.bpm?.let{"%.1f BPM".format(it)}?:"BPM not confident"} · beat confidence ${"%.2f".format(profile.audio.confidence)}",color=Color.White,fontSize=10.sp)
                Text("Cut candidates: ${profile.shots.drop(1).take(12).joinToString { "${it.startMs}ms" }.ifBlank { "none" }}",color=muted,fontSize=9.sp)
                profile.audio.bpm?.takeIf{profile.audio.confidence>=0.12f}?.let{bpm->OutlinedButton(onClick={onUpdateProject(editProject.copy(beatBpm=bpm))},modifier=Modifier.fillMaxWidth()){Text("USE DETECTED BPM · ${"%.1f".format(bpm)}")}}
                Text("QUALITY REVIEW · advisory only · source files are never changed",color=cyan,fontSize=9.sp)
                if(profile.qualityFlags.isEmpty())Text("No blur/repeated-frame candidates detected; this is not proof that every frame is sharp or unique.",color=muted,fontSize=9.sp)
                profile.qualityFlags.take(8).forEach{flag->Text("${flag.kind.replace('_',' ')} · ${flag.startMs}–${flag.endMs} ms · confidence ${"%.2f".format(flag.confidence)}",color=Color(0xFFFFC66D),fontSize=9.sp)}
                profile.limitations.take(6).forEach{Text("• $it",color=muted,fontSize=9.sp)}
            }
            Text("FULL TIMELINE PREVIEW · ${editProject.segments.size} clips · cuts / captions / transition motion",color=cyan,fontSize=9.sp)
            HardwareVideoTimelinePreview(editProject.segments,editProject.meeshoMode||editProject.muteSourceAudio,onPositionChanged={index,position->if(index==0)previewPlayheadMs=segment.startMs+position})
        }
        val audioTracksForEditing=AudioTrackPlanner.effectiveTracks(editProject)
        if(audioTracksForEditing.any{it.soloed}){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text("SOLO ACTIVE · EXPORT ONLY",color=cyan,fontSize=9.sp,modifier=Modifier.weight(1f))
                TextButton(onClick={val tracks=AudioTrackPlanner.effectiveTracks(editProject).map{it.copy(soloed=false)};onUpdateProject(editProject.copy(audioTracks=tracks,sfxUris=tracks.flatMap{it.clips}))}){Text("CLEAR SOLO",color=cyan,fontSize=9.sp)}
            }
        }
        Text("AUDIO EXPORT MIX · MUTE always wins · multiple SOLO tracks play together · preview mix not claimed",color=cyan,fontSize=9.sp)
        audioTracksForEditing.forEachIndexed{trackIndex,track->
            Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(8.dp)).padding(8.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text("${track.name} · ${track.clips.size} clip(s) · parallel from start",color=Color.White,fontSize=10.sp,modifier=Modifier.weight(1f))
                    TextButton(onClick={val remaining=AudioTrackPlanner.effectiveTracks(editProject).filterIndexed{index,_->index!=trackIndex};onUpdateProject(editProject.copy(audioTracks=remaining,sfxUris=remaining.flatMap{it.clips}))}){Text("REMOVE",color=cyan,fontSize=9.sp)}
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedButton(onClick={
                        val tracks=AudioTrackPlanner.effectiveTracks(editProject).toMutableList()
                        tracks[trackIndex]=track.copy(muted=!track.muted)
                        onUpdateProject(editProject.copy(audioTracks=tracks,sfxUris=tracks.flatMap{it.clips}))
                    },modifier=Modifier.weight(1f)){
                        Text(if(track.muted)"UNMUTE" else "MUTE",color=if(track.muted)Color(0xFFFFC36A) else cyan,fontSize=9.sp)
                    }
                    OutlinedButton(onClick={
                        val tracks=AudioTrackPlanner.effectiveTracks(editProject).toMutableList()
                        tracks[trackIndex]=track.copy(soloed=!track.soloed)
                        onUpdateProject(editProject.copy(audioTracks=tracks,sfxUris=tracks.flatMap{it.clips}))
                    },modifier=Modifier.weight(1f)){
                        Text(if(track.soloed)"SOLO ON" else "SOLO",color=if(track.soloed)Color(0xFF72E6C1) else cyan,fontSize=9.sp)
                    }
                }
                val gain=AudioTrackPlanner.normalizedGain(track.gain)
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text("TRACK VOLUME",color=cyan,fontSize=9.sp)
                    Spacer(Modifier.weight(1f))
                    Text("${(gain*100).toInt()}%",color=Color.White,fontSize=9.sp)
                }
                Slider(value=gain,onValueChange={value->
                    val tracks=AudioTrackPlanner.effectiveTracks(editProject).toMutableList()
                    tracks[trackIndex]=track.copy(gain=AudioTrackPlanner.normalizedGain(value))
                    onUpdateProject(editProject.copy(audioTracks=tracks,sfxUris=tracks.flatMap{it.clips}))
                },valueRange=0f..1f)
                val pan=AudioTrackPlanner.normalizedPan(track.pan)
                Text("STEREO BALANCE · ${when{pan < -0.01f -> "LEFT ${(kotlin.math.abs(pan)*100).toInt()}%";pan > 0.01f -> "RIGHT ${(pan*100).toInt()}%";else -> "CENTER"}}",color=cyan,fontSize=9.sp)
                Slider(value=pan,onValueChange={value->
                    val tracks=AudioTrackPlanner.effectiveTracks(editProject).toMutableList()
                    tracks[trackIndex]=track.copy(pan=AudioTrackPlanner.normalizedPan(value))
                    onUpdateProject(editProject.copy(audioTracks=tracks,sfxUris=tracks.flatMap{it.clips}))
                },valueRange=-1f..1f,steps=39)
                Text("Mono sources remain centered · export balance only; live preview mix is not wired.",color=muted,fontSize=8.sp)
                Text("PER-CLIP FADE IN · ${com.kingston.jarvis.media.AudioEnvelopePlanner.boundedFadeMs(track.fadeInMs)} ms",color=muted,fontSize=9.sp)
                Slider(value=com.kingston.jarvis.media.AudioEnvelopePlanner.boundedFadeMs(track.fadeInMs).toFloat(),onValueChange={value->
                    val tracks=AudioTrackPlanner.effectiveTracks(editProject).toMutableList()
                    tracks[trackIndex]=track.copy(fadeInMs=com.kingston.jarvis.media.AudioEnvelopePlanner.boundedFadeMs(value.toLong()))
                    onUpdateProject(editProject.copy(audioTracks=tracks,sfxUris=tracks.flatMap{it.clips}))
                },valueRange=0f..5_000f,steps=49)
                Text("PER-CLIP FADE OUT · ${com.kingston.jarvis.media.AudioEnvelopePlanner.boundedFadeMs(track.fadeOutMs)} ms",color=muted,fontSize=9.sp)
                Slider(value=com.kingston.jarvis.media.AudioEnvelopePlanner.boundedFadeMs(track.fadeOutMs).toFloat(),onValueChange={value->
                    val tracks=AudioTrackPlanner.effectiveTracks(editProject).toMutableList()
                    tracks[trackIndex]=track.copy(fadeOutMs=com.kingston.jarvis.media.AudioEnvelopePlanner.boundedFadeMs(value.toLong()))
                    onUpdateProject(editProject.copy(audioTracks=tracks,sfxUris=tracks.flatMap{it.clips}))
                },valueRange=0f..5_000f,steps=49)
            }
        }
        editProject.videoTracks.forEachIndexed{trackIndex,track->
            VideoTrackEditorCard(track=track,onUpdate={changed->val tracks=editProject.videoTracks.toMutableList();tracks[trackIndex]=changed;onUpdateProject(editProject.copy(videoTracks=tracks))},onRemove={onUpdateProject(editProject.copy(videoTracks=editProject.videoTracks.filterIndexed{index,_->index!=trackIndex}))})
        }
        editProject.segments.forEachIndexed{index,segment->
            VideoClipEditorCard(
                index=index,segment=segment,editProject=editProject,onUpdateProject=onUpdateProject,
                onSplit={playhead->VideoTimelineEditor.splitAtPlayhead(editProject,index,playhead)?.let(onUpdateProject)},
                onMoveUp={VideoTimelineEditor.reorder(editProject,index,index-1)?.let(onUpdateProject)},
                onMoveDown={VideoTimelineEditor.reorder(editProject,index,index+1)?.let(onUpdateProject)},
                canMoveUp=index>0,canMoveDown=index<editProject.segments.lastIndex,
                playheadMsOverride=if(index==0)previewPlayheadMs else null,
                onImportSrt={duration->onImportSrt(index,duration)},
                onExportSrt={onExportSrt(index)}
            )
        }
        VideoEditorGlobalSettings(project=editProject,onUpdateProject=onUpdateProject,canUndo=canUndo,onUndo=onUndo,onSaveProject=onSaveProject)
        Button(onClick={
            val products=editProject.segments.map{MeeshoProduct(it.productName,it.priceBadge,it.suppliedDetails)}
            if(products.isEmpty()||products.any{it.name.isBlank()||it.price.isBlank()})meeshoPrompt="Add a product name and supplied price to every clip before generating the Meesho prompt."
            else meeshoPrompt=runCatching{MeeshoReelPromptBuilder.build(products)}.getOrElse{it.message?:"Prompt generation failed."}
        },modifier=Modifier.fillMaxWidth(),enabled=editProject.segments.isNotEmpty()){Text("BUILD MEESHO VIDEO PROMPT")}
        if(meeshoPrompt.isNotBlank()){
            Text(meeshoPrompt,color=Color.White,fontSize=9.sp,modifier=Modifier.fillMaxWidth().background(panel,RoundedCornerShape(8.dp)).padding(8.dp))
            OutlinedButton(onClick={val clipboard=context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager;clipboard.setPrimaryClip(android.content.ClipData.newPlainText("JARVIS Meesho reel prompt",meeshoPrompt));editorMessage="Meesho prompt copied"},modifier=Modifier.fillMaxWidth()){Text("COPY PROMPT")}
        }
        if(editProject.meeshoMode&&editProject.segments.any{it.productName.isBlank()||it.priceBadge.isBlank()})Text("Enter a supplied product name and price for every clip before exporting a Meesho reel.",color=cyan,fontSize=10.sp)
        Button(onClick={onExportProject(editProject){result->lastExportUri=if(result.isSuccess)result.getOrNull()?.mediaStoreUri else null;editorMessage=if(result.isSuccess)"Export complete · Share is ready" else "Export failed · ${result.exceptionOrNull()?.message?:"unknown error"}"}},modifier=Modifier.fillMaxWidth(),enabled=editProject.segments.isNotEmpty()&&(!editProject.meeshoMode||editProject.segments.all{it.productName.isNotBlank()&&it.priceBadge.isNotBlank()}) ){Text("EXPORT ADAPTIVE-QUALITY REEL")}
        if(lastExportUri!=null)OutlinedButton(onClick={
            val share=Intent(Intent.ACTION_SEND).apply{type="video/mp4";putExtra(Intent.EXTRA_STREAM,lastExportUri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)}
            context.startActivity(Intent.createChooser(share,"Share JARVIS video"))
        },modifier=Modifier.fillMaxWidth()){Text("SHARE EXPORTED VIDEO · MANUAL TAP")}
        if(editorMessage.isNotBlank())Text(editorMessage,color=green,fontSize=10.sp)
        Text("Render: $renderStatus",color=Color.White,fontSize=10.sp)
        Text("Implemented: multi-clip preview; Media3 transitions; animated captions; clip-local SRT import/export; reusable motion-graphics templates (cinematic title, kinetic title, lower third, callout, HUD label and end card); trim, speed/transform keyframes, HSL grade, overlays, autosave and undo. Export uses the same timeline.",color=muted,fontSize=10.sp)
        Text("Remaining professional work: per-track fades/ducking and loudness QA; mask/chroma-key and background removal; object tracking; stabilization and denoise; advanced 2.5D/3D VFX worker; OCR/auto-captioning and word-level subtitle timing QA; full external editor automation. These are not yet production-ready.",color=muted,fontSize=10.sp)
        Text("Automatic codec selection checks available H.264/HEVC encoders, decoder capabilities, supported frame size/rate and device RAM. Export logs are stored only in app-private storage. Thermal or critical-memory conditions stop the render safely; resume restarts it from the beginning. Real-device codec choice, speed, thermal response and output compatibility remain NEEDS-USER-TEST.",color=cyan,fontSize=10.sp)
    }
}

@Composable
private fun VideoTrackEditorCard(track:VideoTrack,onUpdate:(VideoTrack)->Unit,onRemove:()->Unit){
    Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Text("${track.name} · ${track.segments.size} clip(s) · picture-in-picture",color=cyan,fontSize=10.sp,modifier=Modifier.weight(1f))
            TextButton(onClick=onRemove){Text("REMOVE",color=cyan,fontSize=9.sp)}
        }
        Text("Opacity · ${"%.0f".format(track.opacity*100)}%",color=Color.White,fontSize=10.sp)
        Slider(value=track.opacity.coerceIn(0.1f,1f),valueRange=0.1f..1f,onValueChange={onUpdate(track.copy(opacity=it))})
        Text("Overlay size · ${"%.0f".format(track.scale*100)}%",color=Color.White,fontSize=10.sp)
        Slider(value=track.scale.coerceIn(0.2f,1f),valueRange=0.2f..1f,onValueChange={onUpdate(track.copy(scale=it))})
        Text("Start offset · ${track.offsetMs} ms",color=Color.White,fontSize=10.sp)
        Slider(value=track.offsetMs.toFloat().coerceIn(0f,10_000f),valueRange=0f..10_000f,onValueChange={onUpdate(track.copy(offsetMs=it.toLong()))})
    }
}

@Composable
private fun VideoClipEditorCard(
    index:Int,segment:VideoSegment,editProject:VideoEditProject,onUpdateProject:(VideoEditProject)->Unit,
    onSplit:(Long)->Unit,onMoveUp:()->Unit,onMoveDown:()->Unit,canMoveUp:Boolean,canMoveDown:Boolean,playheadMsOverride:Long?,
    onImportSrt:(Long?)->Unit,onExportSrt:()->Unit
){
    val context=androidx.compose.ui.platform.LocalContext.current
    var clipDurationMs by remember(segment.uri){mutableStateOf<Long?>(null)}
    var playheadMs by remember(segment.uri,segment.startMs){mutableLongStateOf(segment.startMs+1000L)}
    LaunchedEffect(segment.uri){clipDurationMs=withContext(Dispatchers.IO){ReferenceVideoAnalyzer(context).durationMs(segment.uri)}}
    LaunchedEffect(clipDurationMs,segment.startMs,segment.endMs,playheadMs){
        val end=segment.endMs?:clipDurationMs
        if(end!=null&&end>segment.startMs+1L&&(playheadMs<=segment.startMs||playheadMs>=end))playheadMs=segment.startMs+(end-segment.startMs)/2L
    }
    val splitEnd=segment.endMs?:clipDurationMs
    val measuredDurationMs=(splitEnd?.minus(segment.startMs)?:0L).coerceAtLeast(0L)
    val activePlayheadMs=playheadMsOverride?:playheadMs
    Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(10.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
        Text("VIDEO CLIP ${index+1} · ${segment.uri.lastPathSegment?.takeLast(32)?:"Selected clip"}",color=cyan,fontSize=10.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically){
            OutlinedTextField(value=activePlayheadMs.toString(),onValueChange={value->if(playheadMsOverride==null)value.toLongOrNull()?.let{v->playheadMs=v.coerceAtLeast(0L)}},modifier=Modifier.weight(1f),label={Text(if(playheadMsOverride!=null)"Preview playhead ms" else "Playhead source ms")},singleLine=true,readOnly=playheadMsOverride!=null)
            Button(onClick={onSplit(activePlayheadMs)},enabled=splitEnd!=null&&activePlayheadMs>segment.startMs&&activePlayheadMs<splitEnd){Text("SPLIT")}
        }
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            OutlinedButton(onClick=onMoveUp,enabled=canMoveUp,modifier=Modifier.weight(1f)){Text("MOVE UP")}
            OutlinedButton(onClick=onMoveDown,enabled=canMoveDown,modifier=Modifier.weight(1f)){Text("MOVE DOWN")}
        }
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            OutlinedTextField(value=segment.startMs.toString(),onValueChange={value->value.toLongOrNull()?.let{ms->val updated=editProject.segments.toMutableList();updated[index]=segment.copy(startMs=ms.coerceAtLeast(0L));onUpdateProject(editProject.copy(segments=updated))}},modifier=Modifier.weight(1f),label={Text("Trim start ms")},singleLine=true)
            OutlinedTextField(value=segment.endMs?.toString()?:"",onValueChange={value->val updated=editProject.segments.toMutableList();updated[index]=segment.copy(endMs=value.toLongOrNull()?.takeIf{it>segment.startMs});onUpdateProject(editProject.copy(segments=updated))},modifier=Modifier.weight(1f),label={Text("Trim end ms")},singleLine=true)
        }
        OutlinedTextField(value=segment.productName,onValueChange={value->val updated=editProject.segments.toMutableList();updated[index]=segment.copy(productName=value);onUpdateProject(editProject.copy(segments=updated))},modifier=Modifier.fillMaxWidth(),label={Text("Product name (supplied only)")},singleLine=true)
        OutlinedTextField(value=segment.priceBadge,onValueChange={value->val updated=editProject.segments.toMutableList();updated[index]=segment.copy(priceBadge=value);onUpdateProject(editProject.copy(segments=updated))},modifier=Modifier.fillMaxWidth(),label={Text("Individual price badge")},singleLine=true)
        OutlinedTextField(value=segment.suppliedDetails,onValueChange={value->val updated=editProject.segments.toMutableList();updated[index]=segment.copy(suppliedDetails=value);onUpdateProject(editProject.copy(segments=updated))},modifier=Modifier.fillMaxWidth(),label={Text("Supplied product details · no invented claims")},singleLine=true)
        TextButton(onClick={val current=ClipMotionPlanner.presets.indexOf(segment.motionPreset).coerceAtLeast(0);val next=ClipMotionPlanner.presets[(current+1)%ClipMotionPlanner.presets.size];val updated=editProject.segments.toMutableList();updated[index]=segment.copy(motionPreset=next);onUpdateProject(editProject.copy(segments=updated))}){Text("CAMERA MOTION · ${segment.motionPreset}  ↻",color=cyan,fontSize=10.sp)}
        TextButton(onClick={
            val frames=if(segment.motionKeyframes.isEmpty())listOf(MotionKeyframe(0L,1f),MotionKeyframe(1000L,1.12f)) else segment.motionKeyframes+MotionKeyframe((segment.motionKeyframes.last().timeMs+1000L),segment.motionKeyframes.last().scale,segment.motionKeyframes.last().translateX,segment.motionKeyframes.last().translateY)
            val updated=editProject.segments.toMutableList();updated[index]=segment.copy(motionKeyframes=frames);onUpdateProject(editProject.copy(segments=updated))
        }){Text("ADD TRANSFORM KEYFRAME · ${segment.motionKeyframes.size}",color=cyan,fontSize=10.sp)}
        segment.motionKeyframes.forEachIndexed{keyIndex,keyframe->
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically){
                OutlinedTextField(value=keyframe.timeMs.toString(),onValueChange={v->v.toLongOrNull()?.let{time->val frames=segment.motionKeyframes.toMutableList();frames[keyIndex]=keyframe.copy(timeMs=time.coerceAtLeast(0L));val updated=editProject.segments.toMutableList();updated[index]=segment.copy(motionKeyframes=frames);onUpdateProject(editProject.copy(segments=updated))}},modifier=Modifier.weight(1f),label={Text("KF ms")},singleLine=true)
                OutlinedTextField(value="%.2f".format(keyframe.scale),onValueChange={v->v.toFloatOrNull()?.let{scale->val frames=segment.motionKeyframes.toMutableList();frames[keyIndex]=keyframe.copy(scale=scale.coerceIn(0.5f,2f));val updated=editProject.segments.toMutableList();updated[index]=segment.copy(motionKeyframes=frames);onUpdateProject(editProject.copy(segments=updated))}},modifier=Modifier.weight(1f),label={Text("Scale")},singleLine=true)
                TextButton(onClick={val frames=segment.motionKeyframes.toMutableList().apply{removeAt(keyIndex)};val updated=editProject.segments.toMutableList();updated[index]=segment.copy(motionKeyframes=frames);onUpdateProject(editProject.copy(segments=updated))}){Text("×",color=cyan)}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                OutlinedTextField(value="%.2f".format(keyframe.translateX),onValueChange={v->v.toFloatOrNull()?.let{x->val frames=segment.motionKeyframes.toMutableList();frames[keyIndex]=keyframe.copy(translateX=x.coerceIn(-0.5f,0.5f));val updated=editProject.segments.toMutableList();updated[index]=segment.copy(motionKeyframes=frames);onUpdateProject(editProject.copy(segments=updated))}},modifier=Modifier.weight(1f),label={Text("X offset")},singleLine=true)
                OutlinedTextField(value="%.2f".format(keyframe.translateY),onValueChange={v->v.toFloatOrNull()?.let{y->val frames=segment.motionKeyframes.toMutableList();frames[keyIndex]=keyframe.copy(translateY=y.coerceIn(-0.5f,0.5f));val updated=editProject.segments.toMutableList();updated[index]=segment.copy(motionKeyframes=frames);onUpdateProject(editProject.copy(segments=updated))}},modifier=Modifier.weight(1f),label={Text("Y offset")},singleLine=true)
            }
        }
        SettingToggle("Fade transition in / out","Fade from black at clip start and to black at clip end.",segment.transitionTypeIn=="FADE_BLACK"&&segment.transitionInMs>0L||segment.transitionTypeOut=="FADE_BLACK"&&segment.transitionOutMs>0L){enabled->
            val updated=editProject.segments.toMutableList();updated[index]=segment.copy(transitionInMs=if(enabled)500L else 0L,transitionOutMs=if(enabled)500L else 0L,transitionTypeIn="FADE_BLACK",transitionTypeOut="FADE_BLACK");onUpdateProject(editProject.copy(segments=updated))
        }
        if(index<editProject.segments.lastIndex){
            val types=listOf("CROSSFADE","ZOOM_IN","ZOOM_OUT","SWIPE_LEFT","SLIDE_UP","WHIP","FLASH","GLITCH","NONE")
            val current=segment.transitionTypeOut.takeIf{it in types}?:"NONE"
            TextButton(onClick={
                val next=types[(types.indexOf(current)+1)%types.size]
                val duration=if(next=="NONE")0L else 360L
                val updated=editProject.segments.toMutableList()
                updated[index]=segment.copy(transitionOutMs=duration,transitionTypeOut=next)
                updated[index+1]=updated[index+1].copy(transitionInMs=duration,transitionTypeIn=next)
                onUpdateProject(editProject.copy(segments=updated))
            }){Text("TRANSITION TO NEXT · ${segment.transitionTypeOut} · ${segment.transitionOutMs} ms ↻",color=cyan,fontSize=9.sp)}
            if(segment.transitionOutMs>0L)Slider(value=segment.transitionOutMs.toFloat().coerceIn(120f,1000f),onValueChange={duration->val updated=editProject.segments.toMutableList();updated[index]=segment.copy(transitionOutMs=duration.toLong());updated[index+1]=updated[index+1].copy(transitionInMs=duration.toLong());onUpdateProject(editProject.copy(segments=updated))},valueRange=120f..1000f)
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            OutlinedButton(onClick={onImportSrt(measuredDurationMs)},enabled=measuredDurationMs>0L,modifier=Modifier.weight(1f)){Text("IMPORT SRT",fontSize=9.sp)}
            OutlinedButton(onClick=onExportSrt,enabled=segment.timedCaptions.isNotEmpty(),modifier=Modifier.weight(1f)){Text("EXPORT SRT",fontSize=9.sp)}
        }
        TextButton(onClick={val updated=editProject.segments.toMutableList();updated[index]=segment.copy(timedCaptions=segment.timedCaptions+TimedCaption("Caption text",0L,2500L,"POP_BOUNCE"));onUpdateProject(editProject.copy(segments=updated))}){Text("ADD TIMED CAPTION · ${segment.timedCaptions.size}",color=cyan,fontSize=10.sp)}
        segment.timedCaptions.forEachIndexed{captionIndex,caption->
            TimedCaptionEditorCard(caption=caption,onUpdate={changed->val captions=segment.timedCaptions.toMutableList();captions[captionIndex]=changed;val updated=editProject.segments.toMutableList();updated[index]=segment.copy(timedCaptions=captions);onUpdateProject(editProject.copy(segments=updated))},onRemove={val captions=segment.timedCaptions.toMutableList().apply{removeAt(captionIndex)};val updated=editProject.segments.toMutableList();updated[index]=segment.copy(timedCaptions=captions);onUpdateProject(editProject.copy(segments=updated))})
        }
        OutlinedButton(onClick={
            val duration=measuredDurationMs
            if(duration>=3_000L){
                val title=segment.productName.takeIf{it.isNotBlank()}?:editProject.title.takeIf{it.isNotBlank()}?:"JARVIS"
                val callouts=segment.suppliedDetails.split(Regex("[,;|\\n]+" )).map{it.trim()}.filter{it.isNotBlank()}.take(5)
                val pack=MotionGraphicsTemplateLibrary.buildPack(title,callouts,duration,segment.suppliedDetails.takeIf{callouts.isEmpty()}.orEmpty())
                    .mapIndexed{graphicIndex,graphic->graphic.copy(id="auto-${index+1}-${graphicIndex+1}")}
                val updated=editProject.segments.toMutableList();updated[index]=segment.copy(motionGraphics=pack);onUpdateProject(editProject.copy(segments=updated))
            }
        },modifier=Modifier.fillMaxWidth(),enabled=measuredDurationMs>=3_000L){Text("ONE-TAP AUTO MOTION PACK · OPEN + CALLOUTS + END CARD",fontSize=9.sp)}
        TextButton(onClick={
            val templateId=MotionGraphicsTemplateLibrary.templateIds[segment.motionGraphics.size % MotionGraphicsTemplateLibrary.templateIds.size]
            val title=segment.productName.takeIf{it.isNotBlank()}?:editProject.title.takeIf{it.isNotBlank()}?:"JARVIS"
            val graphic=MotionGraphicsTemplateLibrary.create(templateId,title,segment.suppliedDetails,0L,2_500L).copy(id="$templateId-${segment.motionGraphics.size+1}")
            val updated=editProject.segments.toMutableList();updated[index]=segment.copy(motionGraphics=segment.motionGraphics+graphic);onUpdateProject(editProject.copy(segments=updated))
        },enabled=segment.motionGraphics.size<8){Text("ADD MOTION GRAPHIC TEMPLATE · ${segment.motionGraphics.size} / 8",color=cyan,fontSize=10.sp)}
        segment.motionGraphics.forEachIndexed{graphicIndex,graphic->
            MotionGraphicEditorCard(graphic=graphic,onUpdate={changed->val graphics=segment.motionGraphics.toMutableList();graphics[graphicIndex]=changed;val updated=editProject.segments.toMutableList();updated[index]=segment.copy(motionGraphics=graphics);onUpdateProject(editProject.copy(segments=updated))},onRemove={val graphics=segment.motionGraphics.toMutableList().apply{removeAt(graphicIndex)};val updated=editProject.segments.toMutableList();updated[index]=segment.copy(motionGraphics=graphics);onUpdateProject(editProject.copy(segments=updated))})
        }
    }
}

@Composable
private fun MotionGraphicEditorCard(graphic:MotionGraphic,onUpdate:(MotionGraphic)->Unit,onRemove:()->Unit){
    Column(Modifier.fillMaxWidth().background(Color(0xFF101E30),RoundedCornerShape(8.dp)).padding(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text("MOTION GRAPHIC · ${graphic.type} · ${graphic.animation}",color=cyan,fontSize=9.sp)
        OutlinedTextField(value=graphic.text,onValueChange={onUpdate(graphic.copy(text=it))},modifier=Modifier.fillMaxWidth(),label={Text("Graphic title")},singleLine=true)
        OutlinedTextField(value=graphic.subtitle,onValueChange={onUpdate(graphic.copy(subtitle=it))},modifier=Modifier.fillMaxWidth(),label={Text("Subtitle")},singleLine=true)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            OutlinedTextField(value=graphic.startMs.toString(),onValueChange={v->v.toLongOrNull()?.let{onUpdate(graphic.copy(startMs=it.coerceAtLeast(0L),endMs=graphic.endMs.coerceAtLeast(it+1L)))}},modifier=Modifier.weight(1f),label={Text("Start ms")},singleLine=true)
            OutlinedTextField(value=graphic.endMs.toString(),onValueChange={v->v.toLongOrNull()?.takeIf{it>graphic.startMs}?.let{onUpdate(graphic.copy(endMs=it))}},modifier=Modifier.weight(1f),label={Text("End ms")},singleLine=true)
        }
        Row(verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick={
                val animations=MotionGraphicsPlanner.supportedAnimations.toList().sorted()
                val current=animations.indexOf(graphic.animation.uppercase()).coerceAtLeast(0)
                onUpdate(graphic.copy(animation=animations[(current+1)%animations.size]))
            }){Text("ANIMATION · ${graphic.animation} ↻",color=cyan,fontSize=9.sp)}
            TextButton(onClick=onRemove){Text("REMOVE",color=cyan,fontSize=9.sp)}
        }
        Text("SIZE · ${"%.1f".format(graphic.fontScale)}×",color=muted,fontSize=9.sp)
        Slider(value=graphic.fontScale.coerceIn(0.4f,2.5f),onValueChange={onUpdate(graphic.copy(fontScale=it))},valueRange=0.4f..2.5f)
        Text("POSITION X · ${"%.2f".format(graphic.positionX)}",color=muted,fontSize=9.sp)
        Slider(value=graphic.positionX.coerceIn(0f,1f),onValueChange={onUpdate(graphic.copy(positionX=it))},valueRange=0f..1f)
        Text("POSITION Y · ${"%.2f".format(graphic.positionY)}",color=muted,fontSize=9.sp)
        Slider(value=graphic.positionY.coerceIn(0f,1f),onValueChange={onUpdate(graphic.copy(positionY=it))},valueRange=0f..1f)
    }
}

@Composable
private fun TimedCaptionEditorCard(caption:TimedCaption,onUpdate:(TimedCaption)->Unit,onRemove:()->Unit){
    Column(Modifier.fillMaxWidth().background(Color(0xFF101E30),RoundedCornerShape(8.dp)).padding(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
        OutlinedTextField(value=caption.text,onValueChange={onUpdate(caption.copy(text=it))},modifier=Modifier.fillMaxWidth(),label={Text("Caption text")},singleLine=true)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            OutlinedTextField(value=caption.startMs.toString(),onValueChange={value->value.toLongOrNull()?.let{start->onUpdate(caption.copy(startMs=start.coerceAtLeast(0L),endMs=caption.endMs.coerceAtLeast(start+1L)))}},modifier=Modifier.weight(1f),label={Text("Start ms")},singleLine=true)
            OutlinedTextField(value=caption.endMs.toString(),onValueChange={value->value.toLongOrNull()?.takeIf{it>caption.startMs}?.let{onUpdate(caption.copy(endMs=it))}},modifier=Modifier.weight(1f),label={Text("End ms")},singleLine=true)
        }
        Row(verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick={
                val presets=listOf("POP_BOUNCE_OUTLINE_SHADOW","SLIDE_UP_BOX","WORD_HIGHLIGHT","BIG_TAMIL_ENGLISH")
                val next=presets[(presets.indexOf(caption.stylePreset).coerceAtLeast(0)+1)%presets.size]
                onUpdate(caption.copy(stylePreset=next,animation=when(next){"SLIDE_UP_BOX"->"SLIDE_UP";"WORD_HIGHLIGHT"->"WORD_HIGHLIGHT";else->"POP_BOUNCE"},wordByWord=next=="WORD_HIGHLIGHT",fontScale=if(next=="BIG_TAMIL_ENGLISH")1.8f else caption.fontScale,outlineWidth=if(next=="BIG_TAMIL_ENGLISH")4f else caption.outlineWidth))
            }){Text("CAPTION PRESET · ${caption.stylePreset} ↻",color=cyan,fontSize=9.sp)}
            TextButton(onClick={onUpdate(caption.copy(wordByWord=!caption.wordByWord))}){Text(if(caption.wordByWord)"WORD HIGHLIGHT ON" else "WORD HIGHLIGHT OFF",color=cyan,fontSize=8.sp)}
            TextButton(onClick=onRemove){Text("REMOVE",color=cyan,fontSize=9.sp)}
        }
        Text("SIZE · ${"%.1f".format(caption.fontScale)}×",color=muted,fontSize=9.sp)
        Slider(value=caption.fontScale.coerceIn(0.7f,2.2f),onValueChange={onUpdate(caption.copy(fontScale=it))},valueRange=0.7f..2.2f)
    }
}

@Composable
private fun VideoEditorGlobalSettings(project:VideoEditProject,onUpdateProject:(VideoEditProject)->Unit,canUndo:Boolean,onUndo:()->Unit,onSaveProject:()->Unit){
    SettingChoice("Export aspect ratio",project.aspectRatio){onUpdateProject(project.copy(aspectRatio=if(project.aspectRatio=="9:16")"16:9" else "9:16"))}
    Text("Speed · ${"%.2f".format(project.speed)}×",color=Color.White,fontSize=11.sp)
    Slider(value=project.speed,valueRange=0.5f..2f,onValueChange={onUpdateProject(project.copy(speed=it))})
    SettingToggle("Speed ramp keyframes","Built-in 1× → fast → slow → base-speed ramp per clip.",project.speedRamp){onUpdateProject(project.copy(speedRamp=it))}
    Text("Beat grid · ${project.beatBpm.toInt()} BPM · use Analyze Source to estimate BPM locally, then review before snapping cuts",color=Color.White,fontSize=10.sp)
    Slider(value=project.beatBpm.coerceIn(40f,240f),onValueChange={onUpdateProject(project.copy(beatBpm=it))},valueRange=40f..240f)
    OutlinedButton(onClick={
        val updated=project.segments.map{segment->val start=BeatCutPlanner.snapToBeat(segment.startMs,project.beatBpm);val end=segment.endMs?.let{BeatCutPlanner.snapToBeat(it,project.beatBpm)}?.takeIf{it>start};segment.copy(startMs=start,endMs=end)}
        onUpdateProject(project.copy(segments=updated))
    },modifier=Modifier.fillMaxWidth()){Text("SNAP TRIM CUTS TO BEATS")}
    Text("Color grade · hue ${project.hue.toInt()} · saturation ${project.saturation.toInt()} · lightness ${project.lightness.toInt()}",color=Color.White,fontSize=11.sp)
    Slider(value=project.hue,valueRange=-180f..180f,onValueChange={onUpdateProject(project.copy(hue=it))})
    Slider(value=project.saturation,valueRange=-100f..100f,onValueChange={onUpdateProject(project.copy(saturation=it))})
    Slider(value=project.lightness,valueRange=-100f..100f,onValueChange={onUpdateProject(project.copy(lightness=it))})
    Text("Exposure · ${"%.2f".format(ColorGradePolicy.normalizedExposureEv(project.exposureEv))} EV",color=Color.White,fontSize=10.sp)
    Slider(value=ColorGradePolicy.normalizedExposureEv(project.exposureEv),valueRange=-2f..2f,onValueChange={onUpdateProject(project.copy(exposureEv=ColorGradePolicy.normalizedExposureEv(it)))})
    Text("Brightness · ${"%.2f".format(ColorGradePolicy.normalizedBrightness(project.brightness))}",color=Color.White,fontSize=10.sp)
    Slider(value=ColorGradePolicy.normalizedBrightness(project.brightness),valueRange=-1f..1f,onValueChange={onUpdateProject(project.copy(brightness=ColorGradePolicy.normalizedBrightness(it)))})
    Text("Contrast · ${"%.2f".format(ColorGradePolicy.normalizedContrast(project.contrast))}",color=Color.White,fontSize=10.sp)
    Slider(value=ColorGradePolicy.normalizedContrast(project.contrast),valueRange=-1f..1f,onValueChange={onUpdateProject(project.copy(contrast=ColorGradePolicy.normalizedContrast(it)))})
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically){
        OutlinedButton(onClick={onUpdateProject(project.copy(hue=0f,saturation=0f,lightness=0f,exposureEv=0f,brightness=0f,contrast=0f))},modifier=Modifier.weight(1f)){Text("RESET COLOR")}
        Text("Export grade only · live preview parity pending",color=muted,fontSize=8.sp,modifier=Modifier.weight(1f))
    }
    OutlinedTextField(value=project.title,onValueChange={onUpdateProject(project.copy(title=it))},modifier=Modifier.fillMaxWidth(),label={Text("Title overlay · Tamil / English")},singleLine=true)
    OutlinedTextField(value=project.caption,onValueChange={onUpdateProject(project.copy(caption=it))},modifier=Modifier.fillMaxWidth(),label={Text("Caption / on-screen text")},maxLines=2)
    SettingToggle("Meesho 9:16 template","Adds T-SHIRTS category and individual supplied price badges.",project.meeshoMode){onUpdateProject(project.copy(meeshoMode=it,aspectRatio=if(it)"9:16" else project.aspectRatio))}
    SettingToggle("Mute source clip audio","Meesho mode always mutes source audio; only the separate SFX track is included.",project.muteSourceAudio||project.meeshoMode){if(!project.meeshoMode)onUpdateProject(project.copy(muteSourceAudio=it))}
    if(project.sfxUris.isNotEmpty())Text("SFX: ${project.sfxUris.size} selected · JARVIS adds no music or voice; choose SFX files only.",color=green,fontSize=10.sp)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedButton(onClick=onUndo,enabled=canUndo,modifier=Modifier.weight(1f)){Text("UNDO")}
        OutlinedButton(onClick=onSaveProject,modifier=Modifier.weight(1f)){Text("SAVE PROJECT")}
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun HardwareVideoTimelinePreview(segments:List<VideoSegment>,muted:Boolean,onPositionChanged:(Int,Long)->Unit){
    val context=androidx.compose.ui.platform.LocalContext.current
    val timelineKey=segments.map{listOf(it.uri.toString(),it.startMs.toString(),it.endMs?.toString().orEmpty())}.flatten().joinToString("|")
    val player=remember(timelineKey){ExoPlayer.Builder(context).build().apply{
        val items=segments.map{segment->androidx.media3.common.MediaItem.Builder().setUri(segment.uri).apply{
            if(segment.endMs!=null)setClippingConfiguration(androidx.media3.common.MediaItem.ClippingConfiguration.Builder().setStartPositionMs(segment.startMs).setEndPositionMs(segment.endMs).build())
            else if(segment.startMs>0L)setClippingConfiguration(androidx.media3.common.MediaItem.ClippingConfiguration.Builder().setStartPositionMs(segment.startMs).build())
        }.build()}
        setMediaItems(items);setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT);playWhenReady=false;prepare()
    }}
    var currentIndex by remember(player){mutableIntStateOf(0)}
    var currentPosition by remember(player){mutableLongStateOf(0L)}
    var currentDuration by remember(player){mutableLongStateOf(0L)}
    var isPlaying by remember(player){mutableStateOf(false)}
    var isBuffering by remember(player){mutableStateOf(false)}
    var playbackError by remember(player){mutableStateOf("")}
    var previewFrameRate by remember(player){mutableFloatStateOf(30f)}
    var scrubbing by remember(player){mutableStateOf(false)}
    var scrubFraction by remember(player){mutableFloatStateOf(0f)}
    var showSafeArea by remember(player){mutableStateOf(false)}
    SideEffect{player.volume=if(muted)0f else 1f}
    LaunchedEffect(player){while(true){
        currentIndex=player.currentMediaItemIndex.coerceIn(0,(segments.size-1).coerceAtLeast(0))
        currentPosition=player.currentPosition.coerceAtLeast(0L)
        currentDuration=player.duration.takeIf{it>0L}?:0L
        isPlaying=player.isPlaying
        isBuffering=player.isLoading||player.playbackState==androidx.media3.common.Player.STATE_BUFFERING
        playbackError=player.playerError?.message.orEmpty()
        if(!scrubbing) scrubFraction=EditorPreviewPolicy.fraction(currentPosition,currentDuration)?:0f
        onPositionChanged(currentIndex,currentPosition)
        delay(50L)
    }}
    DisposableEffect(player){onDispose{player.release()}}
    val segment=segments.getOrNull(currentIndex)
    val duration=segment?.let{(it.endMs?.minus(it.startMs)?:currentDuration).coerceAtLeast(0L)}?:0L
    val transitionType=segment?.let{if(currentPosition<it.transitionInMs)it.transitionTypeIn else it.transitionTypeOut}?:"NONE"
    val transition=segment?.let{com.kingston.jarvis.media.ClipTransitionPlanner.visual(transitionType,currentPosition,duration,it.transitionInMs,it.transitionOutMs)}
    val caption=segment?.timedCaptions?.firstOrNull{currentPosition>=it.startMs&&currentPosition<=it.endMs}
    val motionGraphics=segment?.motionGraphics?.filter{currentPosition>=it.startMs&&currentPosition<it.endMs}.orEmpty()
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(5.dp)){
        BoxWithConstraints(Modifier.fillMaxWidth().height(210.dp).background(Color.Black,RoundedCornerShape(10.dp)),contentAlignment=Alignment.Center){
            AndroidView(factory={ctx->PlayerView(ctx).apply{this.player=player;useController=true}},update={it.player=player},modifier=Modifier.fillMaxSize().graphicsLayer{
                alpha=transition?.alpha?:1f;scaleX=transition?.scale?:1f;scaleY=transition?.scale?:1f
                translationX=(transition?.anchorX?:0f)*size.width*0.5f;translationY=(transition?.anchorY?:0f)*size.height*0.5f
                rotationZ=transition?.rotationDegrees?:0f
            })
            if((transition?.flashAlpha?:0f)>0f)Box(Modifier.fillMaxSize().background(Color.White.copy(alpha=transition?.flashAlpha?:0f)))
            motionGraphics.forEach{graphic->
                val visual=MotionGraphicsPlanner.state(graphic,currentPosition)
                Text(graphic.text,color=Color(graphic.accentColorArgb),fontSize=(24f*graphic.fontScale).coerceIn(12f,64f).sp,
                    style=TextStyle(shadow=androidx.compose.ui.graphics.Shadow(Color.Black,androidx.compose.ui.geometry.Offset(2f,2f),5f)),
                    modifier=Modifier.offset(x=maxWidth*(graphic.positionX-0.5f),y=maxHeight*(graphic.positionY-0.5f))
                        .graphicsLayer{alpha=visual.alpha;scaleX=visual.scale;scaleY=visual.scale}
                        .background(Color(graphic.backgroundColorArgb),RoundedCornerShape(8.dp)).padding(horizontal=10.dp,vertical=6.dp))
            }
            if(caption!=null){
                val visual=TimedCaptionPlanner.state(caption,currentPosition)
                val previewCaption=remember(caption,currentPosition){
                    buildAnnotatedString{
                        val words=caption.text.split(Regex("\\s+")).filter{it.isNotBlank()}
                        val active=if(caption.wordByWord&&words.isNotEmpty())(((currentPosition-caption.startMs).coerceAtLeast(0L).toFloat()/caption.endMs.minus(caption.startMs).coerceAtLeast(1L))*words.size).toInt().coerceIn(0,words.lastIndex) else -1
                        words.forEachIndexed{wordIndex,word->
                            withStyle(SpanStyle(color=if(wordIndex==active)Color(0xFFFFD54F) else Color(caption.textColorArgb))){append(word)}
                            if(wordIndex<words.lastIndex)append(" ")
                        }
                    }
                }
                Text(previewCaption,fontSize=(18f*caption.fontScale).coerceIn(12f,38f).sp,
                    style=TextStyle(shadow=androidx.compose.ui.graphics.Shadow(Color.Black,androidx.compose.ui.geometry.Offset(2f,2f),4f)),
                    modifier=Modifier.offset(x=maxWidth*(caption.positionX/2f),y=maxHeight*(caption.positionY/2f))
                        .graphicsLayer{alpha=visual.alpha;scaleX=visual.scale;scaleY=visual.scale}
                        .background(Color(caption.backgroundColorArgb),RoundedCornerShape(8.dp)).padding(horizontal=10.dp,vertical=6.dp))
            }
            if(showSafeArea){
                Box(Modifier.fillMaxWidth(0.9f).fillMaxHeight(0.9f).border(1.dp,Color(0xCC62E6FF),RoundedCornerShape(2.dp)))
                Box(Modifier.fillMaxWidth(0.8f).fillMaxHeight(0.8f).border(1.dp,Color(0x88FFFFFF),RoundedCornerShape(2.dp)))
            }
            Text("CLIP ${currentIndex+1}/${segments.size} · ${currentPosition} ms",color=Color.White,fontSize=9.sp,modifier=Modifier.align(Alignment.BottomStart).background(Color.Black.copy(alpha=0.65f)).padding(5.dp))
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically){
            TextButton(onClick={player.seekTo(0L)},enabled=currentDuration>0L){Text("START",fontSize=9.sp)}
            TextButton(onClick={EditorPreviewPolicy.stepPosition(currentPosition,-1,currentDuration,previewFrameRate)?.let{position->player.seekTo(position)}},enabled=currentDuration>0L){Text("−1 FRAME",fontSize=9.sp)}
            Button(onClick={if(player.isPlaying)player.pause() else player.play()},enabled=segments.isNotEmpty()){Text(if(isPlaying)"PAUSE" else "PLAY",fontSize=9.sp)}
            TextButton(onClick={EditorPreviewPolicy.stepPosition(currentPosition,1,currentDuration,previewFrameRate)?.let{position->player.seekTo(position)}},enabled=currentDuration>0L){Text("+1 FRAME",fontSize=9.sp)}
            TextButton(onClick={showSafeArea=!showSafeArea}){Text(if(showSafeArea)"HIDE GUIDES" else "SAFE AREA",fontSize=9.sp)}
        }
        Slider(value=scrubFraction.coerceIn(0f,1f),onValueChange={fraction->
            scrubbing=true;scrubFraction=fraction
            EditorPreviewPolicy.clampPosition((fraction*currentDuration).toLong(),currentDuration)?.let{position->player.seekTo(position)}
        },onValueChangeFinished={scrubbing=false},enabled=currentDuration>0L)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(2.dp)){
            Text("FRAME STEP",color=Color(0xFF9DB4C5),fontSize=8.sp)
            listOf(24f,25f,30f,50f,60f).forEach{rate->
                TextButton(onClick={previewFrameRate=rate},contentPadding=PaddingValues(horizontal=4.dp,vertical=0.dp)){
                    Text("${rate.toInt()}${if(previewFrameRate==rate)"✓" else ""}",color=if(previewFrameRate==rate)Color(0xFF62E6FF) else Color(0xFF9DB4C5),fontSize=8.sp)
                }
            }
        }
        Text("${currentPosition} ms / ${if(currentDuration>0L)"$currentDuration ms" else "duration unknown"} · ${previewFrameRate.toInt()} fps step basis · ${if(showSafeArea)"safe-area guides ON" else "guides OFF"}",color=Color(0xFF9DB4C5),fontSize=9.sp)
        if(segments.isEmpty())Text("No clips in preview. Add a clip to begin.",color=Color(0xFFFFC66D),fontSize=9.sp)
        else if(isBuffering)Text("Preview buffering…",color=Color(0xFFFFC66D),fontSize=9.sp)
        if(playbackError.isNotBlank())Row(verticalAlignment=Alignment.CenterVertically){
            Text("Preview error · $playbackError",color=Color(0xFFFFC66D),fontSize=9.sp,modifier=Modifier.weight(1f))
            TextButton(onClick={player.prepare();player.play()}){Text("RETRY",fontSize=9.sp)}
        }
    }
}

@Composable
private fun SearchResultsScreen(
    items:List<SearchItem>, summary:String, busy:Boolean, query:String,
    onQueryChange:(String)->Unit, onSearch:()->Unit
){
    val cyan=Color(0xFF62E6FF);val muted=Color(0xFF9DB4C5)
    val context=androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text("JARVIS · RESEARCH",color=cyan,fontSize=19.sp,modifier=Modifier.semantics { heading() })
        OutlinedTextField(value=query,onValueChange=onQueryChange,modifier=Modifier.fillMaxWidth(),label={Text("Public research topic")},singleLine=true,enabled=!busy)
        Button(onClick=onSearch,enabled=!busy&&query.isNotBlank(),modifier=Modifier.fillMaxWidth()){
            if(busy)CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp) else Text("SEARCH PUBLIC SOURCES")
        }
        Text(if(busy)"Searching public open sources…" else summary,color=Color.White,fontSize=13.sp,modifier=Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if(!busy&&items.isEmpty())Text("No verified results available. Try another topic. No result is treated as approved learning.",color=muted,fontSize=11.sp)
        items.forEach{item->
            Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color(0xFF0B2035))){
                Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                    Text(item.title,color=Color.White,fontSize=13.sp)
                    Text("${item.provider} · ${item.license}",color=cyan,fontSize=9.sp)
                    Text(item.description.take(420),color=muted,fontSize=11.sp)
                    Text(item.url,color=cyan,fontSize=9.sp)
                    TextButton(onClick={runCatching{context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(item.url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))}},modifier=Modifier.fillMaxWidth()) { Text("OPEN SOURCE PAGE") }
                }
            }
        }
        Text("Research uses existing public APIs/RSS only. RSS is transient metadata; open licences must be checked on the source page. Search results are not automatically approved, downloaded, trained on or applied.",color=muted,fontSize=9.sp)
    }
}
