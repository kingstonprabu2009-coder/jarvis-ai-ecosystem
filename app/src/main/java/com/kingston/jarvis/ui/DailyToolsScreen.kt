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
import com.kingston.jarvis.control.DailyToolsInputPolicy
import com.kingston.jarvis.control.DailyVoiceCommandExecutor
import com.kingston.jarvis.control.ReminderScheduler

@Composable
fun DailyToolsScreen(privateMode: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val cyan = Color(0xFF62E6FF)
    val muted = Color(0xFF9DB4C5)
    var alarmTime by remember { mutableStateOf("07:00") }
    var reminderText by remember { mutableStateOf("") }
    var reminderTime by remember { mutableStateOf("08:00") }
    var calendarTitle by remember { mutableStateOf("") }
    var calendarTime by remember { mutableStateOf("09:00") }
    var dayOffset by remember { mutableStateOf(1) }
    var status by remember { mutableStateOf("All times use your phone's local 24-hour clock.") }
    var reminders by remember { mutableStateOf(ReminderScheduler.listPending(context)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("DAILY TOOLS", color = cyan, style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading(); contentDescription = "Daily Tools" })
        Text("Alarm, reminders and calendar drafts. Calendar entries are not saved until you confirm inside Calendar.", color = muted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (dayOffset == 0) Button(onClick = { dayOffset = 0 }, modifier = Modifier.weight(1f)) { Text("TODAY") }
            else OutlinedButton(onClick = { dayOffset = 0 }, modifier = Modifier.weight(1f)) { Text("TODAY") }
            if (dayOffset == 1) Button(onClick = { dayOffset = 1 }, modifier = Modifier.weight(1f)) { Text("TOMORROW") }
            else OutlinedButton(onClick = { dayOffset = 1 }, modifier = Modifier.weight(1f)) { Text("TOMORROW") }
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0B2035))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ALARM · CLOCK APP CONFIRMATION", color = cyan)
                OutlinedTextField(alarmTime, { alarmTime = it.take(5) }, modifier = Modifier.fillMaxWidth(), label = { Text("24-hour time · HH:mm") }, singleLine = true)
                Button(onClick = {
                    status = DailyVoiceCommandExecutor.execute(context, "set alarm for $alarmTime", privateMode)?.message
                        ?: "Enter a valid 24-hour time, for example 07:30."
                }, enabled = DailyToolsInputPolicy.parseTime(alarmTime) != null, modifier = Modifier.fillMaxWidth()) { Text("OPEN CLOCK TO REVIEW ALARM") }
            }
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0B2035))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("PERSISTENT REMINDER", color = cyan)
                OutlinedTextField(reminderText, { reminderText = it.take(120) }, modifier = Modifier.fillMaxWidth(), label = { Text("Reminder text") })
                OutlinedTextField(reminderTime, { reminderTime = it.take(5) }, modifier = Modifier.fillMaxWidth(), label = { Text("24-hour time · HH:mm") }, singleLine = true)
                Button(onClick = {
                    val time = DailyToolsInputPolicy.parseTime(reminderTime)
                    status = if (time == null) "Enter a valid HH:mm time." else ReminderScheduler.schedule(context, reminderText, time.first, time.second, dayOffset)
                    reminders = ReminderScheduler.listPending(context)
                }, enabled = reminderText.isNotBlank() && DailyToolsInputPolicy.parseTime(reminderTime) != null, modifier = Modifier.fillMaxWidth()) { Text("SCHEDULE REMINDER") }
                Text("Scheduled reminders: ${reminders.size}", color = Color.White)
                Text("Android battery restrictions can delay WorkManager notifications; use Clock's alarm if exact wake-up timing is essential.", color = muted)
                reminders.forEach { item ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(item.text, color = Color.White)
                            Text(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT).format(java.util.Date(item.atMs)), color = muted)
                        }
                        OutlinedButton(onClick = {
                            status = if (ReminderScheduler.cancel(context, item.id)) "Reminder cancelled." else "Reminder could not be found."
                            reminders = ReminderScheduler.listPending(context)
                        }, modifier = Modifier.semantics { contentDescription = "Cancel reminder ${item.text}" }) { Text("CANCEL") }
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0B2035))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("CALENDAR EVENT · SAVE IS MANUAL", color = cyan)
                OutlinedTextField(calendarTitle, { calendarTitle = it.take(120) }, modifier = Modifier.fillMaxWidth(), label = { Text("Event title") })
                OutlinedTextField(calendarTime, { calendarTime = it.take(5) }, modifier = Modifier.fillMaxWidth(), label = { Text("24-hour time · HH:mm") }, singleLine = true)
                Button(onClick = {
                    status = DailyVoiceCommandExecutor.execute(context,
                        "Add calendar event ${calendarTitle.trim()} ${if (dayOffset == 0) "today" else "tomorrow"} at $calendarTime", privateMode)?.message
                        ?: "Enter an event title and valid HH:mm time."
                }, enabled = calendarTitle.isNotBlank() && DailyToolsInputPolicy.parseTime(calendarTime) != null, modifier = Modifier.fillMaxWidth()) { Text("OPEN CALENDAR EVENT DRAFT") }
            }
        }
        Text(status, color = cyan, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("BACK TO WORKSPACE") }
    }
}
