package com.kingston.jarvis.search

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Downloads only explicitly approved, allowlisted text files from public HF dataset repos. */
class ApprovedDatasetWorker(context:Context,params:WorkerParameters):Worker(context,params){
    override fun doWork():Result {
        if (com.kingston.jarvis.safety.BackgroundResourceGuard.pauseAndQueueSpeech(applicationContext)) return Result.retry()
        val store=SearchStore(applicationContext)
        if(store.privateMode()){store.setDatasetStatus("paused_private");return Result.success()}
        val approved=store.approvedItems().filter{it.provider.equals("Hugging Face datasets",true)||it.provider.equals("GitHub",true)||it.provider.equals("GitHub repository",true)}
        if(approved.isEmpty()){store.setDatasetStatus("no_approved_datasets");return Result.success()}
        return try {
            val exporter=DatasetTextExporter(applicationContext)
            var datasets=0
            for(item in approved){
                if(isStopped||store.privateMode())return Result.success()
                if (com.kingston.jarvis.safety.BackgroundResourceGuard.pauseAndQueueSpeech(applicationContext)) return Result.retry()
                val report=exporter.downloadAndFilter(item,this)
                store.recordDataset(report);datasets++
                if(isStopped) return Result.success()
                Thread.sleep(1200L)
            }
            store.setDatasetStatus(if(datasets>0)"complete" else "no_supported_datasets");Result.success()
        }catch(_:InterruptedException){Thread.currentThread().interrupt();Result.success()}
        catch(_:Exception){store.setDatasetStatus("unavailable");Result.success()}
    }
}

object ApprovedDatasetScheduler{
    const val UNIQUE="jarvis-approved-dataset-download-v1"
    fun start(context:Context){
        val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresCharging(true).setRequiresBatteryNotLow(true).build()
        val request=OneTimeWorkRequestBuilder<ApprovedDatasetWorker>().setConstraints(constraints).setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE,ExistingWorkPolicy.REPLACE,request)
    }
    fun stop(context:Context){WorkManager.getInstance(context).cancelUniqueWork(UNIQUE)}
}

private class DatasetTextExporter(private val context:Context){
    private val root=File(context.filesDir,"night_search/datasets").apply{mkdirs()}
    private val maxTotal=500L*1024L*1024L
    private val maxFile=8L*1024L*1024L
    private val chunkLimit=8L*1024L*1024L
    private val textExtensions=setOf("txt","text","jsonl","ndjson","csv","tsv","md","markdown","py","kt","java","js","ts","xml","srt","vtt","yaml","yml","json")
    private val dedupFile=File(root,"dedup.sha256")
    private val seen=mutableSetOf<String>().apply{if(dedupFile.exists())dedupFile.useLines{lines->lines.forEach{add(it)}}}
    private var totalBytes=File(context.filesDir,"night_search").walkTopDown().filter{it.isFile}.sumOf{it.length()}

