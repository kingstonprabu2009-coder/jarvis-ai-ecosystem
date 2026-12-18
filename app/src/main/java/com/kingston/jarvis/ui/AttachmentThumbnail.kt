package com.kingston.jarvis.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable fun AttachmentThumbnail(uri: Uri, onClick: () -> Unit, large: Boolean = false) {
    val context=androidx.compose.ui.platform.LocalContext.current
    val decodedBitmap by produceState<Bitmap?>(initialValue=null,key1=uri) {
        value=withContext(Dispatchers.IO) {
            runCatching {
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                context.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,bounds)}
                val longest=maxOf(bounds.outWidth,bounds.outHeight).coerceAtLeast(1)
                val sample=generateSequence(1){it*2}.takeWhile{longest/it>1024}.lastOrNull() ?: 1
                val options=BitmapFactory.Options().apply{inSampleSize=sample.coerceAtLeast(1)}
                context.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,options)}
            }.getOrNull()
        }
    }
    val bitmapToShow = decodedBitmap
    if(bitmapToShow!=null) Image(bitmap=bitmapToShow.asImageBitmap(),contentDescription="Attached photo preview",
        modifier=Modifier.size(if(large) 300.dp else 56.dp).clickable(onClick=onClick),
        contentScale=ContentScale.Fit)
    else if(!large) Text("PHOTO",color=Color(0xFF5FE5FF),fontSize=9.sp,modifier=Modifier.clickable(onClick=onClick).padding(8.dp))
}
