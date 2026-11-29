package com.kingston.jarvis
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kingston.jarvis.brain.BrainCore
import com.kingston.jarvis.media.VideoEditor
import com.kingston.jarvis.media.VideoSegment
import com.kingston.jarvis.security.SafetyPolicy
import com.kingston.jarvis.ui.OrbView
import com.kingston.jarvis.voice.VoiceAvailability
private val bg=Color(0xFF030811);private val panel=Color(0xFF0A1728);private val cyan=Color(0xFF00D9FF);private val muted=Color(0xFF7C9CB5)
class MainActivity:ComponentActivity(){
 private var status by mutableStateOf("SYSTEM ONLINE · LOCAL MODE")
 private val pickVideo=registerForActivityResult(ActivityResultContracts.GetMultipleContents()){uris:List<Uri>->if(uris.isNotEmpty())VideoEditor(this).exportSequence(uris.map{VideoSegment(it)},{status=it},{r->status=if(r.isSuccess)"Saved: ${r.getOrNull()?.name}" else "Render error: ${r.exceptionOrNull()?.message}"})}
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{JarvisApp(onPickVideo={pickVideo.launch("video/*")},status=status)}}
}
@Composable private fun JarvisApp(onPickVideo:()->Unit,status:String){
 val context=androidx.compose.ui.platform.LocalContext.current;val brain=remember{BrainCore(context)};val voice=remember{VoiceAvailability(context)}
 var tab by remember{mutableStateOf("CORE")};var mode by remember{mutableIntStateOf(0)};var input by remember{mutableStateOf("")};var reply by remember{mutableStateOf("JARVIS CORE READY. LOCAL MODEL NOT CONFIGURED.")};var messages by remember{mutableStateOf(listOf("JARVIS: Systems initialized."))};var task by remember{mutableStateOf("No active task")}
 MaterialTheme(colorScheme=darkColorScheme(background=bg,surface=panel,primary=cyan,onBackground=Color.White,onSurface=Color.White)){
  Column(Modifier.fillMaxSize().background(bg).padding(16.dp)){
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Column{Text("J A R V I S",color=cyan,fontSize=23.sp);Text(status,color=muted,fontSize=9.sp)};Text("● SECURE LOCAL",color=Color(0xFF5DE5B1),fontSize=10.sp)}
   Spacer(Modifier.height(8.dp))
   Box(Modifier.weight(1f).fillMaxWidth()){
    when(tab){
     "CORE"->Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.fillMaxSize()){
      Box(Modifier.weight(.8f).fillMaxWidth(),contentAlignment=Alignment.Center){AndroidView(factory={OrbView(it)},modifier=Modifier.fillMaxSize(),update={it.setMode(mode)});Column(horizontalAlignment=Alignment.CenterHorizontally){Text("NEURAL CORE",color=cyan,fontSize=12.sp);Text("3D PARTICLE REACTOR",color=muted,fontSize=9.sp)}}
      Text(reply,color=Color.White,fontSize=13.sp);Spacer(Modifier.height(12.dp))
      Row(verticalAlignment=Alignment.CenterVertically){BasicTextField(value=input,onValueChange={input=it},modifier=Modifier.weight(1f).background(panel,RoundedCornerShape(20.dp)).padding(14.dp),textStyle=TextStyle(color=Color.White,fontSize=14.sp),decorationBox={inner->if(input.isEmpty())Text("Ask JARVIS…",color=muted);inner()});Spacer(Modifier.width(8.dp));Button(onClick={if(input.isNotBlank()){if(!SafetyPolicy.authorize(input))reply="BLOCKED: financial actions are disabled." else{val p=brain.plan(input);task=p.steps.first().description;reply=brain.answer(input);messages=messages+listOf("YOU: $input","JARVIS: $reply")};input=""}},colors=ButtonDefaults.buttonColors(containerColor=cyan,contentColor=bg)){Text("SEND")}}
     }
     "EDIT"->Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp)){Text("VIDEO WORKBENCH",color=cyan,fontSize=18.sp);Text("Media3 Transformer · hardware codec export",color=muted,fontSize=11.sp);Button(onClick=onPickVideo,modifier=Modifier.fillMaxWidth()){Text("SELECT CLIPS & EXPORT")};Text("Current render: $status",color=Color.White);Text("Current engine supports multi-clip sequential montage, per-segment trim points and MediaCodec export. Multi-track overlays, keyframes, masks, LUTs, transitions, speed ramps and reference matching remain future work.",color=muted,fontSize=12.sp)}
     "MEMORY"->Column(Modifier.fillMaxSize()){Text("MEMORY VAULT",color=cyan,fontSize=18.sp);brain.memorySnapshot().forEach{(k,v)->Text("$k · $v",color=Color.White,modifier=Modifier.padding(8.dp))};Button(onClick={brain.remember("last_opened","JARVIS core")}){Text("SAVE CURRENT PREFERENCE")}}
     "VOICE"->Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp)){Text("TAMIL VOICE SYSTEM",color=cyan,fontSize=18.sp);val stt=voice.tamilStt();val tts=voice.tamilTts();Text("STT: ${stt.message}",color=muted);Text("TTS: ${tts.message}",color=muted);Text("No Google TTS or silent voice substitution.",color=muted,fontSize=12.sp)}
     "TASKS"->Column(Modifier.fillMaxSize()){Text("TASK CONTROL",color=cyan,fontSize=18.sp);Text(task,color=Color.White);messages.takeLast(20).forEach{Text(it,color=muted,fontSize=11.sp,modifier=Modifier.padding(vertical=4.dp))}}
     else->Column(Modifier.fillMaxSize()){Text("SYSTEM SETTINGS",color=cyan,fontSize=18.sp);Text("Banking/payment actions: BLOCKED",color=Color.Green);Text("Offline-first · no API keys · no paid providers",color=muted);Text("Package: com.kingston.jarvis",color=muted);Text("Version 1.0.0 · Owner build",color=muted);Text("Cloud sync and invite authentication require backend deployment and are not active in this APK.",color=muted,fontSize=12.sp)}
    }
   }
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){listOf("CORE","EDIT","VOICE","MEMORY","TASKS","SET").forEach{label->TextButton(onClick={tab=label;mode=when(label){"VOICE"->1;"TASKS"->2;"EDIT"->3;else->0}}){Text(label,color=if(tab==label)cyan else muted,fontSize=10.sp)}}}
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){Image(painterResource(R.drawable.kingston_logo),contentDescription="Kingston creator logo",modifier=Modifier.size(18.dp));Spacer(Modifier.width(5.dp));Text("Made by Kingston",color=muted,fontSize=10.sp)}
  }
 }
}
