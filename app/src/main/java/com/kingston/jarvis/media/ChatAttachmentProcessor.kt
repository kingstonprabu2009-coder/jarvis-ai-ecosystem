package com.kingston.jarvis.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Base64
import com.kingston.jarvis.brain.ChatAttachmentPayload
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/** Processes only files the user explicitly picked and sends compact, transient representations. */
object ChatAttachmentProcessor {
    private const val MAX_ATTACHMENTS=4
    private const val MAX_IMAGES=4
    private const val MAX_IMAGE_BYTES=330_000
    private const val MAX_TEXT_CHARS=24_000

    fun displayName(context:Context,uri:Uri):String = if(uri.scheme=="file")File(uri.path.orEmpty()).name else runCatching {
        context.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { c ->
            if(c.moveToFirst())c.getString(0) else null
        }
    }.getOrNull()?.takeIf{it.isNotBlank()}?:uri.lastPathSegment?.substringAfterLast('/')?:"Attachment"

    private fun openInputStream(context:Context,uri:Uri):InputStream? = if(uri.scheme=="file")uri.path?.let(::FileInputStream) else context.contentResolver.openInputStream(uri)
    private fun openFileDescriptor(context:Context,uri:Uri):ParcelFileDescriptor? = if(uri.scheme=="file")uri.path?.let{ParcelFileDescriptor.open(File(it),ParcelFileDescriptor.MODE_READ_ONLY)} else context.contentResolver.openFileDescriptor(uri,"r")

    fun prepare(context:Context,uris:List<Uri>):List<ChatAttachmentPayload>{
        require(uris.size<=MAX_ATTACHMENTS){"Choose at most $MAX_ATTACHMENTS attachments at a time."}
        val output=mutableListOf<ChatAttachmentPayload>()
        var imageCount=0
        var totalTextChars=0
        var totalImageChars=0
        for(uri in uris.distinct()){
            val name=displayName(context,uri)
            val mime=context.contentResolver.getType(uri)?.lowercase()?:guessMime(name)
            when{
                mime.startsWith("image/")-> {
                    val image=encodeImage(context,uri)
                    imageCount++;totalImageChars+=image.length
                    output+=ChatAttachmentPayload(name,mime,listOf(image))
                }
                mime.startsWith("video/")-> {
                    val frames=extractVideoFrames(context,uri)
                    imageCount+=frames.size;totalImageChars+=frames.sumOf{it.length}
                    output+=ChatAttachmentPayload(name,mime,frames)
                }
                mime=="application/pdf"||name.substringAfterLast('.',"").equals("pdf",true)-> {
                    val pages=extractPdfPages(context,uri)
                    imageCount+=pages.size;totalImageChars+=pages.sumOf{it.length}
                    output+=ChatAttachmentPayload(name,"application/pdf",pages)
                }
                mime.startsWith("text/")||mime in setOf("application/json","application/xml","application/csv")||isTextExtension(name)-> {
                    val bytes=openInputStream(context,uri)?.use{input->
                        val out=ByteArrayOutputStream();val buffer=ByteArray(4096);var total=0
                        while(true){val count=input.read(buffer);if(count<0)break;total+=count;require(total<=MAX_TEXT_CHARS*4){"$name is too large. Text attachments are limited to $MAX_TEXT_CHARS characters."};out.write(buffer,0,count)}
                        out.toByteArray()
                    }?:throw IllegalArgumentException("Could not read $name")
                    val text=bytes.toString(Charsets.UTF_8)
                    require('\u0000' !in text){"$name is not a supported text file."}
                    val limited=text.take(MAX_TEXT_CHARS)
                    require(!Regex("(?i)\\b(password|passcode|otp|one.time.password|api[ _-]?key|secret|credit[ _-]?card|debit[ _-]?card|cvv|upi|bank account|account number|routing number|verification code)\\b").containsMatchIn(limited)) { "This text file appears to contain credentials or financial data. JARVIS will not send it to cloud." }
                    totalTextChars+=limited.length
                    output+=ChatAttachmentPayload(name,mime,textContent=limited)
                }
                else->throw IllegalArgumentException("$name is not supported yet. Choose an image, video, PDF, TXT, MD, CSV or JSON file.")
            }
            require(imageCount<=MAX_IMAGES){"Choose up to $MAX_IMAGES images/video frames in total."}
            require(totalImageChars<=1_800_000){"Combined image/video previews are too large. Choose fewer or smaller files."}
            require(totalTextChars<=48_000){"Combined text attachments exceed 48,000 characters."}
        }
        return output
    }