    fun downloadAndFilter(item:SearchItem,worker:Worker):JSONObject{
        val started=Instant.now().toString();var discovered=0;var accepted=0;var rejected=0;var bytes=0L;var chunk=0
        val repo=when(item.provider){
            "Hugging Face datasets"->item.url.removePrefix("https://huggingface.co/datasets/").trim('/')
            "GitHub","GitHub repository"->item.url.removePrefix("https://github.com/").trim('/').removeSuffix(".git")
            else->""
        }.takeIf{it.isNotBlank()&&!it.contains("..")&&!it.contains("?")}?:return report(item,started,0,0,0,0,0,"unsupported_source")
        val isGithub=item.provider.startsWith("GitHub")
        var githubBranch="main"
        val apiTree=if(isGithub){
            val meta=JSONObject(String(get("https://api.github.com/repos/$repo",512_000,worker),Charsets.UTF_8));githubBranch=meta.optString("default_branch").ifBlank{"main"}
            "https://api.github.com/repos/$repo/git/trees/${java.net.URLEncoder.encode(githubBranch,"UTF-8")}?recursive=1"
        }else "https://huggingface.co/api/datasets/$repo/tree/main?recursive=true&expand=false"
        val treeBytes=get(apiTree,2_000_000,worker)
        val treeText=String(treeBytes,Charsets.UTF_8).trim()
        val tree=if(isGithub)JSONObject(treeText).optJSONArray("tree")?:JSONArray() else JSONArray(treeText)
        val seenFiles=mutableSetOf<String>();var writer=ChunkWriter(root,repo)
        try{
            var downloadedFiles=0
            for(i in 0 until tree.length()){
                if(worker.isStopped)break
                val f=tree.optJSONObject(i)?:continue
                if(isGithub&&f.optString("type")!="blob")continue
                if(!isGithub&&f.optString("type")!="file")continue
                val path=f.optString("path");val ext=path.substringAfterLast('.',"").lowercase()
                if(ext !in textExtensions)continue
                val size=f.optLong(if(isGithub)"size" else "size",-1L);if(size<=0||size>maxFile){rejected++;continue}
                if(isGithub&&downloadedFiles>=5)break
                discovered++;if(totalBytes>=maxTotal)break
                val encoded=path.split('/').joinToString("/"){java.net.URLEncoder.encode(it,"UTF-8").replace("+","%20")}
                val fileUrl=if(isGithub)"https://raw.githubusercontent.com/$repo/$githubBranch/$encoded" else "https://huggingface.co/datasets/$repo/resolve/main/$encoded"
                val raw=get(fileUrl,maxFile.toInt(),worker);downloadedFiles++;bytes+=raw.size
                val text=String(raw,Charsets.UTF_8)
                for(line in text.lineSequence()){
                    if(worker.isStopped)break
                    val clean=SearchSafetyPolicy.clean(line,1200)
                    if(clean==null||clean.length<3){rejected++;continue}
                    val normalized=clean.lowercase().replace(Regex("\\s+")," ").trim()
                    val digest=MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray()).joinToString(""){"%02x".format(it)}
                    if(!seenFiles.add(digest)||!seen.add(digest)){rejected++;continue}
                    dedupFile.appendText(digest+"\n")
                    val codeFile=ext in setOf("py","kt","java","js","ts","xml","yaml","yml")
                    if(clean.split(Regex("\\s+")).size<3&&!(codeFile&&clean.length>=8&&Regex("[{}()=<>;]").containsMatchIn(clean))){rejected++;continue}
                    val row=JSONObject().put("text",clean).put("source",item.url).put("license",item.license).put("collected_date",started.substringBefore('T')).put("file",path).toString()
                    if(writer.size+row.toByteArray().size+1>chunkLimit){writer.close();chunk++;writer=ChunkWriter(root,repo,chunk)}
                    if(totalBytes+row.toByteArray().size+256>maxTotal)break
                    writer.write(row);accepted++;totalBytes+=row.toByteArray().size+1+65
                }
                Thread.sleep(if(isGithub)1000L else 350L)
            }
        }finally{writer.close()}
        return report(item,started,bytes,discovered,accepted,rejected,chunk+1,if(accepted>0)"accepted" else "no_usable_text")
    }
    private fun report(item:SearchItem,date:String,bytes:Long,discovered:Int,accepted:Int,rejected:Int,chunks:Int,result:String)=JSONObject().put("dataset",item.title).put("source",item.url).put("license",item.license).put("approved_at_download",true).put("date",date).put("source_bytes_downloaded",bytes).put("records_discovered",discovered).put("records_accepted",accepted).put("records_rejected_or_duplicate",rejected).put("filter_result",result).put("export_format","chunked JSONL").put("export_chunks",chunks)

    private fun get(url:String,max:Int,worker:Worker):ByteArray{
        var attempt=0
        while(attempt<2){
            if(worker.isStopped)throw InterruptedException()
            var connection:HttpURLConnection?=null
            try{
                connection=URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout=10000;connection.readTimeout=20000
                connection.setRequestProperty("User-Agent","JARVIS-Approved-Open-Data/1.0")
                connection.setRequestProperty("Accept","application/json,text/plain,text/csv,text/markdown,*/*;q=0.2")
                val status=connection.responseCode
                if(status !in 200..299){if(status==429||status==503){val wait=connection.getHeaderField("Retry-After")?.toLongOrNull()?.coerceIn(1,10)?:2; if(attempt==0){Thread.sleep(wait*1000);attempt++;continue}};throw java.io.IOException("HTTP $status")}
                val output=java.io.ByteArrayOutputStream();connection.inputStream.use{input->val buffer=ByteArray(8192);while(true){if(worker.isStopped)throw InterruptedException();val n=input.read(buffer);if(n<0)break;if(output.size()+n>max)throw java.io.IOException("file_limit");output.write(buffer,0,n)}}
                return output.toByteArray()
            }catch(e:Exception){if(e is InterruptedException)throw e;if(attempt>=1)throw e;attempt++;Thread.sleep(500)}finally{connection?.disconnect()}
        }
        throw java.io.IOException("unavailable")
    }

    private class ChunkWriter(root:File,repo:String,index:Int=0){
        private val safe=repo.replace(Regex("[^A-Za-z0-9._-]"),"_").take(80)
        private val file=File(root,"${safe}_${System.currentTimeMillis()}_${index.toString().padStart(3,'0')}.jsonl")
        private val out=file.bufferedWriter(Charsets.UTF_8);var size=0L;private set
        fun write(row:String){out.write(row);out.newLine();size+=row.toByteArray().size+1}
        fun close(){out.close()}
    }
}
