package com.kingston.jarvis.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.AnnotatedString
import com.kingston.jarvis.brain.CreatorStoryboardScene
import com.kingston.jarvis.brain.CreatorWorkflowPlanner
import com.kingston.jarvis.brain.CreatorWorkflowProject
import com.kingston.jarvis.brain.CreatorWorkflowStore
import com.kingston.jarvis.brain.ReelsBrain
import com.kingston.jarvis.search.DailyNewsItem
import com.kingston.jarvis.search.DailyNewsStore
import java.util.UUID

@Composable
fun ReelStudioScreen(
    accountNamespace: String = "guest",
    privateMode: Boolean = false,
    onOpenNews: () -> Unit,
    onOpenEditor: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val cyan = Color(0xFF62E6FF)
    val muted = Color(0xFF9DB4C5)
    val newsStore = remember(context) { DailyNewsStore(context) }
    var trends by remember(context, privateMode) { mutableStateOf(if (privateMode) emptyList() else newsStore.latestItems().take(6)) }
    var topic by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("idea") }
    var result by remember { mutableStateOf<ReelsBrain.Ideas?>(null) }
    var manualIdea by remember { mutableStateOf("") }
    var script by remember { mutableStateOf("") }
    var storyboard by remember { mutableStateOf<List<CreatorStoryboardScene>>(emptyList()) }
    var status by remember { mutableStateOf("Draft-only studio. Nothing is posted, exported or applied automatically.") }
    var selectedProjectId by remember { mutableStateOf<String?>(null) }
    var savedProjects by remember(context) { mutableStateOf(CreatorWorkflowStore.list(context)) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }

    if (pendingDeleteId != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("DELETE LOCAL CREATOR DRAFT?") },
            text = { Text("This saved workflow draft will be removed from this device.") },
            confirmButton = { TextButton(onClick = {
                val deletingId = pendingDeleteId.orEmpty()
                status = CreatorWorkflowStore.delete(context, deletingId, privateMode).message
                pendingDeleteId = null
                savedProjects = CreatorWorkflowStore.list(context)
                if (selectedProjectId == deletingId) selectedProjectId = null
            }) { Text("DELETE") } },
            dismissButton = { TextButton(onClick = { pendingDeleteId = null }) { Text("CANCEL") } },
        )
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("REEL STUDIO · CREATOR WORKFLOW", color = cyan, modifier = Modifier.semantics { heading(); contentDescription = "Reel Studio Creator Workflow" })
        Text("TREND → IDEA → SCRIPT → STORYBOARD → GENERATION → EDIT → PREVIEW → EXPORT", color = Color.White, fontSize = 11.sp)
        Text("Local draft pipeline. Every stage is visible; no automatic posting or upload.", color = muted)

        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0B2035))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("TREND INPUTS · DAILY NEWS CACHE", color = cyan)
                    TextButton(onClick = { trends = if (privateMode) emptyList() else newsStore.latestItems().take(6) }, enabled = !privateMode) { Text("REFRESH") }
                }
                if (privateMode) {
                    Text("Private Mode active · cached research trends are not used.", color = muted)
                } else if (trends.isEmpty()) {
                    Text("No cached news items yet. Daily News runs in the background according to its settings; no browser window is opened.", color = muted)
                } else {
                    trends.forEach { item -> TrendInputCard(item = item, onUse = {
                        topic = item.title.take(com.kingston.jarvis.brain.CreatorWorkflowPolicy.MAX_TOPIC_CHARS)
                        selectedProjectId = null
                        result = null
                        manualIdea = ""
                        script = ""
                        storyboard = emptyList()
                        status = "Trend selected. Generate an idea or write your own brief."
                    }) }
                }
                OutlinedButton(onClick = onOpenNews, modifier = Modifier.fillMaxWidth()) { Text("OPEN DAILY NEWS") }
            }
        }

        Text("1 · IDEA", color = cyan, modifier = Modifier.semantics { heading() })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("idea", "hook", "caption", "title").forEach { option ->
                OutlinedButton(onClick = { kind = option; result = null }, modifier = Modifier.weight(1f)) { Text(option.uppercase(), fontSize = 9.sp) }
            }
        }
        OutlinedTextField(value = topic, onValueChange = { topic = it.take(com.kingston.jarvis.brain.CreatorWorkflowPolicy.MAX_TOPIC_CHARS); result = null },
            modifier = Modifier.fillMaxWidth(), label = { Text("Reel topic or brief") },
            placeholder = { Text("Example: Tamil AI video editing tips") })
        Button(onClick = {
            val generated = ReelsBrain.ideas(context, "$kind ${topic.trim()}", accountNamespace, privateMode)
            result = generated
            if (generated.evidenceCount < 2) {
                manualIdea = ""
                status = "Not enough permitted local evidence. Enter your own idea below; no unsupported metrics are invented."
            } else {
                manualIdea = generated.message
                status = "Idea draft generated from permitted local evidence. Review and edit it."
            }
        }, enabled = topic.isNotBlank() && !privateMode, modifier = Modifier.fillMaxWidth()) { Text("GENERATE EVIDENCE-BOUNDED IDEA") }
        if (privateMode) Text("Private Mode: idea generation will not read local memory, learning notes or research. You can still write your own idea.", color = Color(0xFFFFC36A))
        OutlinedTextField(value = manualIdea, onValueChange = { manualIdea = it.take(1_200) }, modifier = Modifier.fillMaxWidth(), label = { Text("Idea / brief · editable") }, minLines = 3, maxLines = 8)
        result?.let { draft ->
            Text("Evidence items: ${draft.evidenceCount}", color = muted)
            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(draft.message)); status = "Idea copied. Posting remains manual." }, modifier = Modifier.fillMaxWidth()) { Text("COPY IDEA") }
        }

        Text("2 · SCRIPT", color = cyan, modifier = Modifier.semantics { heading() })
        Button(onClick = {
            script = CreatorWorkflowPlanner.buildScript(topic, manualIdea).orEmpty()
            status = if (script.isBlank()) "Add a safe topic before building the script." else "Script draft ready · edit it before storyboard."
        }, enabled = topic.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("BUILD SCRIPT") }
        OutlinedTextField(value = script, onValueChange = { script = it.take(2_500) }, modifier = Modifier.fillMaxWidth(), label = { Text("Editable script") }, minLines = 5, maxLines = 12)
        OutlinedButton(onClick = { if (script.isNotBlank()) clipboard.setText(AnnotatedString(script)); status = "Script copied; it remains a local draft." }, enabled = script.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("COPY SCRIPT") }

        Text("3 · STORYBOARD", color = cyan, modifier = Modifier.semantics { heading() })
        Button(onClick = {
            storyboard = CreatorWorkflowPlanner.buildStoryboard(topic, script)
            status = if (storyboard.size == 5) "Five-scene storyboard ready · edit each scene." else "Build a script and safe topic before storyboard."
        }, enabled = topic.isNotBlank() && script.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("BUILD 5-SCENE STORYBOARD") }
        storyboard.forEachIndexed { index, scene ->
            StoryboardSceneCard(scene = scene, index = index, onChange = { changed -> storyboard = storyboard.toMutableList().also { it[index] = changed } })
        }
        OutlinedButton(onClick = {
            val text = storyboard.joinToString("\n\n") { "${it.timeRange}\nVISUAL: ${it.visual}\nNARRATION: ${it.narration}\nON-SCREEN: ${it.onScreenText}" }
            if (text.isNotBlank()) clipboard.setText(AnnotatedString(text))
            status = "Storyboard copied; it remains a local draft."
        }, enabled = storyboard.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("COPY STORYBOARD") }

        Text("4 · SAVE WORKFLOW DRAFT", color = cyan, modifier = Modifier.semantics { heading() })
        Button(onClick = {
            val id = selectedProjectId ?: UUID.randomUUID().toString()
            val existing = savedProjects.firstOrNull { it.id == id }
            val now = System.currentTimeMillis()
            val project = CreatorWorkflowProject(
                id = id, topic = topic, idea = manualIdea, script = script, storyboard = storyboard,
                stage = CreatorWorkflowPlanner.stageFor(script, storyboard),
                createdAtMs = existing?.createdAtMs ?: now, updatedAtMs = now,
            )
            val mutation = CreatorWorkflowStore.save(context, project, privateMode)
            status = mutation.message
            if (mutation.success) {
                selectedProjectId = id
                savedProjects = CreatorWorkflowStore.list(context)
            }
        }, enabled = !privateMode && topic.isNotBlank() && (manualIdea.isNotBlank() || script.isNotBlank() || storyboard.isNotEmpty()), modifier = Modifier.fillMaxWidth()) { Text("SAVE LOCAL WORKFLOW") }
        Text("Saved drafts stay on this installation only · max 10 · auto-expire after 90 days.", color = muted)
        savedProjects.forEach { project ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0B2035))) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(project.topic, color = Color.White)
                    Text("STAGE · ${project.stage} · ${project.storyboard.size}/5 storyboard scenes", color = muted, fontSize = 10.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            selectedProjectId = project.id
                            topic = project.topic
                            manualIdea = project.idea
                            script = project.script
                            storyboard = project.storyboard
                            result = null
                            status = "Local workflow draft loaded. Review before use."
                        }, modifier = Modifier.weight(1f)) { Text("LOAD") }
                        TextButton(onClick = { pendingDeleteId = project.id }, enabled = !privateMode, modifier = Modifier.weight(1f)) { Text("DELETE") }
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF182437))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("5 · GENERATION", color = Color(0xFFFFC36A))
                Text("NOT AVAILABLE in this local-only build. No GPU worker, external service, cloud generation or paid API is invoked. No video is claimed as generated.", color = muted)
            }
        }
        Text("6-8 · EDIT → PREVIEW → EXPORT", color = cyan, modifier = Modifier.semantics { heading() })
        Button(onClick = onOpenEditor, modifier = Modifier.fillMaxWidth()) { Text("OPEN VIDEO EDITOR · MANUAL EDIT / PREVIEW / EXPORT") }
        Text("Existing editor handles local clips and user-confirmed export. Nothing exports or publishes automatically. External upload is not implemented.", color = muted)
        Text(status, color = muted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Text(if (privateMode) "Private Mode · local memory/research context and draft saving are disabled." else "Local memory and separately approved research may inform idea drafts. No account connection, publishing, analytics claims or automatic changes.", color = muted)
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("BACK TO WORKSPACE") }
    }
}

