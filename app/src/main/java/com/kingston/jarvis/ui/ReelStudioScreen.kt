package com.kingston.jarvis.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kingston.jarvis.brain.ReelsBrain

@Composable
fun ReelStudioScreen(accountNamespace: String = "guest", privateMode: Boolean = false, onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val cyan = Color(0xFF62E6FF)
    val muted = Color(0xFF9DB4C5)
    var topic by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("idea") }
    var result by remember { mutableStateOf<ReelsBrain.Ideas?>(null) }
    var status by remember { mutableStateOf("Draft-only studio. Nothing is posted, exported or applied automatically.") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("REEL STUDIO", color = cyan, style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading(); contentDescription = "Reel Studio" })
        Text("Build hooks, titles, captions and short-form structures from approved local learning evidence.", color = muted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("idea", "hook", "caption", "title").forEach { option ->
                OutlinedButton(onClick = { kind = option; result = null }, modifier = Modifier.weight(1f)) { Text(option.uppercase()) }
            }
        }
        OutlinedTextField(value = topic, onValueChange = { topic = it.take(160); result = null },
            modifier = Modifier.fillMaxWidth(), label = { Text("Reel topic or brief") },
            placeholder = { Text("Example: Tamil AI video editing tips") })
        Button(onClick = {
            result = ReelsBrain.ideas(context, "$kind ${topic.trim()}", accountNamespace, privateMode)
            status = if ((result?.evidenceCount ?: 0) < 2) "Not enough approved evidence. Add and approve learning notes first." else "Draft generated from approved local evidence. Review before use."
        }, enabled = topic.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("GENERATE DRAFT") }
        Text(status, color = muted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        result?.let { draft ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0B2035))) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("DRAFT OUTPUT", color = cyan)
                    Text("Evidence items: ${draft.evidenceCount}", color = muted)
                    Text(draft.message, color = Color.White)
                    OutlinedButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(draft.message)); status = "Draft copied. Posting remains manual." }, modifier = Modifier.fillMaxWidth()) { Text("COPY DRAFT") }
                }
            }
        }
        Text(if(privateMode)"Private Mode · local memory and learning context are not used." else "Local-only memory and separately approved research may inform drafts. No account connection, publishing, analytics claims or automatic changes.", color = muted)
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("BACK TO WORKSPACE") }
    }
}
