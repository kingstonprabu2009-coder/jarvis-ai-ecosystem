package com.kingston.jarvis.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.kingston.jarvis.control.HologramOverlayService
import com.kingston.jarvis.control.JarvisAccessibilityService

/** Separate launcher entry so the existing dirty MainActivity remains untouched. */
class HologramDashboardActivity : ComponentActivity() {
    private var overlayGranted by mutableStateOf(false)
    private var accessibilityReady by mutableStateOf(false)
    private var hudRunning by mutableStateOf(false)
    private var status by mutableStateOf("HUD stopped")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshState()
        setContent {
            MaterialTheme {
                Column(
                    modifier = Modifier.fillMaxSize().padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("J.A.R.V.I.S", style = MaterialTheme.typography.headlineMedium)
                    Text("Floating Hologram Dashboard", style = MaterialTheme.typography.titleLarge)
                    Text("Compact, draggable HUD. It shows only JARVIS status and hides while a protected screen is active.")
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Overlay permission: " + if (overlayGranted) "Granted" else "Required")
                            Text("Safety monitor: " + if (accessibilityReady) "Connected" else "Enable JARVIS Accessibility")
                            Text("HUD service: " + if (hudRunning) "Running" else "Stopped")
                            Text(status)
                        }
                    }
                    Button(
                        onClick = { openOverlayPermissionSettings() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !overlayGranted,
                    ) { Text("Allow display over other apps") }
                    OutlinedButton(
                        onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !accessibilityReady,
                    ) { Text("Open Accessibility settings") }
                    Button(
                        onClick = { startHud() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = overlayGranted && accessibilityReady && !hudRunning,
                    ) { Text("Start hologram HUD") }
                    OutlinedButton(
                        onClick = { stopHud() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = hudRunning,
                    ) { Text("Stop hologram HUD") }
                    Spacer(Modifier.height(4.dp))
                    Text("Privacy: the overlay does not capture, inspect, or display content from other apps. The existing JARVIS accessibility safety guard hides it on blocked finance or credential screens.")
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshState()
    }

    private fun refreshState() {
        overlayGranted = Settings.canDrawOverlays(this)
        accessibilityReady = JarvisAccessibilityService.active != null
        hudRunning = HologramOverlayService.isRunning()
        status = when {
            !overlayGranted -> "Grant overlay permission to continue."
            !accessibilityReady -> "Safety monitor must be connected before HUD can start."
            hudRunning -> "HUD is active. Drag the header to move; tap to collapse or expand."
            else -> "Ready. Start is always user-controlled."
        }
    }

    private fun openOverlayPermissionSettings() {
        startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")),
        )
    }

    private fun startHud() {
        if (!Settings.canDrawOverlays(this) || JarvisAccessibilityService.active == null) {
            refreshState()
            return
        }
        try {
            ContextCompat.startForegroundService(this, Intent(this, HologramOverlayService::class.java))
            hudRunning = true
            status = "Start requested. HUD will appear after the service starts."
        } catch (error: RuntimeException) {
            status = "Could not start HUD: " + (error.message ?: "system rejected the request")
        }
    }

    private fun stopHud() {
        stopService(Intent(this, HologramOverlayService::class.java))
        hudRunning = false
        status = "HUD stopped"
    }
}