@Composable
private fun TrendInputCard(item: DailyNewsItem, onUse: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF102A40))) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(item.title, color = Color.White, fontSize = 12.sp)
            Text("${item.source} · ${item.summary}", color = Color(0xFF9DB4C5), fontSize = 10.sp, maxLines = 3)
            TextButton(onClick = onUse) { Text("USE AS TOPIC") }
        }
    }
}

@Composable
private fun StoryboardSceneCard(scene: CreatorStoryboardScene, index: Int, onChange: (CreatorStoryboardScene) -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0B2035))) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("SCENE ${index + 1} · ${scene.timeRange}", color = Color(0xFF62E6FF))
            OutlinedTextField(value = scene.visual, onValueChange = { onChange(scene.copy(visual = it.take(400))) }, modifier = Modifier.fillMaxWidth(), label = { Text("Visual direction") }, minLines = 2, maxLines = 4)
            OutlinedTextField(value = scene.narration, onValueChange = { onChange(scene.copy(narration = it.take(400))) }, modifier = Modifier.fillMaxWidth(), label = { Text("Narration") }, minLines = 2, maxLines = 4)
            OutlinedTextField(value = scene.onScreenText, onValueChange = { onChange(scene.copy(onScreenText = it.take(120))) }, modifier = Modifier.fillMaxWidth(), label = { Text("On-screen text") }, maxLines = 2)
        }
    }
}
