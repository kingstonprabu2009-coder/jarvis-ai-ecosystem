package com.kingston.jarvis.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import com.kingston.jarvis.brain.KnowledgeSource

@Composable
fun ChatMessageList(
    messages: List<Pair<String, String>>,
    imageAttachments: Map<String, List<Uri>>,
    sources: List<KnowledgeSource>,
    busy: Boolean,
    panel: Color,
    cyan: Color,
    green: Color,
    muted: Color,
    onPreview: (Uri) -> Unit,
    onRetry: (String) -> Unit,
    onOpenSource: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (messages.isEmpty()) Text("Start a conversation with JARVIS. Add photos, videos or supported text files with +.", color = muted, fontSize = 12.sp)
        messages.forEach { pair ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                Text("YOU", color = cyan, fontSize = 9.sp)
                Text(pair.first, color = Color.White, fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth(.9f).background(Color(0xFF123047), RoundedCornerShape(12.dp)).padding(10.dp))
                imageAttachments[pair.first].orEmpty().forEach { uri -> AttachmentThumbnail(uri, onClick = { onPreview(uri) }) }
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                Text("JARVIS", color = green, fontSize = 9.sp)
                Text(pair.second, color = Color.White, fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth(.94f).background(panel, RoundedCornerShape(12.dp)).padding(10.dp).testTag("chat-assistant-message"))
                if (pair.second.startsWith("Cloud error:") || pair.second.startsWith("Attachment error:")) {
                    TextButton(enabled = !busy, onClick = { onRetry(pair.first) }) { Text("RETRY") }
                }
            }
        }
        if (sources.isNotEmpty()) Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(10.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("REFERENCES USED · NO SOURCE SELECTION REQUIRED", color = cyan, fontSize = 9.sp)
            sources.forEach { source ->
                Text(source.title, color = Color.White, fontSize = 10.sp)
                Text("${source.source} · ${source.license}", color = muted, fontSize = 9.sp)
                TextButton(onClick = { onOpenSource(source.url) }) { Text("OPEN SOURCE", fontSize = 9.sp) }
            }
        }
    }
}
