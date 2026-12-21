package com.kingston.jarvis.ui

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kingston.jarvis.control.DailyImprovementApprovalPolicy
import com.kingston.jarvis.control.TamilCorrectionMemory
import com.kingston.jarvis.control.VoiceLearningStore
import com.kingston.jarvis.control.WatchLearnStore

@Composable
fun DailySelfImprovementScreen(privateMode: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    remember(context) { TamilCorrectionMemory.initialize(context) }
    val cyan = Color(0xFF62E6FF)
    val muted = Color(0xFF9DB4C5)
    var status by remember { mutableStateOf("Learning stays staged. Nothing changes until you approve it here.") }
    var staged by remember { mutableStateOf(WatchLearnStore.staged(context)) }
    var approved by remember { mutableStateOf(WatchLearnStore.approved(context)) }
    var heard by remember { mutableStateOf("") }
    var intended by remember { mutableStateOf("") }
    var corrections by remember { mutableStateOf(TamilCorrectionMemory.entries()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("DAILY SELF-IMPROVEMENT", color = cyan, style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading(); contentDescription = "Daily Self-Improvement" })
        Text(VoiceLearningStore.dailySummary(context), color = muted)
        Text("Private Mode: ${if (privateMode) "ON · learning changes blocked" else "OFF"}", color = if (privateMode) Color(0xFFFFC36A) else muted)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0B2035))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("WATCH & LEARN", color = cyan)
                Text("Only sanitized tutorial labels are staged. No screen frames, video or audio are stored.", color = muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { status = WatchLearnStore.start(context, privateMode); staged = WatchLearnStore.staged(context) }, enabled = !privateMode) { Text("START") }
                    OutlinedButton(onClick = { status = WatchLearnStore.stop(context); staged = WatchLearnStore.staged(context) }) { Text("STOP") }
                }
                Text("Staged notes: ${staged.size}", color = Color.White)
                OutlinedButton(onClick = { staged = WatchLearnStore.staged(context); approved = WatchLearnStore.approved(context); status = "Learning notes refreshed." }, modifier = Modifier.fillMaxWidth()) { Text("REFRESH LEARNING NOTES") }
                staged.take(12).forEach { Text("• $it", color = muted) }
                Button(onClick = {
                    status = WatchLearnStore.approve(context)
                    staged = WatchLearnStore.staged(context)
                    approved = WatchLearnStore.approved(context)
                }, enabled = staged.isNotEmpty() && !privateMode, modifier = Modifier.fillMaxWidth()) { Text("APPROVE STAGED NOTES") }
                Text("Approved notes: ${approved.size}", color = Color.White)
                approved.takeLast(8).forEach { Text("✓ $it", color = muted) }
            }
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0B2035))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("VOICE CORRECTION REVIEW", color = cyan)
                Text("Enter what JARVIS heard and the exact phrase you intended. Only the approval button saves and applies this correction locally.", color = muted)
                OutlinedTextField(heard, { heard = it.take(120) }, modifier = Modifier.fillMaxWidth(), label = { Text("Heard phrase") })
                OutlinedTextField(intended, { intended = it.take(120) }, modifier = Modifier.fillMaxWidth(), label = { Text("Intended phrase") })
                Button(onClick = {
                    status = if (DailyImprovementApprovalPolicy.canApply(heard, intended, privateMode) && TamilCorrectionMemory.save(heard, intended)) {
                        heard = ""; intended = ""; "Approved correction saved and applied locally."
                    } else "Correction not applied. Check both phrases, privacy rules and Private Mode."
                    corrections = TamilCorrectionMemory.entries()
                }, enabled = DailyImprovementApprovalPolicy.canApply(heard, intended, privateMode), modifier = Modifier.fillMaxWidth()) { Text("APPROVE & APPLY CORRECTION") }
                Text("Active approved corrections: ${corrections.size}", color = muted)
                corrections.takeLast(8).forEach { (heardPhrase, intendedPhrase) -> Text("$heardPhrase → $intendedPhrase", color = muted) }
            }
        }
        Text(status, color = cyan, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("BACK TO WORKSPACE") }
    }
}
