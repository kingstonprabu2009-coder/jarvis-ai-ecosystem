package com.kingston.jarvis.brain

import android.content.Context
import org.json.JSONObject
import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.CancellationException

class CloudBrainClient(context: Context) {
    private val prefs=context.getSharedPreferences("jarvis_cloud_v1",Context.MODE_PRIVATE)
    private val secureStore=com.kingston.jarvis.security.SecureApiKeyStore(context.applicationContext)
    @Volatile private var sessionExpiredListener:(()->Unit)?=null
    @Volatile private var cachedUserId:Long?=null

    fun setSessionExpiredListener(listener:(()->Unit)?){sessionExpiredListener=listener}
    fun invalidateSession(reason:String){
        cachedUserId=0L
        cancelChatRequests()
        cancelDashboardRequests()
        cancelVoiceRequests()
        secureStore.delete(SESSION_KEY)
        prefs.edit().remove("token").remove("token_expires_at_ms").remove("role").remove("email").remove("user_id").apply()
        com.kingston.jarvis.voice.LiveDiagnosticsLog.record("cloud_session_expired",reason)
        runCatching{sessionExpiredListener?.invoke()}
    }
    companion object { const val DEFAULT_ENDPOINT = "https://jarvis-cloud-brain-v2-20261129.kingstonprabu2009.workers.dev"; private const val SESSION_KEY = "jarvis_cloud_session" }
    private val executor=Executors.newSingleThreadExecutor()
    // Keep live voice requests off the general account/settings queue so unrelated work
    // cannot delay transcription or the next brain reply.
    private val voiceExecutor=Executors.newSingleThreadExecutor()
    private val dashboardExecutor=Executors.newSingleThreadExecutor()
    private val dashboardLock=Any()
    @Volatile private var dashboardGeneration=0L
    @Volatile private var activeDashboardConnection:HttpURLConnection?=null
    private val chatLock=Any()
    @Volatile private var chatGeneration=0L
    @Volatile private var activeChatConnection:HttpURLConnection?=null
    fun cancelChatRequests(){
        synchronized(chatLock){chatGeneration++;activeChatConnection?.disconnect();activeChatConnection=null}
    }
    private fun chatRequestCurrent(epoch:Long)=RequestGenerationPolicy.isCurrent(epoch,chatGeneration)
    private val voiceLock=Any()
    @Volatile private var voiceGeneration=0L
    @Volatile private var activeVoiceConnection:HttpURLConnection?=null
    fun cancelVoiceRequests(){
        synchronized(voiceLock){
            voiceGeneration++
            activeVoiceConnection?.disconnect()
            activeVoiceConnection=null
        }
    }
    private fun voiceRequestCurrent(epoch:Long)=epoch==voiceGeneration

