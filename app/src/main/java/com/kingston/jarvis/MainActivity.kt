package com.kingston.jarvis

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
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

private val bg=Color(0xFF030811)
private val panel=Color(0xFF0A1728)
private val cyan=Color(0xFF00D9FF)
private val muted=Color(0xFF7C9CB5)
private val green=Color(0xFF59E6B5)

class MainActivity:ComponentActivity(){
    private var renderStatus by mutableStateOf("No render started")
    private val pickVideo=registerForActivityResult(ActivityResultContracts.GetMultipleContents()){uris:List<Uri>->
        if(uris.isNotEmpty())VideoEditor(this).exportSequence(uris.map{VideoSegment(it)},{renderStatus=it},{r->renderStatus=if(r.isSuccess)"Saved: ${r.getOrNull()?.name}" else "Render error: ${r.exceptionOrNull()?.message}"})
    }
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{JarvisApp(onPickVideo={pickVideo.launch("video/*")},renderStatus=renderStatus)}}
}

@Composable private fun JarvisApp(onPickVideo:()->Unit,renderStatus:String){
    val context=androidx.compose.ui.platform.LocalContext.current
    val cloud=remember{CloudBrainClient(context)}
    val localModel=remember{LocalModelManager(context)}
    val voice=remember{VoiceAvailability(context)}
    var authenticated by remember{mutableStateOf(cloud.isLoggedIn())}
    var tab by remember{mutableStateOf(if(authenticated)"CORE" else "LOGIN")}
    var mode by remember{mutableIntStateOf(0)}
    var input by remember{mutableStateOf("")}
    var reply by remember{mutableStateOf("Use your account credentials or an owner-issued invite code.")}
    var cloudStatus by remember{mutableStateOf(if(authenticated)"CONNECTING TO CLOUD" else "SIGNED OUT")}
    var connectionStatus by remember{mutableStateOf("CLOUD URL NOT SET")}
    var modelLabel by remember{mutableStateOf("NO MODEL RESPONSE")}
    var task by remember{mutableStateOf("No active task")}
    var messages by remember{mutableStateOf(emptyList<String>())}
    var memoryItems by remember{mutableStateOf(emptyList<String>())}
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
    LaunchedEffect(Unit){
        if(endpoint.isNotBlank())cloud.check{ok,s->main.post{
            connectionStatus=s
            if(authenticated)cloudStatus=if(ok)"CLOUD CONNECTED" else "CONNECTION ERROR"
        }}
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
                if(authenticated) Column(horizontalAlignment=Alignment.End){Text("● CLOUD SESSION",color=green,fontSize=9.sp);Text(modelLabel,color=muted,fontSize=8.sp,maxLines=1)}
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
                                            if(ok){authenticated=true;tab="CORE";cloudStatus="CLOUD CONNECTED";modelLabel="CLOUD SESSION · READY"}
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
                                            if(ok){authenticated=true;tab="CORE";cloudStatus="CLOUD CONNECTED";modelLabel="CLOUD SESSION · READY"}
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
                    "CORE"->Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally){
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
                            val orbSize=maxWidth*0.62f
                            AndroidView(factory={ctx->OrbView(ctx).also{view->view.setFrameListener{ms,f->frameMs=ms;fps=f}}},modifier=Modifier.size(orbSize),update={it.setMode(mode)})
                        }
                        Text(when(mode){1->"LISTENING";2->"THINKING";3->"SPEAKING";4->"WORKING";5->"ERROR";else->"IDLE"},color=when(mode){2->Color(0xFFBD82FF);3->Color(0xFFFFC36A);5->Color(0xFFFF6675);else->cyan},fontSize=12.sp)
                        Text(if(fps>0)"${fps} FPS · ${"%.1f".format(frameMs)} ms/frame" else "GPU FRAME METRICS · WAITING",color=muted,fontSize=9.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(reply,color=Color.White,fontSize=12.sp,maxLines=3)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment=Alignment.CenterVertically){
                            BasicTextField(value=input,onValueChange={input=it},modifier=Modifier.weight(1f).background(panel,RoundedCornerShape(20.dp)).padding(14.dp),textStyle=TextStyle(color=Color.White,fontSize=14.sp),decorationBox={inner->if(input.isEmpty())Text("Ask JARVIS…",color=muted);inner()})
                            Spacer(Modifier.width(8.dp))
                            Button(onClick={
                                val prompt=input.trim()
                                if(prompt.isNotEmpty()){
                                    if(!SafetyPolicy.authorize(prompt)){reply="BLOCKED: financial actions are disabled.";mode=5}
                                    else{
                                        mode=2;task=prompt;reply="Cloud Brain is preparing a response…"
                                        cloud.ask(prompt){ok,answer,model->main.post{
                                            if(ok){reply=answer;modelLabel="CLOUD · $model";cloudStatus="CLOUD CONNECTED";mode=3;messages=messages+listOf("YOU: $prompt","JARVIS: $answer");cloud.loadMemory{saved,items->if(saved)main.post{memoryItems=items}}}
                                            else{reply=answer;modelLabel="NO MODEL RESPONSE";cloudStatus=if(answer.contains("limit",true))"CLOUD LIMIT REACHED" else "CLOUD ERROR";mode=5}
                                        }}
                                    }
                                    input=""
                                }
                            },colors=ButtonDefaults.buttonColors(containerColor=cyan,contentColor=bg)){Text("SEND")}
                        }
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
                                Text("INTERACTION ${memoryItems.size-index}",color=cyan,fontSize=9.sp)
                                Text(item,color=Color.White,fontSize=11.sp)
                            }
                        }
                    }
                    "VOICE"->Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        Text("TAMIL VOICE SYSTEM",color=cyan,fontSize=18.sp)
                        Text("STT: ${voice.tamilStt().message}",color=muted)
                        Text("TTS: ${voice.tamilTts().message}",color=muted)
                        Text("Live Tamil STT/TTS streaming is not connected yet. No Google TTS and no silent voice substitution.",color=muted,fontSize=12.sp)
                    }
                    "TASKS"->Column(Modifier.fillMaxSize()){Text("TASK CONTROL",color=cyan,fontSize=18.sp);Text(task,color=Color.White);messages.takeLast(20).forEach{Text(it,color=muted,fontSize=11.sp,modifier=Modifier.padding(vertical=4.dp))}}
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
            if(authenticated) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){listOf("CORE","EDIT","VOICE","MEMORY","TASKS","SET").forEach{label->TextButton(onClick={tab=label;mode=when(label){"VOICE"->1;"TASKS"->4;"EDIT"->4;else->0}}){Text(label,color=if(tab==label)cyan else muted,fontSize=10.sp)}}}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){Image(painterResource(R.drawable.kingston_logo),contentDescription="Kingston creator logo",modifier=Modifier.size(18.dp));Spacer(Modifier.width(5.dp));Text("Made by Kingston",color=muted,fontSize=10.sp)}
        }
    }
}
