package com.kingston.jarvis

import android.net.Uri
import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import java.io.File
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kingston.jarvis.brain.CloudBrainClient
import com.kingston.jarvis.brain.LocalModelManager
import com.kingston.jarvis.media.VideoEditor
import com.kingston.jarvis.media.VideoSegment
import com.kingston.jarvis.security.SafetyPolicy
import com.kingston.jarvis.ui.OrbView
import com.kingston.jarvis.voice.VoiceAvailability
import com.kingston.jarvis.voice.SelectableTtsEngine
import com.kingston.jarvis.voice.MicrophoneCapture
import org.json.JSONArray
import org.json.JSONObject

private val bg=Color(0xFF030811)
private val panel=Color(0xFF0A1728)
private val cyan=Color(0xFF00D9FF)
private val muted=Color(0xFF7C9CB5)
private val green=Color(0xFF59E6B5)

private fun loadChatHistory(context:android.content.Context):List<Pair<String,String>> = try {
    val raw=context.getSharedPreferences("jarvis_chat_history_v1",android.content.Context.MODE_PRIVATE).getString("messages","[]")?:"[]"
    val a=JSONArray(raw)
    buildList { for(i in 0 until a.length()){val o=a.optJSONObject(i)?:continue;val response=o.optString("jarvis");add(o.optString("user") to if(response=="Thinking…")"Request interrupted before a cloud response. Please resend." else response)} }
} catch(_:Exception){emptyList()}

private fun saveChatHistory(context:android.content.Context,items:List<Pair<String,String>>){
    val a=JSONArray();items.takeLast(100).forEach{(user,jarvis)->a.put(JSONObject().put("user",user).put("jarvis",jarvis))}
    context.getSharedPreferences("jarvis_chat_history_v1",android.content.Context.MODE_PRIVATE).edit().putString("messages",a.toString()).apply()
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
    private var renderStatus by mutableStateOf("No render started")
    private val pickVideo=registerForActivityResult(ActivityResultContracts.GetMultipleContents()){uris:List<Uri>->
        if(uris.isNotEmpty())VideoEditor(this).exportSequence(uris.map{VideoSegment(it)},{renderStatus=it},{r->renderStatus=if(r.isSuccess)"Saved: ${r.getOrNull()?.name}" else "Render error: ${r.exceptionOrNull()?.message}"})
    }
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{JarvisApp(onPickVideo={pickVideo.launch("video/*")},renderStatus=renderStatus)}}
}

