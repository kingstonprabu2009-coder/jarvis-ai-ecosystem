package com.kingston.jarvis.media
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
data class VideoSegment(val uri:Uri,val startMs:Long=0L,val endMs:Long?=null)
class VideoEditor(private val context:Context){
 fun exportSequence(segments:List<VideoSegment>,onProgress:(String)->Unit,onFinished:(Result<File>)->Unit){
  if(segments.isEmpty()){onFinished(Result.failure(IllegalArgumentException("At least one clip is required")));return}
  val output=File(context.getExternalFilesDir(null),"JARVIS-MONTAGE-${System.currentTimeMillis()}.mp4")
  val items=try{segments.map{segment->
   require(segment.startMs>=0L && (segment.endMs==null || segment.endMs>segment.startMs)){"Invalid clip trim range"}
   val media=androidx.media3.common.MediaItem.Builder().setUri(segment.uri).apply{
    if(segment.endMs!=null)setClippingConfiguration(androidx.media3.common.MediaItem.ClippingConfiguration.Builder().setStartPositionMs(segment.startMs).setEndPositionMs(segment.endMs).build())
    else if(segment.startMs>0)setClippingConfiguration(androidx.media3.common.MediaItem.ClippingConfiguration.Builder().setStartPositionMs(segment.startMs).build())
   }.build()
   EditedMediaItem.Builder(media).build()
  }}catch(e:Exception){onFinished(Result.failure(e));return}
  val sequence=EditedMediaItemSequence.Builder().addItems(items).build()
  val composition=Composition.Builder(listOf(sequence)).build()
  val transformer=Transformer.Builder(context).addListener(object:Transformer.Listener{
   override fun onCompleted(composition:Composition,exportResult:ExportResult){onProgress("Montage export complete");onFinished(Result.success(output))}
   override fun onError(composition:Composition,exportResult:ExportResult,exportException:ExportException){onProgress("Montage export failed: ${exportException.errorCodeName}");onFinished(Result.failure(exportException))}
  }).build()
  onProgress("Rendering ${segments.size} timeline segments with MediaCodec…")
  transformer.start(composition,output.absolutePath)
 }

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