    /** One-shot dashboard advice. Reads the server's actual daily usage first; never retries 429/503. */
    fun askDashboardAdvice(prompt:String, callback:(Boolean,String,String)->Unit){
        val epoch=dashboardGeneration
        dashboardExecutor.execute {
            var usageCompleted=false
            fun finish(ok:Boolean,message:String,kind:String){ if(epoch==dashboardGeneration) callback(ok,message,kind) }
            try {
                if(!dashboardCurrent(epoch)) return@execute
                if(token().isBlank()){logDashboardUsage("usage",0,-1,"auth_required");finish(false,"tips ippo kedaikala","auth_required");return@execute}
                val usage=request("/v1/usage","GET",null,true,dashboardEpoch=epoch)
                val used=usage.optInt("used_neurons",0)
                val limit=usage.optInt("daily_limit",0)
                usageCompleted=true
                logDashboardUsage("usage",0,used,"ok")
                if(limit<=0 || used.toLong()*100L >= limit.toLong()*80L){
                    finish(false,"Daily Neurons budget 80% reach aachu; heavy tips request pause panniten.","budget_guard");return@execute
                }
                if(!dashboardCurrent(epoch))return@execute
                val payload=JSONObject().put("prompt",prompt)
                val answer=request("/v1/brain/ask","POST",payload,true,dashboardEpoch=epoch,readTimeoutMs=60000)
                val status=answer.optString("status")
                if(status!="ok"){
                    finish(false,"tips ippo kedaikala","rejected");return@execute
                }
                val text=answer.optString("answer").trim()
                if(text.isBlank()){
                    finish(false,"tips ippo kedaikala","empty");return@execute
                }
                finish(true,text,"ok")
            }catch(error:Exception){
                val status=Regex("(?i)HTTP\\s+(\\d{3})").find(error.message.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()
                if(!usageCompleted)logDashboardUsage("usage",0,-1,when(status){429->"http_429";503->"http_503";else->"failed"})
                finish(false,"tips ippo kedaikala",if(status==429)"http_429" else if(status==503)"http_503" else "failed")
            }
        }
    }
    /** Search summaries use the existing open-model brain route only after the shared 80% Neuron check. */
    fun summarizeOpenSearch(prompt:String,callback:(Boolean,String,String)->Unit){
        val epoch=dashboardGeneration
        dashboardExecutor.execute {
            fun finish(ok:Boolean,message:String,kind:String){if(epoch==dashboardGeneration)callback(ok,message,kind)}
            try {
                if(!dashboardCurrent(epoch))return@execute
                if(token().isBlank()){finish(false,"ippo mudiyala","auth_required");return@execute}
                var usageAttempt=0
                var usage:JSONObject?=null
                while(usage==null){
                    try{usage=request("/v1/usage","GET",null,true,dashboardEpoch=epoch)}
                    catch(error:Exception){
                        val status=Regex("(?i)HTTP\\s+(\\d{3})").find(error.message.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()
                        if(usageAttempt==0&&(status==429||status==503||error is java.io.IOException)){usageAttempt++;Thread.sleep(500L);continue}
                        throw error
                    }
                }
                val usageResult=usage?:throw IllegalStateException("usage unavailable")
                val used=usageResult.optInt("used_neurons",0);val limit=usageResult.optInt("daily_limit",0)
                logDashboardUsage("search_usage",0,used,"ok")
                if(limit<=0||used.toLong()*100L>=limit.toLong()*80L){finish(false,"Neuron 80% limit reach aachu; search summary pause panniten.","budget_guard");return@execute}
                var attempt=0
                while(attempt<2){
                    try {
                        if(!dashboardCurrent(epoch))return@execute
                        val payload=JSONObject().put("prompt","Use an open-weight/open-source model only. Do not use a proprietary model. Summarize the following public search metadata in exactly 3-4 short sentences in natural Tamil/Thanglish. Mention source names and preserve source URLs as attribution. Do not invent facts.\n"+prompt)
                        val result=request("/v1/brain/ask","POST",payload,true,dashboardEpoch=epoch,readTimeoutMs=60000)
                        if(result.optString("status")!="ok")throw IllegalStateException("unavailable")
                        val answer=result.optString("answer").trim();if(answer.isBlank())throw IllegalStateException("empty")
                        val sentences=answer.split(Regex("(?<=[.!?।])\\s+|\\n+")).map{it.trim()}.filter{it.isNotBlank()}
                        if(sentences.size !in 3..4)throw IllegalStateException("summary_format")
                        finish(true,answer,"ok");return@execute
                    }catch(error:Exception){
                        val status=Regex("(?i)HTTP\\s+(\\d{3})").find(error.message.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()
                        if(attempt==0&&(status==429||status==503||error is java.io.IOException)){attempt++;Thread.sleep(500L);continue}
                        throw error
                    }
                }
                finish(false,"ippo mudiyala","unavailable")
            }catch(error:Exception){
                val status=Regex("(?i)HTTP\\s+(\\d{3})").find(error.message.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()
                finish(false,"ippo mudiyala",if(status==429)"http_429" else if(status==503)"http_503" else "unavailable")
            }
        }
    }
    fun cancelDashboardRequests(){
        synchronized(dashboardLock){dashboardGeneration++;activeDashboardConnection?.disconnect();activeDashboardConnection=null}
    }
    private fun dashboardCurrent(epoch:Long)=epoch==dashboardGeneration
    private fun logDashboardUsage(route:String,delta:Int,total:Int,status:String){
        val prefs=this.prefs
        synchronized(dashboardLock){
            val key="dashboard_neuron_log"
            val rows=runCatching{org.json.JSONArray(prefs.getString(key,"[]")?:"[]")}.getOrDefault(org.json.JSONArray())
            rows.put(JSONObject().put("at",System.currentTimeMillis()).put("route",route).put("neurons_delta",delta.coerceAtLeast(0)).put("used_neurons",total).put("status",status))
            while(rows.length()>200) rows.remove(0)
            prefs.edit().putString(key,rows.toString()).apply()
        }
    }
    fun endpoint():String {
        val configured=prefs.getString("endpoint",DEFAULT_ENDPOINT)?.trim().orEmpty().ifBlank{DEFAULT_ENDPOINT}.trimEnd('/')
        return configured.takeIf(CloudSessionPolicy::validEndpoint) ?: DEFAULT_ENDPOINT
    }
    fun token():String {
        val legacy=prefs.getString("token","").orEmpty()
        if(legacy.isNotBlank()) {
            // Never keep a bearer token in ordinary SharedPreferences. Legacy plaintext sessions are invalidated.
            prefs.edit().remove("token").remove("token_expires_at_ms").remove("role").remove("email").commit()
            return ""
        }
        val current=secureStore.get(SESSION_KEY).orEmpty()
        if(current.isBlank())return ""
        val expiresAt=prefs.getLong("token_expires_at_ms",0L)
        if(!CloudSessionPolicy.isSessionValid(current,expiresAt,System.currentTimeMillis())){
            invalidateSession("local_expiry_or_legacy_session")
            return ""
        }
        return current
    }
    fun setEndpoint(value:String):Boolean {
        val normalized=value.trim().trimEnd('/')
        if(!CloudSessionPolicy.validEndpoint(normalized))return false
        if(normalized!=endpoint())invalidateSession("endpoint_changed")
        prefs.edit().putString("endpoint",normalized).apply()
        return true
    }
    private fun persistSession(response:JSONObject,email:String?=null) {
        val value=response.optString("access_token").takeIf{it.isNotBlank()} ?: throw IllegalStateException("Cloud login response did not include an access token.")
        val expiry=CloudSessionPolicy.expiryAt(System.currentTimeMillis(),response.optLong("expires_in",0L))
            ?: throw IllegalStateException("Cloud login response did not include a valid finite session expiry.")
        secureStore.put(SESSION_KEY,value)
        val userId=response.optLong("user_id",prefs.getLong("user_id",0L))
        val edit=prefs.edit().remove("token").putLong("token_expires_at_ms",expiry).putString("role",response.optString("role","user"))
        if(userId>0L)edit.putLong("user_id",userId)
        if(!email.isNullOrBlank())edit.putString("email",email)
        edit.apply()
        cachedUserId=userId.coerceAtLeast(0L)
    }
    fun currentUserId():Long {
        val expiry=prefs.getLong("token_expires_at_ms",0L)
        if(expiry<=System.currentTimeMillis()){cachedUserId=0L;return 0L}
        cachedUserId?.let{return it}
        val resolved=if(secureStore.get(SESSION_KEY).isNullOrBlank())0L else prefs.getLong("user_id",0L).coerceAtLeast(0L)
        cachedUserId=resolved
        return resolved
    }
    fun currentUserNamespace():String = CloudSessionPolicy.accountNamespace(endpoint(),currentUserId())
    fun model()=prefs.getString("model","").orEmpty()
    fun isLoggedIn()=token().isNotBlank()
    fun role()=if(isLoggedIn())prefs.getString("role","user").orEmpty() else "user"
    fun isAdmin()=isLoggedIn()&&(role()=="admin"||role()=="owner")
    fun logout(){
        val session=token()
        cachedUserId=0L
        cancelChatRequests()
        cancelDashboardRequests()
        cancelVoiceRequests()
        secureStore.delete(SESSION_KEY)
        prefs.edit().remove("token").remove("token_expires_at_ms").remove("role").remove("email").remove("user_id").apply()
        if(session.isNotBlank())executor.execute{runCatching{request("/v1/auth/logout","POST",null,true,authTokenOverride=session)}}
    }
    /** Health-only status ping; never reads account/memory tables or invokes Workers AI. */
    fun checkHealth(callback:(Boolean,String)->Unit){
        executor.execute { try {
            val health=request("/health","GET",null,false)
            if(health.optString("status")!="ok") throw IllegalStateException("Health endpoint did not return status=ok")
            callback(true,"HEALTH OK · ${health.optString("model","Cloud model unavailable")}")
        } catch(e:Exception) { callback(false,"HEALTH FAILED · ${e.message?:"Connection failed"}") } }
    }
    /** Checks public health and one small authenticated profile read; never calls the model. */
    fun testConnection(callback:(Boolean,String)->Unit){
        executor.execute {
            val started=System.nanoTime()/1_000_000L
            try {
                val health=request("/health","GET",null,false,readTimeoutMs=8000)
                if(health.optString("status")!="ok") throw IllegalStateException("Health check returned an unexpected response")
                if(token().isBlank()) throw IllegalStateException("AUTH_REQUIRED")
                request("/v1/profile","GET",null,true,readTimeoutMs=8000)
                callback(true,"OK · health + authenticated session · ${System.nanoTime()/1_000_000L-started} ms")
            } catch(e:Exception) {
                val detail=e.message.orEmpty()
                val status=when { detail.contains("AUTH_REQUIRED") || detail.contains("Session expired",true) || detail.contains("Login required",true) -> "401 · sign in again"; detail.contains("429") -> "429 · rate limited"; detail.contains("timeout",true) || detail.contains("timed out",true) -> "timeout"; Regex("HTTP (\\d{3})").find(detail)?.groupValues?.get(1)!=null -> "HTTP ${Regex("HTTP (\\d{3})").find(detail)!!.groupValues[1]}"; else -> "connection failed" }
                callback(false,"$status · ${System.nanoTime()/1_000_000L-started} ms")
            }
        }
    }

    fun check(callback:(Boolean,String)->Unit){
        executor.execute { try {
            val health=request("/health","GET",null,false)
            if(health.optString("status")!="ok") throw IllegalStateException("Health endpoint did not return status=ok")
            val model=health.optString("model","Cloud model unavailable")
            if(token().isBlank()) callback(false,"HEALTH OK · SESSION SIGNED OUT · model=$model")
            else try {
                request("/v1/memory","GET",null,true)
                val profile=request("/v1/profile","GET",null,true)
                prefs.edit().putString("role",profile.optString("role","user")).apply()
                callback(true,"HEALTH OK · SESSION VALID · model=$model")
            } catch(e:Exception) {
                callback(false,"HEALTH OK · SESSION INVALID · ${e.message?:"token rejected"} · model=$model")
            }
        } catch(e:Exception){callback(false,"HEALTH FAILED · "+(e.message?: "Connection failed"))} }
    }
    fun transcribeAudio(wav:ByteArray,callback:(Boolean,String,String)->Unit){
        val epoch=voiceGeneration
        voiceExecutor.execute { try {
            if(!voiceRequestCurrent(epoch)) return@execute
            if(token().isBlank()) throw IllegalStateException("Cloud session token is missing")
            val result=requestAudio("/v1/voice/stt",wav,epoch)
            val transcript=result.optString("transcript").trim()
            if(result.optString("status")!="ok"||transcript.isBlank())throw IllegalStateException(result.optString("error","STT returned no transcript")+" "+result.optString("detail",""))
            if(voiceRequestCurrent(epoch)) callback(true,transcript,"Whisper Tamil · ${result.optLong("latency_ms",-1)} ms")
        } catch(e:Exception){if(voiceRequestCurrent(epoch)) callback(false,"",e.message?:"Tamil STT request failed")} }
    }
    fun askVoice(prompt:String,audioSeconds:Double=0.0,callback:(Boolean,String,String,JSONObject?,Long)->Unit){
        val epoch=voiceGeneration
        voiceExecutor.execute { try {
            if(!voiceRequestCurrent(epoch)) return@execute
            if(token().isBlank()) throw IllegalStateException("Sign in to the cloud brain in Settings first.")
            val r=request("/v1/brain/ask","POST",JSONObject().put("prompt",prompt).put("voice_mode",true).put("audio_seconds",audioSeconds.coerceIn(0.0,60.0)),true,epoch,120000)
            if(!voiceRequestCurrent(epoch)) return@execute
            val status=r.optString("status")
            if(status!="ok")throw IllegalStateException(r.optString("limit_message").ifBlank{r.optString("answer",r.optString("error","Cloud did not generate a reply"))})
            val answer=r.optString("answer")
            if(answer.isBlank())throw IllegalStateException("Cloud returned an empty response; no answer shown.")
            val route=r.optJSONObject("route")
            callback(true,answer,route?.optString("model","Cloud model")?:"Cloud model",r.optJSONObject("plan"),r.optLong("worker_model_time_ms",-1L))
        }catch(e:Exception){if(voiceRequestCurrent(epoch)) callback(false,e.message?:"Cloud error","",null,-1L)} }
    }
    /** Streams SSE with one automatic retry if no first delta arrives before its deadline. */
    fun askVoiceStream(
        prompt:String,
        audioSeconds:Double=0.0,
        firstDeltaTimeoutMs:Long=8_000L,
        onDelta:(String)->Unit,
        onRetry:(Int,String)->Unit = { _, _ -> },
        callback:(Boolean,String,String,JSONObject?,Long)->Unit,
    ){
        val epoch=voiceGeneration
        voiceExecutor.execute {
            var lastError="Cloud streaming failed"
            for(attempt in 0..1){
                var connection:HttpURLConnection?=null
                var firstDelta=false
                val attemptStarted=System.nanoTime()/1_000_000L
                try {
                    if(!voiceRequestCurrent(epoch)) return@execute
                    val auth=token();if(auth.isBlank())throw IllegalStateException("AUTH_REQUIRED")
                    val conn=URL(endpoint()+"/v1/brain/ask/stream").openConnection() as HttpURLConnection
                    connection=conn
                    synchronized(voiceLock){if(!voiceRequestCurrent(epoch))throw CancellationException("Voice session stopped");activeVoiceConnection=conn}
                    val deadline=firstDeltaTimeoutMs.coerceIn(1_000L,60_000L)
                    conn.requestMethod="POST";conn.connectTimeout=minOf(9_000L,deadline).toInt();conn.readTimeout=deadline.toInt();conn.doOutput=true;conn.useCaches=false
                    conn.setRequestProperty("Accept","text/event-stream");conn.setRequestProperty("Content-Type","application/json; charset=utf-8");conn.setRequestProperty("Authorization","Bearer $auth")
                    val bytes=JSONObject().put("prompt",prompt).put("audio_seconds",audioSeconds.coerceIn(0.0,60.0)).toString().toByteArray(Charsets.UTF_8)
                    conn.setFixedLengthStreamingMode(bytes.size);conn.outputStream.use{it.write(bytes)}
                    val code=conn.responseCode
                    logDashboardUsage("brain_ask_stream",0,-1,if(code in 200..299)"accepted" else "http_$code")
                    if(code==404||code==405) throw IllegalStateException("Live streaming endpoint is unavailable (HTTP $code). Buffered fallback is disabled; the current Cloud Worker must support true SSE streaming.")
                    if(code !in 200..299){
                        if(code==401) invalidateSession("http_401 path=/v1/brain/ask/stream")
                        val body=conn.errorStream?.bufferedReader()?.use{it.readText()}?:"{}"
                        val error=runCatching{JSONObject(body)}.getOrDefault(JSONObject())
                        if(code==503){
                            val stage=error.optString("stage").ifBlank{error.optString("failure_phase").ifBlank{"unknown"}}
                            val reasonCode=error.optString("reason").ifBlank{error.optString("failure_reason").ifBlank{error.optString("error_code").ifBlank{"unknown"}}}
                            com.kingston.jarvis.voice.LiveDiagnosticsLog.record("http_503", "path=/v1/brain/ask/stream stage=$stage reason=$reasonCode")
                        }
                        val reason=error.optString("limit_message").ifBlank{error.optString("error").ifBlank{error.optString("answer","Request rejected")}}
                        throw IllegalStateException("HTTP $code: $reason")
                    }
                    var event="";val data=StringBuilder();var answer="";var model="Cloud model";var workerModelMs=-1L;var completed=false
                    fun dispatch(){
                        if(data.isEmpty())return
                        val payload=data.toString().trim();data.setLength(0)
                        when(event){
                            "delta"->{
                                val delta=try { JSONObject(payload).optString("text") } catch (e: Exception) { throw IllegalStateException("MALFORMED_SSE: invalid delta JSON", e) }
                                if(delta.isNotEmpty()&&voiceRequestCurrent(epoch)){
                                    if(!firstDelta){firstDelta=true;conn.readTimeout=120_000}
                                    answer+=delta;onDelta(delta)
                                }
                            }
                            "done"->{val result=try { JSONObject(payload) } catch (e: Exception) { throw IllegalStateException("MALFORMED_SSE: invalid done JSON", e) };answer=result.optString("answer",answer).ifBlank{answer};model=result.optString("model",model);workerModelMs=result.optLong("worker_model_time_ms",-1L);completed=true}
                            "error"->{val result=try { JSONObject(payload) } catch (e: Exception) { throw IllegalStateException("MALFORMED_SSE: invalid error JSON", e) };throw IllegalStateException(result.optString("message","Cloud stream failed"))}
                        }
                        event=""
                    }
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use{reader->
                        while(voiceRequestCurrent(epoch)){
                            if(!firstDelta){
                                val remaining=deadline-(System.nanoTime()/1_000_000L-attemptStarted)
                                if(remaining<=0L)throw SocketTimeoutException("No SSE first delta within ${deadline}ms")
                                conn.readTimeout=remaining.toInt().coerceAtLeast(1)
                            } else conn.readTimeout=120_000
                            val line=reader.readLine()?:break
                            if(line.isEmpty())dispatch() else if(line.startsWith("event:"))event=line.substringAfter(':').trim() else if(line.startsWith("data:")){if(data.isNotEmpty())data.append('\n');data.append(line.substringAfter(':').trimStart())}
                        }
                    }
                    if(data.isNotEmpty())dispatch()
                    if(!voiceRequestCurrent(epoch))return@execute
                    if(!firstDelta)throw SocketTimeoutException("SSE ended before the first reply delta")
                    if(!completed||answer.isBlank())throw IOException("SSE ended without a non-empty done event; no complete answer arrived.")
                    callback(true,answer,model,null,workerModelMs)
                    return@execute
                }catch(error:Exception){
                    if(!voiceRequestCurrent(epoch))return@execute
                    lastError=error.message?:"Cloud streaming failed"
                    val httpStatus=(Regex("(?i)HTTP\\s+(\\d{3})").find(error.message.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull())
                    val transientBeforeFirstDelta=!firstDelta && (error is SocketTimeoutException || error is IOException || httpStatus == 502 || httpStatus == 503 || httpStatus == 504)
                    if(attempt==0 && transientBeforeFirstDelta){
                        onRetry(1,lastError)
                        continue
                    }
                    callback(false,lastError,"",null,-1L)
                    return@execute
                }finally{
                    synchronized(voiceLock){if(activeVoiceConnection===connection)activeVoiceConnection=null}
                    connection?.disconnect()
                }
            }
            callback(false,lastError,"",null,-1L)
        }
    }

    private fun requestAudio(path:String,audio:ByteArray,epoch:Long):JSONObject{
        if(!voiceRequestCurrent(epoch)) throw CancellationException("Voice session stopped")
        val c=(URL(endpoint()+path).openConnection() as HttpURLConnection)
        synchronized(voiceLock){if(!voiceRequestCurrent(epoch))throw CancellationException("Voice session stopped");activeVoiceConnection=c}
        try {
            c.requestMethod="POST";c.connectTimeout=9000;c.readTimeout=60000;c.doOutput=true;c.useCaches=false
            c.setRequestProperty("Accept","application/json");c.setRequestProperty("Content-Type","audio/wav")
            val t=token();if(t.isBlank())throw IllegalStateException("Cloud login required")
            c.setRequestProperty("Authorization","Bearer $t");c.setFixedLengthStreamingMode(audio.size)
            c.outputStream.use{it.write(audio)}
            val code=c.responseCode;val stream=if(code in 200..299)c.inputStream else c.errorStream
            val obj=JSONObject(stream?.bufferedReader()?.use{it.readText()}?:"{}")
            if(code==401) invalidateSession("http_401 path=$path")
            if(code==503){
                val stage=obj.optString("stage").ifBlank{obj.optString("failure_phase").ifBlank{"unknown"}}
                val reasonCode=obj.optString("reason").ifBlank{obj.optString("failure_reason").ifBlank{obj.optString("error_code").ifBlank{"unknown"}}}
                com.kingston.jarvis.voice.LiveDiagnosticsLog.record("http_503", "path=$path stage=$stage reason=$reasonCode")
            }
            if(code !in 200..299)throw IllegalStateException(obj.optString("limit_message").ifBlank{obj.optString("error","STT request failed ($code)")}+" "+obj.optString("detail",""))
            return obj
        } finally {
            synchronized(voiceLock){if(activeVoiceConnection===c)activeVoiceConnection=null}
            c.disconnect()
        }
    }
    fun login(email:String,password:String,callback:(Boolean,String)->Unit){
        executor.execute { try {
            val r=request("/v1/auth/login","POST",JSONObject().put("email",email).put("password",password),false)
            val t=r.optString("access_token")
            if(t.isBlank())throw IllegalStateException(r.optString("error","Login failed"))
            persistSession(r,email)
            callback(true,"Signed in to Cloud Brain")
        }catch(e:Exception){callback(false,e.message?: "Login failed")} }
    }
    fun register(email:String,name:String,password:String,invite:String,callback:(Boolean,String)->Unit){
        executor.execute { try {
            val r=request("/v1/auth/register","POST",JSONObject().put("email",email).put("name",name).put("password",password).put("invite_code",invite),false)
            val t=r.optString("access_token")
            if(t.isBlank())throw IllegalStateException(r.optString("error","Registration failed"))
            persistSession(r,email)
            callback(true,"Owner/user account created and signed in")
        }catch(e:Exception){callback(false,e.message?: "Registration failed")} }
    }
    fun loadMemory(callback:(Boolean,List<Pair<Int,String>>)->Unit){
        executor.execute { try {
            val r=request("/v1/memory","GET",null,true)
            val items=r.optJSONArray("items")
            val result=buildList {
                if(items!=null) for(i in 0 until items.length()){
                    val row=items.optJSONObject(i)?:continue
                    val content=row.optString("content").trim()
                    val id=row.optInt("id",-1)
                    if(content.isNotBlank() && id>0)add(id to content)
                }
            }
            callback(true,result)
        }catch(_:Exception){callback(false,emptyList())} }
    }
    /** Exports only the authenticated account's server-scoped memory rows. */
    fun exportMemory(callback:(Boolean,String)->Unit){
        executor.execute { try {
            val response=request("/v1/memory","GET",null,true)
            val items=response.optJSONArray("items")?:JSONArray()
            val export=JSONObject().put("schema_version",1).put("exported_at_ms",System.currentTimeMillis()).put("items",items)
            callback(true,export.toString(2))
        }catch(error:Exception){callback(false,error.message?:"Memory export failed")} }
    }

    fun addMemory(content:String,callback:(Boolean,String)->Unit){
        executor.execute { try {
            if(content.isBlank()||content.length>4000)throw IllegalArgumentException("Memory must contain 1-4000 characters")
            request("/v1/memory","POST",JSONObject().put("kind","note").put("content",content.trim()),true)
            callback(true,"Memory saved")
        }catch(e:Exception){callback(false,e.message?:"Memory save failed")} }
    }
    fun updateMemory(id:Int,content:String,callback:(Boolean,String)->Unit){
        executor.execute { try {
            if(id<1||content.isBlank()||content.length>4000)throw IllegalArgumentException("Memory entry is invalid or too long")
            val r=request("/v1/memory/$id","PUT",JSONObject().put("kind","note").put("content",content.trim()),true)
            if(!r.optBoolean("updated"))throw IllegalStateException("Memory entry was not found")
            callback(true,"Memory updated")
        }catch(e:Exception){callback(false,e.message?:"Memory update failed")} }
    }
    fun deleteMemory(id:Int,callback:(Boolean)->Unit){
        executor.execute { try {
            if(id<1)throw IllegalArgumentException("Memory ID is invalid")
            val result=request("/v1/memory/$id","DELETE",null,true)
            callback(result.optBoolean("deleted",false))
        } catch(_:Exception){callback(false)} }
    }
    private fun parseKnowledgeItems(r:JSONObject):List<KnowledgeItem>{
        val rows=r.optJSONArray("items")?:JSONArray()
        return buildList{for(i in 0 until rows.length()){
            val row=rows.optJSONObject(i)?:continue
            val title=row.optString("title").trim();val url=row.optString("url").trim()
            if(title.isNotBlank()&&url.startsWith("https://"))add(KnowledgeItem(row.optInt("id",0),row.optString("source"),title,row.optString("description",row.optString("content")),url,row.optString("license")))
        }}
    }
    fun loadKnowledge(callback:(Boolean,List<KnowledgeItem>,String)->Unit){
        executor.execute{try{callback(true,parseKnowledgeItems(request("/v1/knowledge","GET",null,true)),"Library loaded")}catch(e:Exception){callback(false,emptyList(),e.message?:"Library unavailable")}}
    }
    fun searchKnowledge(query:String,source:String,callback:(Boolean,List<KnowledgeItem>,String)->Unit){
        executor.execute{try{
            if(query.isBlank())throw IllegalArgumentException("Enter a search topic")
            val r=request("/v1/knowledge/search","POST",JSONObject().put("query",query.trim()).put("source",source),true)
            callback(true,parseKnowledgeItems(r),"${r.optJSONArray("items")?.length()?:0} public source(s) found")
        }catch(e:Exception){callback(false,emptyList(),e.message?:"Knowledge search failed")}}
    }
    fun saveKnowledge(item:KnowledgeItem,callback:(Boolean,String)->Unit){
        executor.execute{try{
            val r=request("/v1/knowledge/save","POST",JSONObject().put("source",item.source).put("title",item.title).put("description",item.description).put("url",item.url).put("license",item.license),true)
            if(!r.optBoolean("saved"))throw IllegalStateException("Source was not saved")
            callback(true,"Saved to knowledge library")
        }catch(e:Exception){callback(false,e.message?:"Source save failed")}}
    }

    fun loadNeuronUsage(callback:(Boolean,String)->Unit){
        executor.execute { try {
            val r=request("/v1/usage","GET",null,true)
            val userUsed=r.optInt("used_neurons",0);val accountUsed=r.optInt("account_used_neurons",userUsed)
            val limit=r.optInt("daily_limit",10000);val audio="%.1f".format(java.util.Locale.US,r.optDouble("audio_seconds",0.0))
            val summary="User $userUsed/$limit Neurons · account $accountUsed/$limit · ${audio}s audio · ${r.optInt("input_tokens")} in / ${r.optInt("output_tokens")} out tokens · ${r.optInt("estimated_token_requests")} estimated calls · resets 00:00 UTC"
            callback(true,summary)
        }catch(e:Exception){callback(false,e.message?:"Usage unavailable")} }
    }
    fun ask(prompt:String,callback:(Boolean,String,String,JSONObject?,List<KnowledgeSource>)->Unit)=ask(prompt,emptyList(),callback)

    fun ask(prompt:String,attachments:List<ChatAttachmentPayload>,callback:(Boolean,String,String,JSONObject?,List<KnowledgeSource>)->Unit){
        val epoch=chatGeneration
        executor.execute {
            fun deliver(ok:Boolean,message:String,model:String="",plan:JSONObject?=null,sources:List<KnowledgeSource> = emptyList()) {
                if(chatRequestCurrent(epoch))callback(ok,message,model,plan,sources)
            }
            try {
                if(!chatRequestCurrent(epoch))return@execute
                CommonAnswerCache.get(prompt,attachments.isNotEmpty())?.let{cached->deliver(true,cached,"LOCAL CACHE");return@execute}
                if(token().isBlank())throw IllegalStateException("Sign in to the cloud brain in Settings first.")
                val suppliedText=attachments.mapNotNull{it.textContent}.joinToString("\n")
                if(LinkSafetyPolicy.unsafeUrlIn(prompt+"\n"+suppliedText)!=null)throw IllegalArgumentException("Local/private network links are blocked. Only public HTTP(S) pages can be analyzed.")
                val payload=JSONObject().put("prompt",prompt)
                val rows=JSONArray()
                attachments.forEach{attachment->
                    attachment.imageDataUris.forEachIndexed{index,image->
                        val name=if(attachment.imageDataUris.size>1)"${attachment.name} · frame ${index+1}" else attachment.name
                        rows.put(JSONObject().put("name",name).put("mime_type","image/jpeg").put("image",image))
                    }
                    attachment.textContent?.let{content->rows.put(JSONObject().put("name",attachment.name).put("mime_type",attachment.mimeType).put("text",content))}
                }
                if(rows.length()>0)payload.put("attachments",rows)
                val response=requestChatWithTransientRetry(payload,epoch)
                if(!chatRequestCurrent(epoch))return@execute
                val status=response.optString("status")
                if(status!="ok")throw IllegalStateException(response.optString("limit_message").ifBlank{response.optString("answer",response.optString("error","Cloud did not generate a reply"))})
                val answer=response.optString("answer")
                if(answer.isBlank())throw IllegalStateException("Cloud returned an empty response; no answer shown.")
                val route=response.optJSONObject("route")
                val sourceRows=response.optJSONArray("sources")?:JSONArray()
                val sources=buildList{for(i in 0 until sourceRows.length()){
                    val row=sourceRows.optJSONObject(i)?:continue
                    val url=row.optString("url").trim();if(!url.startsWith("https://"))continue
                    add(KnowledgeSource(row.optString("title"),row.optString("source"),row.optString("license"),url))
                }}
                if(sources.isEmpty())CommonAnswerCache.put(prompt,answer,attachments.isNotEmpty())
                deliver(true,answer,route?.optString("model","Cloud model")?:"Cloud model",response.optJSONObject("plan"),sources)
            }catch(error:Exception){
                deliver(false,error.message?:"Cloud error","",null,emptyList())
            }
        }
    }

    private fun requestChatWithTransientRetry(payload:JSONObject,epoch:Long):JSONObject{
        var attempt=0
        while(true){
            if(!chatRequestCurrent(epoch))throw CancellationException("Chat request cancelled")
            try{return request("/v1/brain/ask","POST",payload,true,readTimeoutMs=120000,chatEpoch=epoch)}
            catch(error:Exception){
                if(!chatRequestCurrent(epoch))throw CancellationException("Chat request cancelled")
                val status=Regex("(?i)HTTP\\s+(\\d{3})").find(error.message.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()
                val transient=error.message?.contains("temporarily unavailable",ignoreCase=true)==true||status==502||status==503||status==504
                if(!transient||attempt>=1)throw error
                attempt++
                Thread.sleep(750L)
            }
        }
    }

    fun changePassword(currentPassword:String,newPassword:String,callback:(Boolean,String)->Unit){
        executor.execute{try{
            val result=request("/v1/auth/change-password","POST",JSONObject().put("current_password",currentPassword).put("new_password",newPassword),true)
            val next=result.optString("access_token");if(next.isBlank())throw IllegalStateException("Password update returned no refreshed session.")
            persistSession(result)
            callback(true,"Password changed. Other sessions were signed out.")
        }catch(error:Exception){callback(false,error.message?:"Password change failed.")}}
    }

    fun submitCrashReport(appVersion:String,report:String,callback:(Boolean,String)->Unit){
        executor.execute{try{
            val result=request("/v1/crash-report","POST",JSONObject().put("app_version",appVersion).put("summary","Uncaught application exception").put("stack_trace",report.take(11000)),true)
            if(!result.optBoolean("accepted"))throw IllegalStateException("Crash report was not accepted.")
            callback(true,"Redacted crash report submitted.")
        }catch(error:Exception){callback(false,error.message?:"Crash report upload failed.")}}
    }

    fun checkForRemoteContentUpdate(currentVersion:Int,callback:(Boolean,String,String,String,Int)->Unit){
        executor.execute{try{
            val result=request("/v1/app/content-update?version=$currentVersion","GET",null,false)
            if(!result.optBoolean("update_available")){callback(true,result.optString("reason","Remote content is up to date."),"","",currentVersion);return@execute}
            val manifest=result.optJSONObject("manifest")?:throw IllegalStateException("Remote content manifest is missing.")
            val url=manifest.optString("bundle_url")
            val hash=manifest.optString("bundle_sha256").lowercase()
            val version=manifest.optInt("version",0)
            val host=runCatching{URI(url).host}.getOrNull()
            if(version<=currentVersion||host !in setOf("github.com","objects.githubusercontent.com","raw.githubusercontent.com","release-assets.githubusercontent.com")||!hash.matches(Regex("[a-f0-9]{64}")))throw IllegalStateException("Remote content manifest failed version, URL or SHA256 validation.")
            callback(true,"Remote content v$version available: ${manifest.optString("notes")}",url,hash,version)
        }catch(error:Exception){callback(false,error.message?:"Remote content check failed.","","",currentVersion)}}
    }

    fun checkForUpdate(currentVersionCode:Int,callback:(Boolean,String,String,String)->Unit){
        executor.execute{try{
            val result=request("/v1/app/update?version_code=$currentVersionCode","GET",null,false)
            if(!result.optBoolean("update_available")){callback(true,result.optString("reason","No update available."),"","");return@execute}
            val manifest=result.optJSONObject("manifest")?:throw IllegalStateException("Update manifest is missing.")
            val url=manifest.optString("apk_url")
            val hash=manifest.optString("apk_sha256").lowercase()
            val signer=manifest.optString("signer_sha256").lowercase()
            val host=runCatching{URI(url).host}.getOrNull()
            val allowed=host in setOf("github.com","objects.githubusercontent.com","releases.githubusercontent.com")
            if(!allowed||!hash.matches(Regex("[a-f0-9]{64}"))||signer!="2c4916a820317c8612198239970d2fc8a7c20eb80d6cdb4bef3f905bda3575cf")throw IllegalStateException("Update manifest failed URL, APK hash or signer verification.")
            val name=manifest.optString("version_name","new release")
            val notes=manifest.optString("release_notes")
            callback(true,"Update available: $name · ${manifest.optInt("version_code")}\nAPK SHA256: $hash\n$notes",url,hash)
        }catch(error:Exception){callback(false,error.message?:"Update check failed.","","")}}
    }

    fun createInvite(role:String,uses:Int,callback:(Boolean,String)->Unit){
        executor.execute{try{
            if(!isAdmin())throw IllegalStateException("Admin authorization required")
            if(role !in setOf("user","admin"))throw IllegalArgumentException("Invite role is invalid")
            val result=request("/v1/admin/invites","POST",JSONObject().put("role",role).put("uses",uses.coerceIn(1,10)),true)
            val code=result.optString("invite_code")
            if(code.isBlank())throw IllegalStateException("Cloud did not return an invite code")
            callback(true,code)
        }catch(error:Exception){callback(false,error.message?:"Invite creation failed")}}
    }

    fun loadAdminCrashReports(callback:(Boolean,List<String>,String)->Unit){
        executor.execute{try{
            if(!isAdmin())throw IllegalStateException("Admin authorization required")
            val result=request("/v1/admin/crash-reports","GET",null,true)
            val rows=result.optJSONArray("items")?:JSONArray()
            val reports=buildList{
                for(i in 0 until minOf(rows.length(),20)){
                    val row=rows.optJSONObject(i)?:continue
                    val version=row.optString("app_version","unknown")
                    val status=row.optString("status","new")
                    val created=row.optLong("created_at",0L)
                    val summary=row.optString("summary_redacted","No summary")
                    val stack=row.optString("stack_redacted","").take(1400)
                    add("#${row.optInt("id")} · JARVIS $version · $status · $created\n$summary\n$stack")
                }
            }
            callback(true,reports,if(reports.isEmpty())"No redacted crash reports are waiting." else "Loaded ${reports.size} redacted crash report(s).")
        }catch(error:Exception){callback(false,emptyList(),error.message?:"Crash report review failed.")}}
    }

    fun exportCloudBackup(callback:(Boolean,String)->Unit){
        executor.execute{try{val result=request("/v1/admin/backup","GET",null,true);callback(true,result.toString(2))}catch(error:Exception){callback(false,error.message?:"Backup export failed.")}}
    }

    fun runSecurityAudit(callback:(Boolean,String)->Unit){
        executor.execute{try{val result=request("/v1/admin/security-audit","GET",null,true);callback(true,result.toString(2))}catch(error:Exception){callback(false,error.message?:"Security audit failed.")}}
    }

    private fun request(path:String,method:String,payload:JSONObject?,authenticated:Boolean,voiceEpoch:Long?=null,readTimeoutMs:Int=45000,dashboardEpoch:Long?=null,chatEpoch:Long?=null,authTokenOverride:String?=null):JSONObject{
        val base=endpoint()
        if(!CloudSessionPolicy.validEndpoint(base))throw IllegalStateException("Cloud Brain endpoint must be a valid HTTPS origin.")
        val c=(URL(base+path).openConnection() as HttpURLConnection)
        if(voiceEpoch!=null)synchronized(voiceLock){if(!voiceRequestCurrent(voiceEpoch))throw CancellationException("Voice session stopped");activeVoiceConnection=c}
        if(dashboardEpoch!=null)synchronized(dashboardLock){if(!dashboardCurrent(dashboardEpoch))throw CancellationException("Dashboard request stopped");activeDashboardConnection=c}
        if(chatEpoch!=null)synchronized(chatLock){if(!chatRequestCurrent(chatEpoch))throw CancellationException("Chat request cancelled");activeChatConnection=c}
        try{
            // Configure every request property before connect(), getOutputStream(), or any other I/O.
            // HttpURLConnection implicitly connects when outputStream is opened; changing headers
            // afterwards throws "Cannot set request property after connection is made".
            c.requestMethod=method
            c.connectTimeout=9000
            c.readTimeout=readTimeoutMs
            c.useCaches=false
            c.setRequestProperty("Accept","application/json")
            if(payload!=null){
                c.doOutput=true
                c.setRequestProperty("Content-Type","application/json; charset=utf-8")
            }
            if(authenticated){
                val t=authTokenOverride ?: token()
                if(t.isBlank())throw IllegalStateException("Cloud login required.")
                c.setRequestProperty("Authorization","Bearer $t")
            }
            if(payload!=null){
                val bytes=payload.toString().toByteArray(Charsets.UTF_8)
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use{it.write(bytes)}
            }
            if(dashboardEpoch!=null && !dashboardCurrent(dashboardEpoch))throw CancellationException("Dashboard request stopped")
            if(chatEpoch!=null && !chatRequestCurrent(chatEpoch))throw CancellationException("Chat request cancelled")
            val code=c.responseCode
            val stream=if(code in 200..299)c.inputStream else c.errorStream
            val text=stream?.bufferedReader()?.use{it.readText()}?: "{}"
            val obj=JSONObject(text)
            if(code !in 200..299){
                if(code==401 && authenticated && authTokenOverride==null && (chatEpoch==null || chatRequestCurrent(chatEpoch))) invalidateSession("http_401 path=${path.substringBefore('?')}")
                if(code==503){
                    val stage=obj.optString("stage").ifBlank{obj.optString("failure_phase").ifBlank{c.getHeaderField("x-jarvis-error-stage")?:"unknown"}}
                    val reasonCode=obj.optString("reason").ifBlank{obj.optString("failure_reason").ifBlank{obj.optString("error_code").ifBlank{"unknown"}}}
                    com.kingston.jarvis.voice.LiveDiagnosticsLog.record("http_503", "path=${path.substringBefore('?')} stage=$stage reason=$reasonCode")
                }
                val message=obj.optString("limit_message").ifBlank{obj.optString("error").ifBlank{obj.optString("answer","Cloud request failed")}}
                val providerDetail=obj.optString("provider_error_detail").takeIf{it.isNotBlank()}
                throw IllegalStateException("HTTP $code: "+message+(providerDetail?.let{" · provider detail: $it"}?:""))
            }
            if(chatEpoch!=null && !chatRequestCurrent(chatEpoch))throw CancellationException("Chat request cancelled")
            if(path=="/v1/brain/ask")logDashboardUsage("brain_ask",0,obj.optInt("used_neurons",-1),"ok")
            return obj
        }catch(error:Exception){
            if(path=="/v1/brain/ask"){
                val status=Regex("(?i)HTTP\\s+(\\d{3})").find(error.message.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()
                logDashboardUsage("brain_ask",0,-1,when(status){429->"http_429";503->"http_503";else->"failed"})
            }
            throw error
        }finally{
            if(voiceEpoch!=null)synchronized(voiceLock){if(activeVoiceConnection===c)activeVoiceConnection=null}
            if(dashboardEpoch!=null)synchronized(dashboardLock){if(activeDashboardConnection===c)activeDashboardConnection=null}
            if(chatEpoch!=null)synchronized(chatLock){if(activeChatConnection===c)activeChatConnection=null}
            c.disconnect()
        }
    }
}

internal object RequestGenerationPolicy {
    fun isCurrent(requestGeneration: Long, currentGeneration: Long): Boolean = requestGeneration == currentGeneration
}
