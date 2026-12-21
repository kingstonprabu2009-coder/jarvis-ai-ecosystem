package com.kingston.jarvis.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.viewinterop.AndroidView

@Composable
fun LiveOrbPanel(
    mode: Int,
    animationChoice: String,
    onOrbCreated: (OrbView) -> Unit,
    onFrameMetrics: (Float, Int) -> Unit,
    onOrbTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context -> OrbView(context).also { view ->
                onOrbCreated(view)
                view.setFrameListener { ms, fps -> onFrameMetrics(ms, fps) }
                view.setOnOrbTapListener(onOrbTap)
            } },
            modifier = Modifier.fillMaxSize(),
            update = { view ->
                onOrbCreated(view)
                view.setFrameListener { ms, fps -> onFrameMetrics(ms, fps) }
                view.setOnOrbTapListener(onOrbTap)
                view.setMode(mode)
                view.setQualityLevel(when (animationChoice) { "Low" -> 0; "Balanced" -> 1; else -> 2 })
            }
        )
    }
}
