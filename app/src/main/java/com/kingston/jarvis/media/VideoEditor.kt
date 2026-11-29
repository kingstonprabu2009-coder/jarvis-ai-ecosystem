package com.kingston.jarvis.media
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
class VideoEditor(private val context:Context){
 fun export(uri:Uri,onProgress:(String)->Unit,onFinished:(Result<File>)->Unit){
  val output=File(context.getExternalFilesDir(null),"JARVIS-${System.currentTimeMillis()}.mp4")
  val item=EditedMediaItem.Builder(MediaItem.fromUri(uri)).build()
  val t=Transformer.Builder(context).addListener(object:Transformer.Listener{
   override fun onCompleted(composition:androidx.media3.transformer.Composition,exportResult:ExportResult){onProgress("Export complete");onFinished(Result.success(output))}
   override fun onError(composition:androidx.media3.transformer.Composition,exportResult:ExportResult,exportException:ExportException){onProgress("Export failed: ${exportException.errorCodeName}");onFinished(Result.failure(exportException))}
  }).build()
  onProgress("Rendering with Android MediaCodec…");t.start(item,output.absolutePath)
 }
}
