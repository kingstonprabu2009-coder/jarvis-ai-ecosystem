package com.kingston.jarvis.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingston.jarvis.brain.CloudBrainClient

@Composable
fun AdminCrashReportsPanel(cloud: CloudBrainClient) {
    val main = remember { Handler(Looper.getMainLooper()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Crash reports are redacted and loaded only when an admin requests them.") }
    var reports by remember { mutableStateOf(emptyList<String>()) }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("REDACTED CRASH REPORT REVIEW", fontSize = 12.sp)
        Button(
            onClick = {
                busy = true
                status = "Loading redacted reports…"
                cloud.loadAdminCrashReports { ok, items, message -> main.post {
                    busy = false
                    reports = if (ok) items else emptyList()
                    status = message
                } }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp)
        ) { Text(if (busy) "LOADING…" else "LOAD CRASH REPORTS") }
        Text(status, fontSize = 9.sp)
        reports.forEachIndexed { index, report ->
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("REPORT ${index + 1}", fontSize = 9.sp)
                Text(report, fontSize = 9.sp)
            }
        }
    }
}
