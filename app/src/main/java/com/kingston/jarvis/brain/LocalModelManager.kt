package com.kingston.jarvis.brain

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.database.Cursor
import java.io.File

class LocalModelManager(private val context:Context){
    companion object{
        const val MODEL_NAME="Qwen3.5-0.8B Q4_0"
        const val MODEL_SIZE="563 MB"
        const val FILE_NAME="Qwen3.5-0.8B-Q4_0.gguf"
        const val MODEL_URL="https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_0.gguf"
    }
    private val prefs=context.getSharedPreferences("jarvis_local_model",Context.MODE_PRIVATE)
    private val manager=context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private fun file()=File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),FILE_NAME)
    fun downloaded()=file().exists()&&file().length()>500_000_000L
    fun start():Long{
        val request=DownloadManager.Request(Uri.parse(MODEL_URL))
            .setTitle("JARVIS optional Qwen model")
            .setDescription("Qwen3.5-0.8B · 563 MB · downloaded only after your request")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setDestinationInExternalFilesDir(context,Environment.DIRECTORY_DOWNLOADS,FILE_NAME)
        val id=manager.enqueue(request);prefs.edit().putLong("download_id",id).apply();return id
    }
    fun status():String{
        if(downloaded())return "DOWNLOADED · 563 MB"
        val id=prefs.getLong("download_id",-1L)
        if(id<0)return "NOT DOWNLOADED · OFF"
        var cursor:Cursor?=null
        return try{
            cursor=manager.query(DownloadManager.Query().setFilterById(id))
            if(cursor==null||!cursor.moveToFirst())return "DOWNLOAD NOT FOUND"
            when(cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))){
                DownloadManager.STATUS_PENDING->"DOWNLOAD PENDING"
                DownloadManager.STATUS_RUNNING->{
                    val done=cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    val total=cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    if(total>0)"DOWNLOADING · "+(done*100/total)+"%" else "DOWNLOADING"
                }
                DownloadManager.STATUS_PAUSED->"DOWNLOAD PAUSED"
                DownloadManager.STATUS_SUCCESSFUL->"VERIFYING MODEL FILE"
                DownloadManager.STATUS_FAILED->"DOWNLOAD FAILED · "+cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                else->"DOWNLOAD STATUS UNKNOWN"
            }
        }catch(_:Exception){"DOWNLOAD STATUS UNAVAILABLE"}finally{cursor?.close()}
    }
    fun delete(){
        val id=prefs.getLong("download_id",-1L)
        if(id>=0)manager.remove(id)
        file().delete()
        prefs.edit().remove("download_id").putBoolean("enabled",false).apply()
    }
    fun enabled()=prefs.getBoolean("enabled",false)
    fun setEnabled(value:Boolean){prefs.edit().putBoolean("enabled",value&&downloaded()).apply()}
}
