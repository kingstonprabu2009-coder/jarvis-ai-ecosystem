package com.kingston.jarvis.media

import kotlin.math.PI
import kotlin.math.sin

/**
 * Lightweight, deterministic motion-graphics primitives.
 * Graphics are rasterized once per layer and animated by Media3 overlay transforms;
 * no generative model or GPU inference is needed for ordinary titles/callouts.
 */
data class MotionGraphic(
    val id: String,
    val type: String,
    val text: String,
    val subtitle: String = "",
    val startMs: Long,
    val endMs: Long,
    val positionX: Float = 0.5f,
    val positionY: Float = 0.5f,
    val fontScale: Float = 1f,
    val accentColorArgb: Int = 0xFFFFD54F.toInt(),
    val backgroundColorArgb: Int = 0xCC07182A.toInt(),
    val animation: String = "POP"
)

data class MotionGraphicVisualState(
    val alpha: Float,
    val scale: Float,
    val anchorX: Float = 0f,
    val anchorY: Float = 0f
)

/** Pure timeline clipping for motion-graphic layers; independent of Android media/URI APIs. */
object MotionGraphicTimelineSplit {
    fun split(graphics: List<MotionGraphic>, localOffsetMs: Long): Pair<List<MotionGraphic>, List<MotionGraphic>> {
        require(localOffsetMs >= 0L) { "Split offset cannot be negative." }
        val left = graphics.mapNotNull { graphic ->
            val end = minOf(graphic.endMs, localOffsetMs)
            if (graphic.startMs >= end) null else graphic.copy(endMs = end)
        }
        val right = graphics.mapNotNull { graphic ->
            val start = maxOf(graphic.startMs, localOffsetMs)
            if (graphic.endMs <= start) null
            else graphic.copy(startMs = start - localOffsetMs, endMs = graphic.endMs - localOffsetMs)
        }
        return left to right
    }
}

object MotionGraphicsPlanner {
    val supportedTypes = setOf("TITLE", "ACCENT_TITLE", "OUTLINE_TITLE", "LOWER_THIRD", "CALLOUT", "GLASS_CARD", "HUD_LABEL")
    val supportedAnimations = setOf("NONE", "FADE", "POP", "BOUNCE", "ZOOM", "SLIDE_UP", "SLIDE_LEFT", "SLIDE_RIGHT")