@Composable private fun JarvisApp(onPickVideo:()->Unit,renderStatus:String){
    val context=androidx.compose.ui.platform.LocalContext.current
    val settingsPrefs=remember{context.getSharedPreferences("jarvis_settings_v1",android.content.Context.MODE_PRIVATE)}
    var notificationsOn by remember{mutableStateOf(settingsPrefs.getBoolean("notifications",true))}
    var batterySaver by remember{mutableStateOf(settingsPrefs.getBoolean("battery_saver",false))}
    var soundsOn by remember{mutableStateOf(settingsPrefs.getBoolean("sounds",true))}
    var hapticsOn by remember{mutableStateOf(settingsPrefs.getBoolean("haptics",true))}
    var autoUpdate by remember{mutableStateOf(settingsPrefs.getBoolean("auto_update",false))}
    var privateMode by remember{mutableStateOf(settingsPrefs.getBoolean("private_mode",false))}
    var languageChoice by remember{mutableStateOf(settingsPrefs.getString("language","Auto detect")?:"Auto detect")}
    var modelChoice by remember{mutableStateOf(settingsPrefs.getString("model","Cloud")?:"Cloud")}
    var themeChoice by remember{mutableStateOf(settingsPrefs.getString("theme","Dark")?:"Dark")}
    var animationChoice by remember{mutableStateOf(settingsPrefs.getString("animation","High")?:"High")}
    var selectedTtsEngine by remember{mutableStateOf(settingsPrefs.getString("tts_engine_package","")?:"")}
    var ttsEngineStatus by remember{mutableStateOf("No alternative engine selected. Kuyil remains unavailable until its own model is installed.")}
    var voiceOutputProvider by remember{mutableStateOf(settingsPrefs.getString("voice_output_provider","Android TTS")?:"Android TTS")}
    var elevenLabsVoiceId by remember{mutableStateOf(settingsPrefs.getString("elevenlabs_voice_id","")?:"")}
    var apiKeyDraft by remember{mutableStateOf("")}
    val cloud=remember{CloudBrainClient(context)}
    val localModel=remember{LocalModelManager(context)}
    val voice=remember{VoiceAvailability(context)}
    val ttsController=remember{SelectableTtsEngine(context)}
    val installedTtsEngines=remember{voice.installedTtsEngines()}
    var authenticated by remember{mutableStateOf(cloud.isLoggedIn())}
    var tab by remember{mutableStateOf(if(authenticated)"LIVE" else "LOGIN")}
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
    var liveTranscript by remember{mutableStateOf(emptyList<Pair<String,String>>())}
    var micPermissionGranted by remember{mutableStateOf(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)}
    var showMicExplanation by remember{mutableStateOf(false)}
    var micStepStatus by remember{mutableStateOf(if(micPermissionGranted)"MIC: Permission granted · waiting for capture" else "MIC: Permission not granted")}
    var sttStepStatus by remember{mutableStateOf("STT: Not started · Cloudflare Whisper Tamil selected")}
    var brainStepStatus by remember{mutableStateOf("CLOUD BRAIN: Waiting for transcript")}
    var ttsStepStatus by remember{mutableStateOf("TTS: No selected engine" )}
    var audioOutputStatus by remember{mutableStateOf("AUDIO OUTPUT: Idle")}
    val micCapture=remember{MicrophoneCapture()}
    DisposableEffect(ttsController,micCapture){onDispose{ttsController.release();micCapture.shutdown()}}
    var taskSource by remember{mutableStateOf("None")}
    var taskStatus by remember{mutableStateOf("No task submitted")}
    var taskPlan by remember{mutableStateOf(emptyList<String>())}
    var memoryItems by remember{mutableStateOf(emptyList<Pair<Int,String>>())}
    var memoryStatus by remember{mutableStateOf("Memory is stored privately in your cloud account.")}
    var endpoint by remember{mutableStateOf(cloud.endpoint())}
    var email by remember{mutableStateOf("")}
    var name by remember{mutableStateOf("")}
    var password by remember{mutableStateOf("")}
    var invite by remember{mutableStateOf("")}
    var authBusy by remember{mutableStateOf(false)}
    var verifyBusy by remember{mutableStateOf(false)}
    var frameMs by remember{mutableFloatStateOf(0f)}
    var fps by remember{mutableIntStateOf(0)}
    var localModelStatus by remember{mutableStateOf(localModel.status())}
    var useLocalModel by remember{mutableStateOf(localModel.enabled())}
    val main=remember{Handler(Looper.getMainLooper())}
    val keyboard=LocalSoftwareKeyboardController.current
    val playElevenLabsAudio:(ByteArray)->Unit = { audio ->
        try {
            val file=File(context.cacheDir,"jarvis-elevenlabs-output.mp3")
            file.writeBytes(audio)
            val player=MediaPlayer()
            player.setDataSource(file.absolutePath)
            player.setOnPreparedListener { media ->
                media.start()
                audioOutputStatus="AUDIO OUTPUT: ElevenLabs MP3 playback started"
            }
            player.setOnCompletionListener { media ->
                media.release();file.delete()
                audioOutputStatus="AUDIO OUTPUT: ElevenLabs playback completed"
                mode=0
            }
            player.setOnErrorListener { media,what,extra ->
                media.release();file.delete()
                audioOutputStatus="AUDIO OUTPUT FAILED: MediaPlayer what=$what extra=$extra"
                mode=5
                true
            }
            player.prepareAsync()
            audioOutputStatus="AUDIO OUTPUT: Preparing ElevenLabs audio…"
        } catch(e:Exception) {
            audioOutputStatus="AUDIO OUTPUT FAILED: ${e.message?:"MediaPlayer error"}"
            mode=5
        }
    }
    val startVoiceCapture:()->Unit = {
        val granted=context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
        micPermissionGranted=granted
        if(!granted) {
            micStepStatus="MIC BLOCKED: Android RECORD_AUDIO permission is not granted."
        } else {
            mode=1
            micStepStatus="MIC: Recording 4.5 seconds at 16 kHz mono…"
            sttStepStatus="STT: Waiting for audio capture"
            brainStepStatus="CLOUD BRAIN: Waiting for transcript"
            ttsStepStatus="TTS: Waiting for cloud answer"
            audioOutputStatus="AUDIO OUTPUT: Idle"
            micCapture.captureWav { captured -> main.post {
                captured.fold(
                    onSuccess={ wav ->
                        micStepStatus="MIC: Captured ${wav.size} WAV bytes · 16 kHz mono"
                        sttStepStatus="STT: Sending audio to Cloudflare Whisper large-v3-turbo (Tamil hint)…"
                        cloud.transcribeAudio(wav){ok,transcript,detail->main.post {
                            if(!ok) {
                                sttStepStatus="STT FAILED: $detail"
                                brainStepStatus="CLOUD BRAIN: BLOCKED · no transcript"
                                ttsStepStatus="TTS: Not started"
                                audioOutputStatus="AUDIO OUTPUT: Not started"
                                mode=5
                            } else {
                                sttStepStatus="STT OK: $detail"
                                liveTranscript=liveTranscript+(transcript to "Thinking…")
                                brainStepStatus="CLOUD BRAIN: Sending authenticated transcript…"
                                mode=2
                                cloud.ask(transcript){brainOk,answer,model,_->main.post {
                                    if(!brainOk) {
                                        brainStepStatus="CLOUD BRAIN FAILED: $answer"
                                        liveTranscript=liveTranscript.dropLast(1)+(transcript to "Cloud error: $answer")
                                        modelLabel="CLOUD ERROR · no model reply"
                                        ttsStepStatus="TTS: Not started"
                                        audioOutputStatus="AUDIO OUTPUT: Not started"
                                        mode=5
                                    } else {
                                        brainStepStatus="CLOUD BRAIN OK: $model · real reply received"
                                        liveTranscript=liveTranscript.dropLast(1)+(transcript to answer)
                                        modelLabel="MODEL RESPONSE · $model"
                                        mode=3
                                        if(voiceOutputProvider=="ElevenLabs") {
                                            if(elevenLabsVoiceId.isBlank()) {
                                                ttsStepStatus="TTS BLOCKED: Enter an ElevenLabs voice ID in Settings · Voice."
                                                audioOutputStatus="AUDIO OUTPUT: No voice selected; no substitute used."
                                                mode=5
                                            } else {
                                                ttsStepStatus="TTS: Requesting ElevenLabs multilingual-v2 Tamil audio…"
                                                cloud.synthesizeSpeech(answer,elevenLabsVoiceId){ttsOk,audio,detail->main.post{
                                                    if(ttsOk&&audio!=null) {
                                                        ttsStepStatus="TTS OK: $detail"
                                                        playElevenLabsAudio(audio)
                                                    } else {
                                                        ttsStepStatus="TTS FAILED: $detail"
                                                        audioOutputStatus="AUDIO OUTPUT: Not started; no substitute used."
                                                        mode=5
                                                    }
                                                }}
                                            }
                                        } else if(selectedTtsEngine.isBlank()) {
                                            ttsStepStatus="TTS BLOCKED: Select an installed Tamil-capable engine in Settings · Voice."
                                            audioOutputStatus="AUDIO OUTPUT: No voice selected; no substitute used."
                                            mode=5
                                        } else {
                                            ttsController.speakTamil(answer){status->main.post{
                                                ttsStepStatus=status
                                                audioOutputStatus=if(status.startsWith("Speaking"))"AUDIO OUTPUT: Sent to selected Android TTS engine" else "AUDIO OUTPUT: $status"
                                                mode=if(status.startsWith("Speaking"))0 else 5
                                            }}
                                        }
                                    }
                                }}
                            }
                        }}
                    },
                    onFailure={error->
                        micStepStatus="MIC CAPTURE FAILED: ${error.message?:error.javaClass.simpleName}"
                        sttStepStatus="STT: Not started"
                        brainStepStatus="CLOUD BRAIN: Not started"
                        ttsStepStatus="TTS: Not started"
                        audioOutputStatus="AUDIO OUTPUT: Not started"
                        mode=5
                    }
                )
            }}
        }
    }
    val micPermissionLauncher=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        micPermissionGranted=context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
        if(granted&&micPermissionGranted) {
            micStepStatus="MIC: Permission granted · starting capture"
            startVoiceCapture()
        } else {
            micStepStatus="MIC BLOCKED: Android denied RECORD_AUDIO permission. Open App info → Permissions → Microphone and allow it."
        }
    }
    LaunchedEffect(selectedTtsEngine) {
        if(selectedTtsEngine.isNotBlank()) {
            if(installedTtsEngines.any{it.packageName==selectedTtsEngine}) {
                ttsController.select(selectedTtsEngine){status->main.post{ttsEngineStatus=status}}
            } else {
                ttsEngineStatus="UNAVAILABLE: previously selected engine is no longer installed. No fallback was used."
            }
        }
    }
    LaunchedEffect(tab,authenticated){
        if(authenticated && endpoint.isNotBlank()) {
            while(tab=="LIVE") {
                cloud.check{ok,status->main.post{
                    connectionStatus=status
                    cloudStatus=if(ok)"CLOUD CONNECTED" else if(status.contains("SESSION INVALID"))"SESSION INVALID" else if(status.contains("SIGNED OUT"))"SIGNED OUT" else "CONNECTION ERROR"
                }}
                delay(60_000)
            }
        }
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
    LaunchedEffect(tab){while(tab=="SET"){localModelStatus=localModel.status();useLocalModel=localModel.enabled();delay(1000)}}
    LaunchedEffect(tab,authenticated){
        if(tab=="MEMORY" && authenticated){
            memoryStatus="SYNCING CLOUD MEMORY…"
            cloud.loadMemory{ok,items->main.post{
                memoryItems=items
                memoryStatus=if(ok)if(items.isEmpty())"No saved interactions yet." else "${items.size} saved interactions · cloud synced" else "Could not load cloud memory. Check connection."
            }}
        }
    }

    MaterialTheme(colorScheme=darkColorScheme(background=bg,surface=panel,primary=cyan,onBackground=Color.White,onSurface=Color.White)){
        Column(Modifier.fillMaxSize().background(bg).imePadding().padding(horizontal=16.dp, vertical=10.dp)){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                Column { Text("J A R V I S",color=cyan,fontSize=23.sp); if(authenticated) Text(cloudStatus,color=muted,fontSize=9.sp,maxLines=1) }
                if(authenticated) Row(verticalAlignment=Alignment.CenterVertically){
                    Column(horizontalAlignment=Alignment.End){Text("● $cloudStatus",color=if(cloudStatus=="CLOUD CONNECTED")green else Color(0xFFFFC36A),fontSize=9.sp);Text(modelLabel,color=muted,fontSize=8.sp,maxLines=1)}
                    TextButton(onClick={tab="SET"}){Text("⚙",color=cyan,fontSize=23.sp)}
                }
            }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.weight(1f).fillMaxWidth()){
                when(tab){
                    "LOGIN"->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().animateContentSize(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){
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
                    "LIVE"->Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Text("LIVE VOICE SESSION",color=cyan,fontSize=18.sp)
                        Text("Shared JARVIS cloud brain · same account memory and task system",color=muted,fontSize=11.sp)
                        Text("CLOUD CHECK · $connectionStatus",color=if(cloudStatus=="CLOUD CONNECTED")green else Color(0xFFFFC36A),fontSize=9.sp)
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
                            val orbSize=minOf(maxWidth*0.82f,maxHeight*0.98f)
                            AndroidView(factory={ctx->OrbView(ctx).also{view->view.setFrameListener{ms,f->frameMs=ms;fps=f}}},modifier=Modifier.size(orbSize),update={it.setMode(mode)})
                        }
                        Text(when(mode){1->"LISTENING";2->"THINKING";3->"SPEAKING";4->"WORKING";5->"ERROR";else->"IDLE"},color=if(mode==5)Color(0xFFFF6675) else cyan,fontSize=12.sp)
                        Text(if(fps>0)"LIVE GPU · $fps FPS · ${"%.1f".format(frameMs)} ms/frame" else "LIVE GPU · FRAME METRICS WAITING",color=muted,fontSize=9.sp)
                        Text("LIVE VOICE PIPELINE · REAL DEVICE STATES",color=cyan,fontSize=11.sp)
                        Text(micStepStatus,color=if(micPermissionGranted)green else Color(0xFFFFC36A),fontSize=10.sp)
                        Text(sttStepStatus,color=if(sttStepStatus.startsWith("STT OK"))green else Color(0xFFFFC36A),fontSize=10.sp)
                        Text(brainStepStatus,color=if(brainStepStatus.startsWith("CLOUD BRAIN OK"))green else Color(0xFFFFC36A),fontSize=10.sp)
                        Text(ttsStepStatus,color=if(ttsStepStatus.startsWith("Speaking"))green else Color(0xFFFFC36A),fontSize=10.sp)
                        Text(audioOutputStatus,color=muted,fontSize=10.sp)
                        Text("SESSION TRANSCRIPT",color=cyan,fontSize=11.sp)
                        Text("You: ${liveTranscript.lastOrNull()?.first?:"Tap microphone to begin"}",color=Color.White,fontSize=12.sp)
                        Text("JARVIS: ${liveTranscript.lastOrNull()?.second?:"No cloud response requested yet"}",color=muted,fontSize=12.sp)
                        Button(onClick={
                            if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) startVoiceCapture()
                            else showMicExplanation=true
                        },modifier=Modifier.fillMaxWidth(),enabled=mode!=1&&mode!=2&&mode!=3){Text(if(micPermissionGranted)"● START MICROPHONE · 4.5 SEC" else "ALLOW MICROPHONE & START")}
                        if(showMicExplanation) AlertDialog(
                            onDismissRequest={showMicExplanation=false},
                            title={Text("Microphone permission")},
                            text={Text("JARVIS records a short 4.5-second voice clip and sends it securely to its Cloudflare Whisper Tamil STT endpoint. Audio is not saved to the phone by this feature. Allow microphone access to continue.")},
                            confirmButton={TextButton(onClick={showMicExplanation=false;micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)}){Text("CONTINUE")}},
                            dismissButton={TextButton(onClick={showMicExplanation=false}){Text("CANCEL")}}
                        )
                    }
                    "CHAT"->Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Text("CHAT · TEXT CONVERSATION",color=cyan,fontSize=18.sp)
                        Text("Independent chat history · shared cloud brain and automatic eligible memory",color=muted,fontSize=10.sp)
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            if(chatMessages.isEmpty())Text("Start a conversation with JARVIS. Real cloud replies appear here.",color=muted,fontSize=12.sp)
                            chatMessages.forEachIndexed{index,pair->
                                Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.End){
                                    Text("YOU",color=cyan,fontSize=9.sp)
                                    Text(pair.first,color=Color.White,fontSize=12.sp,modifier=Modifier.fillMaxWidth(.9f).background(Color(0xFF123047),RoundedCornerShape(12.dp)).padding(10.dp))
                                }
                                Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.Start){
                                    Text("JARVIS",color=green,fontSize=9.sp)
                                    Text(pair.second,color=Color.White,fontSize=12.sp,modifier=Modifier.fillMaxWidth(.94f).background(panel,RoundedCornerShape(12.dp)).padding(10.dp))
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            OutlinedTextField(value=chatDraft,onValueChange={chatDraft=it},modifier=Modifier.weight(1f),placeholder={Text("Message JARVIS…")},singleLine=false,maxLines=3)
                            Button(onClick={
                                val prompt=chatDraft.trim()
                                if(prompt.isNotEmpty()&&!chatBusy){
                                    if(!SafetyPolicy.authorize(prompt)){taskStatus="Blocked by safety policy";taskSource="Chat";mode=5}
                                    else{
                                        chatBusy=true;taskSource="Chat";taskStatus="Submitted · waiting for Cloud Brain";task=prompt;taskPlan=listOf("Understand request","Send to shared Cloud Brain","Check and display the real response");mode=2
                                        chatMessages=chatMessages+(prompt to "Thinking…")
                                        if(!privateMode)saveChatHistory(context,chatMessages)
                                        cloud.ask(prompt){ok,answer,model,plan->main.post{
                                            chatBusy=false
                                            if(!ok && (answer.contains("Session expired",true)||answer.contains("Login required",true))) cloudStatus="SESSION INVALID"
                                            val updated=chatMessages.toMutableList()
                                            if(updated.isNotEmpty())updated[updated.lastIndex]=prompt to if(ok)answer else "Cloud error: $answer"
                                            chatMessages=updated
                                            if(!privateMode)saveChatHistory(context,chatMessages)
                                            if(ok){
                                                val steps=plan?.optJSONArray("steps")
                                                taskPlan=if(steps!=null)buildList{for(i in 0 until steps.length()){val step=steps.optJSONObject(i)?:continue;add(step.optString("description").ifBlank{"Step ${i+1}"})}}else listOf("Understand request","Send to shared Cloud Brain","Check the real response")
                                                reply=answer;modelLabel="CLOUD · $model";cloudStatus="CLOUD CONNECTED";taskStatus="Completed · real cloud response received";mode=3
                                                cloud.loadMemory{saved,items->if(saved)main.post{memoryItems=items}}
                                            }else{reply=answer;taskStatus="Failed · $answer";modelLabel="CLOUD ERROR";cloudStatus="CLOUD ERROR";mode=5}
                                        }}
                                        chatDraft="";keyboard?.hide()
                                    }
                                }
                            },enabled=!chatBusy&&chatDraft.isNotBlank()){
                                if(chatBusy)CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp) else Text("SEND")
                            }
                        }
                        if(chatBusy)Text("JARVIS is contacting the real cloud brain…",color=muted,fontSize=10.sp)
                    }
                    "EDIT"->Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        Text("VIDEO WORKBENCH",color=cyan,fontSize=18.sp)
                        Text("Media3 Transformer · hardware codec export",color=muted,fontSize=11.sp)
                        Button(onClick=onPickVideo,modifier=Modifier.fillMaxWidth()){Text("SELECT CLIPS & EXPORT")}
                        Text("Current render: $renderStatus",color=Color.White)
                        Text("Implemented: sequential multi-clip montage and per-segment trim. Not implemented: multi-track compositing, animated overlays, transitions, masks, LUTs, speed ramps, captions, beat sync, stabilization and reference recreation.",color=muted,fontSize=12.sp)
                    }
                    "MEMORY"->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Text("CLOUD MEMORY VAULT",color=cyan,fontSize=18.sp)
                        Text(memoryStatus,color=muted,fontSize=11.sp)
                        memoryItems.forEachIndexed{index,item->
                            Column(Modifier.fillMaxWidth().background(panel,RoundedCornerShape(12.dp)).padding(12.dp)){
                                Text("MEMORY ${memoryItems.size-index}",color=cyan,fontSize=9.sp)
                                Text(item.second,color=Color.White,fontSize=11.sp)
                                TextButton(onClick={cloud.deleteMemory(item.first){ok->main.post{if(ok){memoryItems=memoryItems.filterNot{it.first==item.first};memoryStatus="Memory entry deleted from your cloud account."}else memoryStatus="Delete failed. Cloud did not confirm deletion."}}}){Text("DELETE FROM CLOUD",color=Color(0xFFFF9B9B),fontSize=10.sp)}
                            }
                        }
                    }
                    "VOICE"->Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        Text("TAMIL VOICE SYSTEM",color=cyan,fontSize=18.sp)
                        Text("STT: ${voice.tamilStt().message}",color=muted)
                        Text("TTS: ${voice.tamilTts().message}",color=muted)
                        Text("Kuyil male: UNAVAILABLE · Kuyil female: UNAVAILABLE · Shruti STT: ${voice.tamilStt().message}",color=Color(0xFFFFC36A),fontSize=10.sp)
                        Text("SELECT AN INSTALLED ENGINE",color=cyan,fontSize=12.sp)
                        if(installedTtsEngines.isEmpty()) Text("No Android TTS engines detected on this device.",color=muted,fontSize=11.sp)
                        installedTtsEngines.forEach { option ->
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f)){Text(option.label,color=Color.White,fontSize=11.sp);Text(option.packageName,color=muted,fontSize=9.sp)}
                                Button(onClick={
                                    selectedTtsEngine=option.packageName
                                    settingsPrefs.edit().putString("tts_engine_package",option.packageName).apply()
                                }){Text(if(selectedTtsEngine==option.packageName)"SELECTED" else "SELECT")}
                            }
                        }
                        Text("VOICE OUTPUT PROVIDER",color=cyan,fontSize=12.sp)
                        SettingChoice("Output provider",voiceOutputProvider){
                            voiceOutputProvider=if(voiceOutputProvider=="Android TTS")"ElevenLabs" else "Android TTS"
                            settingsPrefs.edit().putString("voice_output_provider",voiceOutputProvider).apply()
                        }
                        if(voiceOutputProvider=="ElevenLabs") {
                            OutlinedTextField(value=elevenLabsVoiceId,onValueChange={elevenLabsVoiceId=it;settingsPrefs.edit().putString("elevenlabs_voice_id",it.trim()).apply()},modifier=Modifier.fillMaxWidth(),label={Text("ElevenLabs voice ID")},singleLine=true)
                            Text("Uses Worker proxy only; API key remains in Cloudflare secret. Tamil model: eleven_multilingual_v2. Daily 300 / rolling 30-day 9,000 character guard.",color=muted,fontSize=9.sp)
                        }
                        Text("Selected engine: ${selectedTtsEngine.ifBlank{"None"}}",color=muted,fontSize=10.sp)
                        Text(ttsEngineStatus,color=if(ttsEngineStatus.startsWith("READY"))green else Color(0xFFFFC36A),fontSize=10.sp)
                        OutlinedButton(onClick={ttsController.speakTamilSample{status->main.post{ttsEngineStatus=status}}},modifier=Modifier.fillMaxWidth(),enabled=selectedTtsEngine.isNotBlank()){Text("TEST SELECTED TAMIL VOICE")}
                        OutlinedButton(onClick={context.startActivity(android.content.Intent("android.settings.TTS_SETTINGS"))},modifier=Modifier.fillMaxWidth()){Text("OPEN ANDROID TTS ENGINE SETTINGS")}
                        Text("Only the engine you explicitly select is initialized. Unsupported Tamil is marked unavailable; JARVIS never silently switches to Google or another voice.",color=muted,fontSize=10.sp)
                        Text("Live Tamil STT/TTS streaming and Kuyil/Shruti models are still UNFINISHED.",color=muted,fontSize=11.sp)
                    }
                    "TASKS"->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Text("TASK CONTROL",color=cyan,fontSize=18.sp)
                        Text("SOURCE · $taskSource",color=green,fontSize=10.sp)
                        Text(task.ifBlank{"No task submitted"},color=Color.White,fontSize=13.sp)
                        Text("STATUS · $taskStatus",color=muted,fontSize=11.sp)
                        Text("PLAN",color=cyan,fontSize=12.sp)
                        taskPlan.forEachIndexed{i,step->Text("${i+1}. $step",color=Color.White,fontSize=11.sp)}
                        Text("Task execution is limited to real supported cloud responses. External device actions are not claimed.",color=muted,fontSize=10.sp)
                    }
                    "SET"->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Text("SETTINGS",color=cyan,fontSize=20.sp)
                        Text("Account",color=cyan,fontSize=14.sp)
                        Text(if(authenticated)"Signed in · cloud account active" else "Signed out",color=Color.White,fontSize=11.sp)
                        Text("Voice",color=cyan,fontSize=14.sp)
                        Text("Kuyil male: UNAVAILABLE · Kuyil female: UNAVAILABLE · Shruti STT: ${voice.tamilStt().message}",color=Color(0xFFFFC36A),fontSize=10.sp)
                        Text("Installed TTS engines: ${installedTtsEngines.joinToString{it.label}.ifBlank{"None detected"}}",color=muted,fontSize=9.sp)
                        Text("Selected engine: ${selectedTtsEngine.ifBlank{"None"}}",color=muted,fontSize=9.sp)
                        Text("Voice output: $voiceOutputProvider",color=muted,fontSize=9.sp)
                        Text("Engine selection and Tamil voice test are available in the VOICE tab. Kuyil is not replaced automatically.",color=muted,fontSize=9.sp)
                        Text("Language",color=cyan,fontSize=14.sp)
                        SettingChoice("App language",languageChoice){languageChoice=when(languageChoice){"Auto detect"->"Tamil";"Tamil"->"Tanglish";else->"Auto detect"};settingsPrefs.edit().putString("language",languageChoice).apply()}
                        Text("Model",color=cyan,fontSize=14.sp)
                        SettingChoice("Inference mode",modelChoice){modelChoice=if(modelChoice=="Cloud")"Local (not ready)" else "Cloud";settingsPrefs.edit().putString("model",modelChoice).apply()}
                        Text("Memory",color=cyan,fontSize=14.sp)
                        Text("Cloud memory is account-scoped. Eligible chat interactions are saved; sensitive prompts are excluded by the Worker. View and delete entries from your cloud account.",color=muted,fontSize=10.sp)
                        OutlinedButton(onClick={tab="MEMORY";if(authenticated){memoryStatus="SYNCING CLOUD MEMORY…";cloud.loadMemory{ok,items->main.post{memoryItems=items;memoryStatus=if(ok)"${items.size} saved interactions · cloud synced" else "Could not load cloud memory."}}}},modifier=Modifier.fillMaxWidth()){Text("MANAGE CLOUD MEMORY")}
                        Text("Notifications",color=cyan,fontSize=14.sp)
                        SettingToggle("Notifications","Local preference only; notification channel is not yet wired.",notificationsOn){notificationsOn=it;settingsPrefs.edit().putBoolean("notifications",it).apply()}
                        Text("Permissions",color=cyan,fontSize=14.sp)
                        Text("Microphone permission is requested only when voice capture is integrated. Open Android app permissions to review access.",color=muted,fontSize=10.sp)
                        OutlinedButton(onClick={context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+context.packageName)))},modifier=Modifier.fillMaxWidth()){Text("OPEN ANDROID APP PERMISSIONS")}
                        Text("Theme",color=cyan,fontSize=14.sp)
                        SettingChoice("Appearance",themeChoice){themeChoice=if(themeChoice=="Dark")"System" else "Dark";settingsPrefs.edit().putString("theme",themeChoice).apply()}
                        Text("Animation level",color=cyan,fontSize=14.sp)
                        SettingChoice("Orb animation",animationChoice){animationChoice=when(animationChoice){"High"->"Balanced";"Balanced"->"Low";else->"High"};settingsPrefs.edit().putString("animation",animationChoice).apply()}
                        Text("Battery saver",color=cyan,fontSize=14.sp)
                        SettingToggle("Reduce background work","Preference saved; orb throttling is not yet connected.",batterySaver){batterySaver=it;settingsPrefs.edit().putBoolean("battery_saver",it).apply()}
                        Text("Sounds and haptics",color=cyan,fontSize=14.sp)
                        SettingToggle("UI sounds","Preference saved; sound effects are not yet wired.",soundsOn){soundsOn=it;settingsPrefs.edit().putBoolean("sounds",it).apply()}
                        SettingToggle("Haptics","Preference saved; haptic events are not yet wired.",hapticsOn){hapticsOn=it;settingsPrefs.edit().putBoolean("haptics",it).apply()}
                        Text("Auto-update",color=cyan,fontSize=14.sp)
                        SettingToggle("Check for updates automatically","Preference saved; in-app updater is not yet implemented.",autoUpdate){autoUpdate=it;settingsPrefs.edit().putBoolean("auto_update",it).apply()}
                        Text("Privacy",color=cyan,fontSize=14.sp)
                        SettingToggle("Private mode","Stops local chat-history persistence on future sends only; cloud memory policy remains server-controlled.",privateMode){privateMode=it;settingsPrefs.edit().putBoolean("private_mode",it).apply()}
                        Text("API Options",color=cyan,fontSize=14.sp)
                        Text("Optional provider key · masked input only · never written to logs or saved by this screen.",color=muted,fontSize=10.sp)
                        OutlinedTextField(value=apiKeyDraft,onValueChange={apiKeyDraft=it},modifier=Modifier.fillMaxWidth(),label={Text("API key · optional")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
                        Text("Key is held only in this screen's memory and is not connected to a provider yet.",color=muted,fontSize=9.sp)
                        Text("About",color=cyan,fontSize=14.sp)
                        Text("JARVIS ${com.kingston.jarvis.BuildConfig.VERSION_NAME} · versionCode ${com.kingston.jarvis.BuildConfig.VERSION_CODE} · build ${com.kingston.jarvis.BuildConfig.BUILD_NUMBER} · Cloud-first Android assistant",color=muted,fontSize=10.sp)
                        Text("Local model runtime, live voice, updater and several settings integrations are NOT CONNECTED.",color=muted,fontSize=9.sp)
                        Button(onClick={cloud.setEndpoint(endpoint);verifyBusy=true;connectionStatus="CHECKING CLOUD CONNECTION…";cloud.check{ok,s->main.post{verifyBusy=false;connectionStatus=s;cloudStatus=if(ok)"CLOUD CONNECTED" else "CONNECTION ERROR"}}},modifier=Modifier.fillMaxWidth(),enabled=!verifyBusy){if(verifyBusy)CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp);else Text("VERIFY CLOUD CONNECTION")}
                        if(authenticated)OutlinedButton(onClick={cloud.logout();authenticated=false;tab="LOGIN";cloudStatus="SIGNED OUT";reply="Signed out from Cloud Brain."},modifier=Modifier.fillMaxWidth()){Text("SIGN OUT")}
                    }
                    else->Column(Modifier.fillMaxSize().padding(bottom=8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Text("CLOUD BRAIN CONNECTION",color=cyan,fontSize=18.sp)
                        Text("Cloud-first · Cloudflare Workers AI + D1. The app never invents offline replies.",color=muted,fontSize=11.sp)
                        Text("ADVANCED",color=cyan,fontSize=14.sp)
                        OutlinedTextField(value=endpoint,onValueChange={endpoint=it},modifier=Modifier.fillMaxWidth(),label={Text("Cloud Brain URL")},singleLine=true)
                        Button(onClick={cloud.setEndpoint(endpoint);verifyBusy=true;connectionStatus="CHECKING CLOUD CONNECTION…";cloud.check{ok,s->main.post{verifyBusy=false;connectionStatus=s;cloudStatus=if(ok)"CLOUD CONNECTED" else "CONNECTION ERROR"}}},modifier=Modifier.fillMaxWidth(),enabled=!verifyBusy){if(verifyBusy)CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp);else Text("VERIFY CLOUD CONNECTION")}
                        Divider(color=muted.copy(alpha=.25f))
                        Text("ACCOUNT",color=cyan,fontSize=14.sp)
                        Text(if(authenticated)"Signed in to the cloud brain." else "Signed out.",color=muted,fontSize=11.sp)
                        if(authenticated)Button(onClick={cloud.logout();authenticated=false;tab="LOGIN";cloudStatus="SIGNED OUT";reply="Signed out from Cloud Brain."},modifier=Modifier.fillMaxWidth()){Text("SIGN OUT")}
                        Divider(color=muted.copy(alpha=.25f))
                        Text("OPTIONAL LOCAL MODEL",color=cyan,fontSize=14.sp)
                        Text("Qwen3.5-0.8B Q4_0 · 563 MB · Apache-2.0",color=Color.White,fontSize=11.sp)
                        Text(localModelStatus,color=muted,fontSize=10.sp)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Button(onClick={localModel.start();localModelStatus="DOWNLOAD QUEUED"},modifier=Modifier.weight(1f),enabled=!localModel.downloaded()&&!localModelStatus.startsWith("DOWNLOADING")&&!localModelStatus.startsWith("DOWNLOAD PENDING")){Text("DOWNLOAD MODEL")}
                            Button(onClick={localModel.delete();localModelStatus="DELETED · OFF";useLocalModel=false},modifier=Modifier.weight(1f),enabled=localModel.downloaded()||localModelStatus.startsWith("DOWNLOADING")){Text("DELETE")}
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                            Text("Use local model",color=muted,fontSize=11.sp)
                            Switch(checked=useLocalModel,onCheckedChange={requested->localModel.setEnabled(requested);useLocalModel=localModel.enabled()},enabled=false)
                        }
                        Text("Local inference engine is not integrated yet. The switch stays OFF; cloud replies are never silently replaced.",color=muted,fontSize=10.sp)
                        Text("Banking/payment actions: BLOCKED",color=green,fontSize=11.sp)
                    }
                }
            }
            if(authenticated) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){listOf("LIVE","CHAT","VOICE").forEach{label->TextButton(onClick={tab=label;mode=if(label=="LIVE")0 else if(label=="VOICE")1 else 0}){Text(label,color=if(tab==label)cyan else muted,fontSize=11.sp)}}}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){Image(painterResource(R.drawable.kingston_logo),contentDescription="Kingston creator logo",modifier=Modifier.size(18.dp));Spacer(Modifier.width(5.dp));Text("Made by Kingston",color=muted,fontSize=10.sp)}
        }
    }
}
