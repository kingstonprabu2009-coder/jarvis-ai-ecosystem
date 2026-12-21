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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.cos
import kotlin.math.sin

/** Visual module map. It intentionally describes app domains, not false live connection health. */
@Composable
internal fun HologramModuleMap(modifier: Modifier = Modifier) {
    val cyan = Color(0xFF35E8FF)
    val muted = Color(0xFF8DAFC5)
    val transition = rememberInfiniteTransition(label = "module-map")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(18000), repeatMode = RepeatMode.Restart),
        label = "module-map-rotation",
    )
    val modules = listOf("BRAIN", "VOICE", "MEMORY", "AUTOMATION", "STUDIO", "CLOUD")
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xB8071B2A))
            .border(1.dp, cyan.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
            .semantics(mergeDescendants = true) {
                contentDescription = "JARVIS system module map. Modules: Brain, Voice, Memory, Automation, Studio and Cloud. Diagram is informational, not a live health indicator."
            }
            .padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxWidth().height(154.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.height * 0.36f
            drawCircle(cyan.copy(alpha = 0.13f), radius = radius * 1.62f, center = center, style = Stroke(width = 1.dp.toPx()))
            drawCircle(cyan.copy(alpha = 0.24f), radius = radius * 1.18f, center = center, style = Stroke(width = 1.dp.toPx()))
            drawCircle(cyan.copy(alpha = 0.45f), radius = radius * 0.38f, center = center, style = Stroke(width = 1.dp.toPx()))
            drawCircle(cyan.copy(alpha = 0.75f), radius = 3.5.dp.toPx(), center = center)
            for (i in modules.indices) {
                val angle = Math.toRadians((rotation + i * 60f - 90f).toDouble())
                val point = Offset(center.x + cos(angle).toFloat() * radius, center.y + sin(angle).toFloat() * radius)
                drawLine(cyan.copy(alpha = 0.38f), center, point, strokeWidth = 1.dp.toPx())
                drawCircle(cyan.copy(alpha = 0.12f), radius = 12.dp.toPx(), center = point)
                drawCircle(cyan.copy(alpha = 0.85f), radius = 3.dp.toPx(), center = point)
            }
        }
        Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("SYSTEM MODULE MAP", color = cyan, fontSize = 9.sp, letterSpacing = 1.4.sp)
            Text("JARVIS CORE", color = Color.White, fontSize = 11.sp, letterSpacing = 1.1.sp)
        }
        // Labels are placed around the map as a compact, responsive legend.
        Column(Modifier.align(Alignment.CenterStart), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Text(modules[0], color = muted, fontSize = 8.sp)
            Text(modules[1], color = muted, fontSize = 8.sp)
            Text(modules[2], color = muted, fontSize = 8.sp)
        }
        Column(Modifier.align(Alignment.CenterEnd), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Text(modules[3], color = muted, fontSize = 8.sp)
            Text(modules[4], color = muted, fontSize = 8.sp)
            Text(modules[5], color = muted, fontSize = 8.sp)
        }
    }
}