    private fun guessMime(name:String)=when(name.substringAfterLast('.',"").lowercase()){
        "txt"->"text/plain";"md"->"text/markdown";"csv"->"text/csv";"json"->"application/json";"xml"->"application/xml";"jpg","jpeg"->"image/jpeg";"png"->"image/png";"webp"->"image/webp";"mp4","mov","mkv"->"video/mp4";else->"application/octet-stream"
    }
    private fun isTextExtension(name:String)=name.substringAfterLast('.',"").lowercase() in setOf("txt","md","csv","json","xml")

    private fun decodeImage(context:Context,uri:Uri):Bitmap{
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        val boundsStream=openInputStream(context,uri)?:throw IllegalArgumentException("Could not open image")
        // decodeStream intentionally returns null when inJustDecodeBounds=true; dimensions are the result.
        boundsStream.use{BitmapFactory.decodeStream(it,null,bounds)}
        require(bounds.outWidth>0&&bounds.outHeight>0){"Selected image is invalid."}
        var sample=1
        while(maxOf(bounds.outWidth,bounds.outHeight)/sample>1024)sample*=2
        val options=BitmapFactory.Options().apply{inSampleSize=sample;inPreferredConfig=Bitmap.Config.RGB_565}
        return openInputStream(context,uri)?.use{BitmapFactory.decodeStream(it,null,options)}?:throw IllegalArgumentException("Could not decode image")
    }

    private fun encodeImage(context:Context,uri:Uri):String{
        val bitmap=decodeImage(context,uri)
        return try{encodeBitmap(bitmap)}finally{bitmap.recycle()}
    }

    private fun encodeBitmap(source:Bitmap):String{
        val scale=minOf(1f,1024f/maxOf(source.width,source.height).toFloat())
        val bitmap=if(scale<1f)Bitmap.createScaledBitmap(source,(source.width*scale).toInt().coerceAtLeast(1),(source.height*scale).toInt().coerceAtLeast(1),true) else source
        try{
            var bytes=ByteArray(0)
            for(quality in listOf(82,72,62,52)){
                val stream=ByteArrayOutputStream()
                check(bitmap.compress(Bitmap.CompressFormat.JPEG,quality,stream)){"Could not encode selected image."}
                bytes=stream.toByteArray()
                if(bytes.size<=MAX_IMAGE_BYTES)break
            }
            require(bytes.size<=MAX_IMAGE_BYTES){"Image is too large after compression. Choose a smaller image."}
            return "data:image/jpeg;base64,"+Base64.encodeToString(bytes,Base64.NO_WRAP)
        }finally{if(bitmap!==source)bitmap.recycle()}
    }


    /** Render at most the first three PDF pages as compact images; no PDF is stored or uploaded as a raw file. */
    private fun extractPdfPages(context:Context,uri:Uri):List<String>{
        val descriptor=openFileDescriptor(context,uri)?:throw IllegalArgumentException("Could not open selected PDF.")
        val renderer=try{PdfRenderer(descriptor)}catch(error:Exception){descriptor.close();throw IllegalArgumentException("This PDF is invalid, encrypted or unsupported.",error)}
        try{
            require(renderer.pageCount>0){"This PDF has no readable pages."}
            return (0 until minOf(renderer.pageCount,3)).map{index->
                val page=renderer.openPage(index)
                try{
                    val scale=minOf(1f,768f/maxOf(page.width,page.height).toFloat())
                    val width=(page.width*scale).toInt().coerceAtLeast(1)
                    val height=(page.height*scale).toInt().coerceAtLeast(1)
                    val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    try{page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);encodeBitmap(bitmap)}finally{bitmap.recycle()}
                }finally{page.close()}
            }
        }finally{renderer.close()}
    }

    private fun extractVideoFrames(context:Context,uri:Uri):List<String>{
        val retriever=MediaMetadataRetriever()
        try{
            if(uri.scheme=="file")retriever.setDataSource(uri.path!!) else retriever.setDataSource(context,uri)
            val durationMs=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0L
            require(durationMs>0L){"Could not read video duration."}
            val positions=listOf(0.12,0.5,0.88).map{(durationMs*it*1000.0).toLong()}
            val frames=positions.mapNotNull{time->retriever.getFrameAtTime(time,MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let{bitmap->try{encodeBitmap(bitmap)}finally{bitmap.recycle()}}}
            require(frames.isNotEmpty()){"Could not extract video preview frames."}
            return frames
        }finally{runCatching{retriever.release()}}
    }
}
