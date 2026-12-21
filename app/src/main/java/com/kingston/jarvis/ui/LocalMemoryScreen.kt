package com.kingston.jarvis.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kingston.jarvis.brain.LocalMemoryEntry
import com.kingston.jarvis.brain.LocalMemoryPolicy
import com.kingston.jarvis.brain.LocalMemoryStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LocalMemoryScreen(privateMode: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val cyan = Color(0xFF62E6FF)
    val muted = Color(0xFF9DB4C5)
    var entries by remember(context) { mutableStateOf(LocalMemoryStore.list(context)) }
    var draft by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Local-only memory · 100 entries maximum · auto-delete after 180 days.") }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    fun refresh() { entries = LocalMemoryStore.list(context) }
    if (pendingDeleteId != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("DELETE THIS MEMORY?") },
            text = { Text("This entry will be deleted from this device only.") },
            confirmButton = { TextButton(onClick = { status = LocalMemoryStore.delete(context, pendingDeleteId.orEmpty()).message; pendingDeleteId = null; refresh() }) { Text("DELETE") } },
            dismissButton = { TextButton(onClick = { pendingDeleteId = null }) { Text("CANCEL") } },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("CLEAR ALL LOCAL MEMORY?") },
            text = { Text("All ${entries.size} local entries will be removed from this installation. This cannot be undone.") },
            confirmButton = { TextButton(onClick = { status = LocalMemoryStore.clear(context).message; confirmClear = false; refresh() }) { Text("CLEAR ALL") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("CANCEL") } },
        )
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = onBack) { Text("← WORKSPACE", color = cyan) }
        Text("LOCAL MEMORY VAULT", color = cyan, modifier = Modifier.semantics { heading(); contentDescription = "Local Memory Vault" })
        Text("LOCAL ONLY · NOT SYNCED · NO ACCOUNT · NO AUTOMATIC CAPTURE", color = cyan)
        Text("Entries are stored in this app's private storage. Safe notes expire after 180 days. Sensitive identifiers and URLs are rejected.", color = muted)
        if (privateMode) Text("PRIVATE MODE ACTIVE · READ ONLY · MEMORY IS NOT USED BY REEL STUDIO", color = Color(0xFFFFC36A))
        Text(status, color = muted)
        OutlinedTextField(value = draft, onValueChange = { draft = it.take(LocalMemoryPolicy.MAX_TEXT_CHARS) }, modifier = Modifier.fillMaxWidth(), label = { Text("Add a memory note") }, maxLines = 3, enabled = !privateMode)
        Button(onClick = {
            val result = LocalMemoryStore.add(context, draft)
            status = result.message
            if (result.success) draft = ""
            refresh()
        }, enabled = !privateMode && draft.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("SAVE LOCAL MEMORY") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("SAVED NOTES · ${entries.size}/${LocalMemoryPolicy.MAX_ENTRIES}", color = cyan)
            TextButton(onClick = { confirmClear = true }, enabled = !privateMode && entries.isNotEmpty()) { Text("CLEAR ALL") }
        }
        entries.forEach { entry ->
            LocalMemoryEntryCard(entry = entry, privateMode = privateMode, onSave = { value ->
                val result = LocalMemoryStore.update(context, entry.id, value)
                status = result.message
                refresh()
            }, onDelete = { pendingDeleteId = entry.id })
        }
        if (entries.isEmpty()) Text("No local memory yet. Add a short, non-sensitive note above; it will persist across app restarts on this device.", color = muted)
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun LocalMemoryEntryCard(entry: LocalMemoryEntry, privateMode: Boolean, onSave: (String) -> Unit, onDelete: () -> Unit) {
    val muted = Color(0xFF9DB4C5)
    var value by remember(entry.id, entry.text) { mutableStateOf(entry.text) }
    val date = remember(entry.createdAtMs) { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(entry.createdAtMs)) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0B2035))) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("SAVED · $date", color = muted)
            OutlinedTextField(value = value, onValueChange = { value = it.take(LocalMemoryPolicy.MAX_TEXT_CHARS) }, modifier = Modifier.fillMaxWidth(), label = { Text("Edit note") }, maxLines = 3, enabled = !privateMode)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onSave(value) }, enabled = !privateMode && value != entry.text, modifier = Modifier.weight(1f)) { Text("SAVE EDIT") }
                TextButton(onClick = onDelete, enabled = !privateMode, modifier = Modifier.weight(1f)) { Text("DELETE", color = Color(0xFFFF9B9B)) }
            }
        }
    }
}
