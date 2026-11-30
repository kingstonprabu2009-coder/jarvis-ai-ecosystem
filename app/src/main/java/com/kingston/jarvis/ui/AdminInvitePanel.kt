package com.kingston.jarvis.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingston.jarvis.brain.CloudBrainClient

@Composable
fun AdminInvitePanel(cloud: CloudBrainClient) {
    val context = LocalContext.current
    val main = remember { Handler(Looper.getMainLooper()) }
    var role by remember { mutableStateOf("user") }
    var uses by remember { mutableStateOf("1") }
    var busy by remember { mutableStateOf(false) }
    var inviteCode by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Create an invite only when you intend to share access with someone.") }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("CREATE INVITE", fontSize = 12.sp)
        Text("Invite expires in 7 days · 1–10 uses · admin role grants cloud administration.", fontSize = 9.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { role = "user" }, enabled = !busy, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                Text(if (role == "user") "✓ USER" else "USER")
            }
            OutlinedButton(onClick = { role = "admin" }, enabled = !busy, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                Text(if (role == "admin") "✓ ADMIN" else "ADMIN")
            }
        }
        OutlinedTextField(
            value = uses,
            onValueChange = { value -> uses = value.filter(Char::isDigit).take(2) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Maximum uses · 1–10") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
        Button(
            onClick = {
                val count = uses.toIntOrNull()?.coerceIn(1, 10) ?: 1
                busy = true
                inviteCode = ""
                status = "Requesting a $role invite…"
                cloud.createInvite(role, count) { ok, result -> main.post {
                    busy = false
                    if (ok) {
                        inviteCode = result
                        status = "Invite created · role $role · up to $count uses · expires in 7 days. Share it only with the intended recipient."
                    } else status = "Invite creation failed · $result"
                } }
            },
            enabled = !busy && uses.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "CREATING…" else "CREATE $role INVITE") }
        if (inviteCode.isNotBlank()) {
            Text(inviteCode, fontSize = 13.sp)
            OutlinedButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("JARVIS invite code", inviteCode))
                status = "Invite code copied to clipboard."
            }, modifier = Modifier.fillMaxWidth()) { Text("COPY INVITE CODE") }
        }
        Text(status, fontSize = 9.sp)
    }
}
