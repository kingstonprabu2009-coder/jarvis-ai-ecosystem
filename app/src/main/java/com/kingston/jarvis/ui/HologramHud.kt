package com.kingston.jarvis.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Compact live HUD around the existing OpenGL core; all values are runtime state, not decoration-only claims. */
@Composable
internal fun HologramHud(
    mode: Int,
    sessionActive: Boolean,
    fps: Int,
    frameMs: Float,
    modifier: Modifier = Modifier,
) {
    val cyan = Color(0xFF35E8FF)
    val muted = Color(0xFF8DAFC5)
    val state = when (mode) {
        1 -> "LISTENING"
        2 -> "THINKING"
        3 -> "SPEAKING"
        4 -> "EXECUTING"
        5 -> "ATTENTION"
        else -> if (sessionActive) "LIVE READY" else "STANDBY"
    }
    val transition = rememberInfiniteTransition(label = "hologram-wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100), repeatMode = RepeatMode.Restart),
        label = "hologram-wave-phase",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xB8071B2A))
            .border(1.dp, cyan.copy(alpha = 0.34f), RoundedCornerShape(16.dp))
            .semantics(mergeDescendants = true) {
                contentDescription = "JARVIS hologram status: $state. ${if (sessionActive) "Live session active" else "Live session offline"}. Render ${if (fps > 0) "$fps frames per second" else "not measured"}. Frame time ${if (frameMs > 0f) "${"%.1f".format(frameMs)} milliseconds" else "not measured"}."
            }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("J.A.R.V.I.S  /  HOLOGRAPHIC INTERFACE", color = cyan, fontSize = 9.sp, letterSpacing = 1.1.sp)
                Text(state, color = Color.White, fontSize = 13.sp, letterSpacing = 1.5.sp)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (sessionActive) Color(0xFF063C42) else Color(0xFF182B3B))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                Text(if (sessionActive) "● LIVE" else "○ OFFLINE", color = if (sessionActive) cyan else muted, fontSize = 9.sp)
            }
        }
        Canvas(Modifier.fillMaxWidth().height(25.dp)) {
            val count =  fortyBars
            val gap = 3.dp.toPx()
            val barWidth = (size.width - gap * (count - 1)) / count
            for (i in 0 until count) {
                val wave = kotlin.math.abs(kotlin.math.sin((i * 0.43f) + phase * 6.28318f))
                val envelope = if (sessionActive && mode in 1..3) 0.28f + wave * 0.72f else 0.12f + wave * 0.18f
                val barHeight = size.height * envelope
                val left = i * (barWidth + gap)
                drawRoundRect(
                    color = cyan.copy(alpha = if (sessionActive) 0.82f else 0.35f),
                    topLeft = androidx.compose.ui.geometry.Offset(left, (size.height - barHeight) / 2f),
                    size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            HudMetric("RENDER", if (fps > 0) "$fps FPS" else "--", muted, cyan)
            HudMetric("FRAME", if (frameMs > 0f) "${"%.1f".format(frameMs)} ms" else "--", muted, cyan)
            HudMetric("CORE", if (sessionActive) "ACTIVE" else "IDLE", muted, cyan)
        }
    }
}

@Composable
private fun HudMetric(label: String, value: String, muted: Color, cyan: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = muted, fontSize = 8.sp, letterSpacing = 0.8.sp)
        Text(value, color = cyan, fontSize = 10.sp)
    }
}

private const val fortyBars = 40