    fun state(graphic: MotionGraphic, timeMs: Long, entranceMs: Long = 360L, exitMs: Long = 240L): MotionGraphicVisualState {
        if (graphic.endMs <= graphic.startMs || timeMs < graphic.startMs || timeMs >= graphic.endMs) {
            return MotionGraphicVisualState(0f, 1f)
        }
        val elapsed = (timeMs - graphic.startMs).coerceAtLeast(0L)
        val remaining = (graphic.endMs - timeMs).coerceAtLeast(0L)
        val enter = (elapsed.toFloat() / entranceMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
        val leave = (remaining.toFloat() / exitMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
        val alpha = minOf(enter, leave)
        val eased = 1f - (1f - enter) * (1f - enter) * (1f - enter)
        val animation = graphic.animation.uppercase()
        val scale = when (animation) {
            "POP" -> 0.72f + 0.28f * eased
            "BOUNCE" -> 0.82f + 0.18f * eased + 0.16f * sin(enter * PI).toFloat() * (1f - enter)
            "ZOOM" -> 0.55f + 0.45f * eased
            else -> 1f
        }.coerceIn(0.5f, 1.35f)
        val slide = (1f - eased) * 0.20f
        val anchorX = when (animation) {
            "SLIDE_LEFT" -> slide
            "SLIDE_RIGHT" -> -slide
            else -> 0f
        }
        val anchorY = if (animation == "SLIDE_UP") slide else 0f
        return MotionGraphicVisualState(alpha, scale, anchorX, anchorY)
    }

    fun validate(graphic: MotionGraphic): List<String> = buildList {
        if (graphic.id.isBlank()) add("Graphic id is required.")
        if (graphic.type.uppercase() !in supportedTypes) add("Unsupported graphic type: ${graphic.type}.")
        if (graphic.animation.uppercase() !in supportedAnimations) add("Unsupported animation: ${graphic.animation}.")
        if (graphic.text.isBlank()) add("Graphic text is required.")
        if (graphic.endMs <= graphic.startMs || graphic.startMs < 0L) add("Graphic timing is invalid.")
        if (graphic.positionX !in 0f..1f || graphic.positionY !in 0f..1f) add("Graphic position must be normalized.")
        if (graphic.fontScale !in 0.4f..2.5f) add("Graphic font scale is outside the supported range.")
    }
}

/** Ready-made editable building blocks for common professional motion-graphics tasks. */
object MotionGraphicsTemplateLibrary {
    val templateIds = listOf("cinematic_open", "kinetic_title", "outline_title", "lower_third", "feature_callout", "glass_hud", "end_card")

    fun create(
        templateId: String,
        title: String,
        subtitle: String = "",
        startMs: Long = 0L,
        durationMs: Long = 2_400L,
        positionX: Float = 0.5f,
        positionY: Float = 0.5f
    ): MotionGraphic {
        require(title.isNotBlank()) { "A title or callout is required." }
        require(durationMs >= 300L) { "Motion graphic duration must be at least 300 ms." }
        val end = startMs + durationMs
        val graphic = when (templateId) {
            "cinematic_open" -> MotionGraphic(templateId, "TITLE", title, subtitle, startMs, end, positionX, positionY, 1.35f, 0xFFFFFFFF.toInt(), 0x00000000, "ZOOM")
            "kinetic_title" -> MotionGraphic(templateId, "ACCENT_TITLE", title, subtitle, startMs, end, positionX, positionY, 1.15f, 0xFFFFD54F.toInt(), 0x00000000, "BOUNCE")
            "outline_title" -> MotionGraphic(templateId, "OUTLINE_TITLE", title, subtitle, startMs, end, positionX, positionY, 1.2f, 0xFFFFFFFF.toInt(), 0xFF07182A.toInt(), "ZOOM")
            "lower_third" -> MotionGraphic(templateId, "LOWER_THIRD", title, subtitle, startMs, end, 0.34f, 0.78f, 0.92f, 0xFF35D7FF.toInt(), 0xD907182A.toInt(), "SLIDE_LEFT")
            "feature_callout" -> MotionGraphic(templateId, "CALLOUT", title, subtitle, startMs, end, positionX, positionY, 0.88f, 0xFFFFD54F.toInt(), 0xE607182A.toInt(), "POP")
            "glass_hud" -> MotionGraphic(templateId, "HUD_LABEL", title, subtitle, startMs, end, positionX, positionY, 0.78f, 0xFF55E6FF.toInt(), 0xA807182A.toInt(), "FADE")
            "end_card" -> MotionGraphic(templateId, "GLASS_CARD", title, subtitle, startMs, end, 0.5f, 0.76f, 1.0f, 0xFFFFD54F.toInt(), 0xE607182A.toInt(), "FADE")
            else -> throw IllegalArgumentException("Unknown motion-graphics template: $templateId")
        }
        val errors = MotionGraphicsPlanner.validate(graphic)
        require(errors.isEmpty()) { errors.joinToString(" ") }
        return graphic
    }

    /** Builds a reusable opening, one callout per supplied beat, and an end card. */
    fun buildPack(title: String, callouts: List<String>, durationMs: Long, subtitle: String = ""): List<MotionGraphic> {
        require(title.isNotBlank() && durationMs >= 3_000L) { "A title and at least three seconds are required." }
        val openingEnd = minOf(2_200L, durationMs / 4L)
        val result = mutableListOf(
            create("cinematic_open", title, subtitle, 0L, openingEnd)
        )
        val usableEnd = (durationMs - 1_600L).coerceAtLeast(openingEnd)
        val selectedCallouts = callouts.map { it.trim() }.filter { it.isNotEmpty() }.take(6)
        if (selectedCallouts.isNotEmpty() && usableEnd > openingEnd) {
            val slot = ((usableEnd - openingEnd) / selectedCallouts.size).coerceAtLeast(700L)
            selectedCallouts.forEachIndexed { index, text ->
                val start = openingEnd + index * slot
                if (start < usableEnd) result += create("feature_callout", text, "", start, minOf(slot, usableEnd - start).coerceAtLeast(300L), 0.5f, 0.72f)
            }
        }
        result += create("end_card", title, subtitle, (durationMs - 1_600L).coerceAtLeast(0L), minOf(1_600L, durationMs))
        return result
    }
}
