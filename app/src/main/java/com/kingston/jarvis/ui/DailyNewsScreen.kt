package com.kingston.jarvis.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kingston.jarvis.search.DailyNewsPolicy
import com.kingston.jarvis.search.DailyNewsScheduler
import com.kingston.jarvis.search.DailyNewsStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DailyNewsScreen(privateMode: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val store = remember { DailyNewsStore(context) }
    val cyan = Color(0xFF62E6FF)
    val muted = Color(0xFF9DB4C5)
    var enabled by remember { mutableStateOf(store.enabled()) }
    var topics by remember { mutableStateOf(store.topics().joinToString(", ")) }
    var time by remember { mutableStateOf(store.dailyTime()) }
    var wifiOnly by remember { mutableStateOf(store.wifiOnly()) }
    var batteryNotLow by remember { mutableStateOf(store.batteryNotLow()) }
    var chargingOnly by remember { mutableStateOf(store.chargingOnly()) }
    var status by remember { mutableStateOf(store.status()) }
    var items by remember { mutableStateOf(store.latestItems()) }

    fun refresh() {
        items = store.latestItems()
        status = store.status()
    }

    LaunchedEffect(Unit) { refresh() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("DAILY NEWS · BACKGROUND RESEARCH", color = cyan, style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading(); contentDescription = "Daily News background research" })
        Text("Free public Tamil RSS metadata only. Browser open pannaama background-la collect pannum.", color = muted)

        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0B2035))) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("BACKGROUND COLLECTION", color = cyan)
                        Text(if (enabled) "ON · WorkManager scheduled" else "OFF · collection stopped", color = Color.White)
                    }
                    Switch(checked = enabled, onCheckedChange = { next ->
                        enabled = next
                        store.setEnabled(next)
                        if (next && !privateMode) {
                            val parsed = DailyNewsPolicy.parseTime(time)
                            if (parsed == null) {
                                enabled = false
                                store.setEnabled(false)
                                status = "Valid local time HH:mm set pannitu ON pannunga."
                            } else {
                                DailyNewsScheduler.enable(context)
                                status = "ON. Phone idle + selected network/battery conditions meet aana $time around run aagum."
                            }
                        } else {
                            DailyNewsScheduler.disable(context)
                            status = if (privateMode) "Private Mode active; collection paused." else "Daily News OFF. Scheduled work cancel panniten."
                        }
                    })
                }
                OutlinedTextField(value = topics, onValueChange = { topics = it.take(500) },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Topics · comma separated") }, minLines = 2)
                OutlinedTextField(value = time, onValueChange = { time = it.take(5) },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Daily local time · HH:mm") }, singleLine = true)
                SettingRow("Wi-Fi only", "Metered mobile data use pannaadhu.", wifiOnly) { wifiOnly = it }
                SettingRow("Battery not low", "Low battery-la work defer aagum.", batteryNotLow) { batteryNotLow = it }
                SettingRow("Only while charging", "Optional extra battery safeguard.", chargingOnly) { chargingOnly = it }
                Button(onClick = {
                    val parsed = DailyNewsPolicy.parseTime(time)
                    val safeTopics = store.setTopics(topics.split(',').map(String::trim))
                    if (parsed == null || safeTopics.isEmpty()) {
                        status = "Valid HH:mm time-um, at least one safe topic-um venum."
                    } else {
                        topics = safeTopics.joinToString(", ")
                        store.setDailyTime(time)
                        store.setWifiOnly(wifiOnly)
                        store.setBatteryNotLow(batteryNotLow)
                        store.setChargingOnly(chargingOnly)
                        store.setEnabled(enabled)
                        if (enabled && !privateMode) DailyNewsScheduler.enable(context) else DailyNewsScheduler.disable(context)
                        status = if (enabled && !privateMode) "Settings saved. Phone idle + constraints meet aana daily $time around collect pannum." else "Settings saved. Collection OFF/paused."
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("SAVE SETTINGS") }
                Text("Android WorkManager timing exact alarm illa; battery/network/device-idle conditions nala delay aagalaam.", color = muted, style = MaterialTheme.typography.bodySmall)
                if (privateMode) Text("PRIVATE MODE · background collection paused", color = Color(0xFFFFC36A))
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xB8071B2A)),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("J.A.R.V.I.S / HOLOGRAM NEWS CARD", color = cyan)
                Text("இன்றைய முக்கிய செய்திகள்", color = Color.White, style = MaterialTheme.typography.titleLarge)
                Text(DailyNewsPolicy.tamilDigest(items), color = Color.White)
                Text("${items.size} saved item(s) · 14-day auto retention · duplicate URLs removed", color = muted, style = MaterialTheme.typography.bodySmall)
                items.take(12).forEach { item ->
                    Column(Modifier.fillMaxWidth().background(Color(0xFF0A1D2D), RoundedCornerShape(10.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(item.title, color = Color.White, style = MaterialTheme.typography.titleSmall)
                        if (item.summary.isNotBlank()) Text(item.summary, color = muted, style = MaterialTheme.typography.bodySmall)
                        Text("${item.source} · ${SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date(item.publishedAtMs))}", color = cyan, style = MaterialTheme.typography.labelSmall)
                        OutlinedButton(onClick = { runCatching { uriHandler.openUri(item.url) }.onFailure { status = "Source link open aagala: ${it.message}" } }) {
                            Text("OPEN SOURCE LINK")
                        }
                    }
                }
                OutlinedButton(onClick = { refresh() }, modifier = Modifier.fillMaxWidth()) { Text("REFRESH SAVED DIGEST") }
            }
        }
        Text("STATUS · $status", color = cyan, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Text("News text untrusted public content. Commands-aa execute panna maatten; memory, learning, behaviour, settings-ku automatic promotion illa. No login, browser history, passwords or personal data read pannadhu.", color = muted, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("BACK TO WORKSPACE") }
    }
}

@Composable
private fun SettingRow(label: String, detail: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Color.White)
            Text(detail, color = Color(0xFF9DB4C5), style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}
