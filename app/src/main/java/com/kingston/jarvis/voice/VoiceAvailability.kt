package com.kingston.jarvis.voice

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import java.io.File

data class VoiceStatus(val available:Boolean,val message:String)
class VoiceAvailability(private val context:Context){
 fun tamilStt()=check("models/shruti-tamil","Shruti Tamil STT")
 fun tamilTts()=check("models/kuyil","Kuyil Tamil TTS")
 fun installedTtsEngines():List<TtsEngineOption> = try {
  context.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE),0)
   .mapNotNull { info ->
    val service=info.serviceInfo ?: return@mapNotNull null
    TtsEngineOption(service.packageName, info.loadLabel(context.packageManager)?.toString()?.takeIf{it.isNotBlank()} ?: service.packageName)
   }.distinctBy{it.packageName}.sortedBy{it.label.lowercase()}
 } catch(_:Exception){emptyList()}
 private fun check(path:String,name:String):VoiceStatus{val f=File(context.filesDir,path);return if(f.exists()&&f.walkTopDown().any{it.isFile})VoiceStatus(true,"$name model files found") else VoiceStatus(false,"$name is not installed. No Google voice or alternate model will be substituted.")}
}
