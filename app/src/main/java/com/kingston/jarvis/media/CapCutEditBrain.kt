package com.kingston.jarvis.media

import android.content.Context
import android.net.Uri
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

enum class CapCutStepKind { OPEN_PROJECT, IMPORT_MEDIA, SPLIT_CLIP, SPEED, TRANSITION, CAPTION, EFFECT, MASK, KEYFRAME, AUDIO_SFX, SAVE_DRAFT }

data class CapCutPlanStep(
    val kind: CapCutStepKind, val atMs: Long?, val durationMs: Long?,
    val instruction: String, val labelCandidates: List<String>,
    val confidence: Float, val supported: Boolean
)

data class CapCutPreparedEdit(val editPlan: CapCutEditPlan, val sourceClipCount: Int, val referenceName: String?)

data class CapCutEditPlan(
    val referenceKey: String, val durationMs: Long, val steps: List<CapCutPlanStep>,
    val unresolved: List<String>, val generatedAtMs: Long = System.currentTimeMillis(),
    val similarStyleReferences: List<String> = emptyList(),
    val approvedCorrections: List<String> = emptyList()
) {
    companion object {
        fun fromJson(raw: String): CapCutEditPlan? = runCatching {
            val json = JSONObject(raw)
            val array = json.optJSONArray("steps") ?: JSONArray()
            val steps = buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val kind = runCatching { CapCutStepKind.valueOf(item.optString("kind")) }.getOrNull() ?: continue
                    val labels = item.optJSONArray("labels") ?: JSONArray()
                    add(CapCutPlanStep(kind,
                        if (item.isNull("at_ms")) null else item.optLong("at_ms"),
                        if (item.isNull("duration_ms")) null else item.optLong("duration_ms"),
                        item.optString("instruction"),
                        (0 until labels.length()).map { labels.optString(it) },
                        item.optDouble("confidence").toFloat(), item.optBoolean("supported")))
                }
            }
            val unresolvedArray = json.optJSONArray("unresolved") ?: JSONArray()
            val similar = json.optJSONArray("similar_style_references") ?: JSONArray()
            val corrections = json.optJSONArray("approved_corrections") ?: JSONArray()
            CapCutEditPlan(json.optString("reference_key"), json.optLong("duration_ms"), steps,
                (0 until unresolvedArray.length()).map { unresolvedArray.optString(it) },
                json.optLong("generated_at_ms"),
                (0 until similar.length()).map { similar.optString(it) },
                (0 until corrections.length()).map { corrections.optString(it) })
                .takeIf(CapCutEditPlanPolicy::isValid)
        }.getOrNull()
    }

    fun toJson(): String = JSONObject()
        .put("version", 1).put("reference_key", referenceKey).put("duration_ms", durationMs)
        .put("generated_at_ms", generatedAtMs)
        .put("similar_style_references", JSONArray(similarStyleReferences))
        .put("approved_corrections", JSONArray(approvedCorrections))
        .put("steps", JSONArray().apply { steps.forEach { step ->
            put(JSONObject().put("kind", step.kind.name).put("at_ms", step.atMs ?: JSONObject.NULL)
                .put("duration_ms", step.durationMs ?: JSONObject.NULL).put("instruction", step.instruction)
                .put("labels", JSONArray(step.labelCandidates)).put("confidence", step.confidence.toDouble())
                .put("supported", step.supported))
        } }).put("unresolved", JSONArray(unresolved)).toString(2)
}

/** Rejects corrupt or unbounded cached plans before they are reused by the editor. */
object CapCutEditPlanPolicy {
    private const val MAX_DURATION_MS = 24L * 60L * 60L * 1000L
    fun isValid(plan: CapCutEditPlan): Boolean {
        if (plan.referenceKey.isBlank() || plan.referenceKey.length > 200) return false
        if (plan.durationMs !in 1L..MAX_DURATION_MS || plan.steps.size > 500) return false
        if (plan.unresolved.size > 100 || plan.unresolved.any { it.isBlank() || it.length > 500 }) return false
        if (plan.similarStyleReferences.size > 3 || plan.approvedCorrections.size > 20) return false
        return plan.steps.all { step ->
            val at = step.atMs
            val duration = step.durationMs
            (at == null || at in 0L..plan.durationMs) &&
                (duration == null || duration in 0L..MAX_DURATION_MS) &&
                (at == null || duration == null || at + duration <= plan.durationMs + 1_000L) &&
                step.instruction.isNotBlank() && step.instruction.length <= 600 &&
                step.labelCandidates.size <= 20 && step.labelCandidates.all { it.isNotBlank() && it.length <= 80 } &&
                step.confidence.isFinite() && step.confidence in 0f..1f
        }
    }
}

object CapCutEditPlanBuilder {
    fun from(referenceKey: String, profile: VideoStyleProfile): CapCutEditPlan {
        val steps = mutableListOf<CapCutPlanStep>()
        profile.shots.drop(1).forEach { shot ->
            steps += CapCutPlanStep(CapCutStepKind.SPLIT_CLIP, shot.startMs, null,
                "Move playhead to " + shot.startMs + " ms and split at the detected cut.",
                listOf("Split", "Divide", "Split clip"), 0.72f, false)
        }
        profile.speedChanges.forEach { speed ->
            val confirmed = speed.kind == "CONFIRMED_SPEED_RAMP_PITCH_AND_MOTION"
            steps += CapCutPlanStep(CapCutStepKind.SPEED, speed.startMs, speed.endMs - speed.startMs,
                if (confirmed) "Check preview, then set estimated speed factor " + speed.speedFactor + "x."
                else "Speed change is unconfirmed; do not apply a speed ramp.",
                listOf("Speed", "Curve", "Normal"), speed.confidence, false)
        }
        profile.transitions.forEach { transition ->
            steps += CapCutPlanStep(CapCutStepKind.TRANSITION, transition.atMs, transition.durationMs,
                when (transition.type) {
                    "HARD_CUT" -> "Keep a direct cut; do not add a transition."
                    "FADE" -> "Inspect preview and choose a fade only if confirmed."
                    else -> "Transition is unknown; do not guess a CapCut transition."
                }, listOf("Transition", "Animation", "Effects"), transition.confidence, false)
        }
        profile.captions.forEach { caption ->
            steps += CapCutPlanStep(CapCutStepKind.CAPTION, caption.startMs, caption.endMs-caption.startMs,
                "Enter the real caption text manually; match estimated position, size and entry motion. OCR text is unavailable.",
                listOf("Text", "Add text", "Style", "Animation"), caption.confidence, false)
        }
        steps += CapCutPlanStep(CapCutStepKind.EFFECT, null, null,
            "Effect identity is not verified from sampled frames. If unavailable, suggest a nearest supported alternative and ask Kingston before applying; never guess.",
            listOf("Effects", "Video effects"), 0f, false)
        steps += CapCutPlanStep(CapCutStepKind.MASK, null, null,
            "Mask shape, position, feather amount and each mask keyframe are unknown. Inspect and record these values before applying; do not guess.",
            listOf("Mask", "Video mask"), 0f, false)
        steps += CapCutPlanStep(CapCutStepKind.KEYFRAME, null, null,
            "Keyframe presence and values are not classified reliably. Inspect reference before adding keyframes.",
            listOf("Keyframe", "Add keyframe"), 0f, false)
        steps += CapCutPlanStep(CapCutStepKind.AUDIO_SFX, null, null,
            "Beat times are estimates; individual SFX hit identity is not verified.",
            listOf("Audio", "Sound effects", "SFX"), profile.audio.confidence, false)
        val unresolved = (profile.limitations + listOf(
            "Effects, masks and keyframe geometry require visual confirmation; no substitute is auto-selected.",
            "CapCut accessibility labels and tap timings must be measured on the active phone."
        )).distinct()
        return CapCutEditPlan(referenceKey, profile.durationMs,
            steps.sortedWith(compareBy<CapCutPlanStep> { it.atMs ?: Long.MAX_VALUE }.thenBy { it.kind.ordinal }), unresolved)
    }
}

data class CapCutStyleKnowledge(
    val referenceKey: String, val durationMs: Long, val bpm: Float?,
    val shotDurationsMs: List<Long>, val transitionKinds: List<String>,
    val captionPresets: List<String>, val confirmedSpeedCount: Int,
    val unresolvedEffectCount: Int, val updatedAtMs: Long
)

class CapCutEditBrainStore(context: Context) {
    private val prefs = context.getSharedPreferences("jarvis_capcut_edit_brain_v1", Context.MODE_PRIVATE)
    private val maxReferences = 60

    fun saveReference(referenceKey: String, profile: VideoStyleProfile, plan: CapCutEditPlan): CapCutEditPlan {
        require(referenceKey.isNotBlank())
        require(plan.referenceKey == referenceKey && CapCutEditPlanPolicy.isValid(plan)) { "Edit plan failed local validation." }
        val previous = readKnowledge().filterNot { it.referenceKey == referenceKey }
        val similar = previous.map { it to similarity(profile, it) }.filter { it.second >= 0.45f }
            .sortedByDescending { it.second }.take(3).map { it.first.referenceKey }
        val corrections = approvedCorrections().takeLast(20).map { it.second }
        val savedPlan = plan.copy(similarStyleReferences = similar, approvedCorrections = corrections)
        val entries = previous.toMutableList()
        entries += CapCutStyleKnowledge(referenceKey, profile.durationMs, profile.audio.bpm,
            profile.shots.map { it.durationMs }, profile.transitions.map { it.type },
            profile.captions.map { it.stylePreset }.distinct(),
            profile.speedChanges.count { it.kind == "CONFIRMED_SPEED_RAMP_PITCH_AND_MOTION" },
            1, System.currentTimeMillis())
        val knowledgeJson = JSONArray().apply {
            entries.sortedByDescending { it.updatedAtMs }.take(maxReferences).forEach { item ->
                put(JSONObject().put("key", item.referenceKey).put("duration_ms", item.durationMs)
                    .put("bpm", item.bpm ?: JSONObject.NULL).put("shot_durations_ms", JSONArray(item.shotDurationsMs))
                    .put("transitions", JSONArray(item.transitionKinds)).put("caption_presets", JSONArray(item.captionPresets))
                    .put("confirmed_speed_count", item.confirmedSpeedCount)
                    .put("unresolved_effect_count", item.unresolvedEffectCount).put("updated_at_ms", item.updatedAtMs))
            }
        }
        val plans = JSONObject(prefs.getString("plans", "{}") ?: "{}")
        plans.put(referenceKey, savedPlan.toJson())
        val retainedKeys = entries.sortedByDescending { it.updatedAtMs }.take(maxReferences).map { it.referenceKey }.toSet()
        val removeKeys = mutableListOf<String>()
        val iterator = plans.keys()
        while (iterator.hasNext()) {
            val key = iterator.next()
            if (key !in retainedKeys) removeKeys += key
        }
        removeKeys.forEach { plans.remove(it) }
        prefs.edit().putString("knowledge", knowledgeJson.toString()).putString("plans", plans.toString()).apply()
        return savedPlan
    }

    private fun similarity(profile: VideoStyleProfile, other: CapCutStyleKnowledge): Float {
        val average = profile.shots.map { it.durationMs }.average().takeIf { it.isFinite() } ?: 0.0
        val previousAverage = other.shotDurationsMs.map { it.toDouble() }.average().takeIf { it.isFinite() } ?: 0.0
        val rhythm = if (average <= 0.0 || previousAverage <= 0.0) 0f else
            (1.0 - kotlin.math.abs(average - previousAverage) / maxOf(average, previousAverage)).toFloat().coerceIn(0f, 1f)
        val bpm = if (profile.audio.bpm == null || other.bpm == null) 0.5f else
            (1f - kotlin.math.abs(profile.audio.bpm - other.bpm) / maxOf(profile.audio.bpm, other.bpm, 1f)).coerceIn(0f, 1f)
        val currentTransitions = profile.transitions.map { it.type }.toSet()
        val oldTransitions = other.transitionKinds.toSet()
        val union = currentTransitions union oldTransitions
        val transitionMatch = if (union.isEmpty()) 0.5f else (currentTransitions intersect oldTransitions).size.toFloat() / union.size
        return rhythm * 0.55f + bpm * 0.20f + transitionMatch * 0.25f
    }

    fun readKnowledge(): List<CapCutStyleKnowledge> = runCatching {
        val array = JSONArray(prefs.getString("knowledge", "[]") ?: "[]")
        buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val durations = item.optJSONArray("shot_durations_ms") ?: JSONArray()
                val transitions = item.optJSONArray("transitions") ?: JSONArray()
                val captions = item.optJSONArray("caption_presets") ?: JSONArray()
                add(CapCutStyleKnowledge(item.optString("key"), item.optLong("duration_ms"),
                    if (item.isNull("bpm")) null else item.optDouble("bpm").toFloat(),
                    (0 until durations.length()).map { durations.optLong(it) },
                    (0 until transitions.length()).map { transitions.optString(it) },
                    (0 until captions.length()).map { captions.optString(it) },
                    item.optInt("confirmed_speed_count"), item.optInt("unresolved_effect_count"), item.optLong("updated_at_ms")))
            }
        }
    }.getOrDefault(emptyList())

    fun clearCachedPlan(referenceKey: String) {
        val plans = JSONObject(prefs.getString("plans", "{}") ?: "{}")
        plans.remove(referenceKey)
        prefs.edit().putString("plans", plans.toString()).apply()
    }

    fun cachedPlan(referenceKey: String): String? = runCatching {
        JSONObject(prefs.getString("plans", "{}") ?: "{}").optString(referenceKey).takeIf { it.isNotBlank() }
    }.getOrNull()

    /** Only Kingston-approved corrections are stored; no automatic code or UI mutation. */
    fun approveCorrection(referenceKey: String, correction: String): Boolean {
        val clean = correction.trim().take(240)
        if (referenceKey.isBlank() || clean.isBlank()) return false
        val array = JSONArray(prefs.getString("approved_corrections", "[]") ?: "[]")
        val duplicate = (0 until array.length()).any { i ->
            val item = array.optJSONObject(i)
            item?.optString("reference_key") == referenceKey && item.optString("correction").equals(clean, true)
        }
        if (!duplicate) array.put(JSONObject().put("reference_key", referenceKey).put("correction", clean).put("approved_at_ms", System.currentTimeMillis()))
        while (array.length() > 100) array.remove(0)
        prefs.edit().putString("approved_corrections", array.toString()).apply()
        return true
    }

    fun approvedCorrections(): List<Pair<String, String>> = runCatching {
        val array = JSONArray(prefs.getString("approved_corrections", "[]") ?: "[]")
        (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            item.optString("reference_key") to item.optString("correction")
        }
    }.getOrDefault(emptyList())
}

data class CapCutVisibleScreen(val packageName: String, val labels: List<String>, val clickableLabels: List<String>, val protected: Boolean)

object CapCutScreenMapper {
    const val CAPCUT_PACKAGE = "com.lemon.lvoverseas"
    fun isCapCut(packageName: String?): Boolean = packageName == CAPCUT_PACKAGE

    fun uniqueVisibleTarget(candidates: List<String>, visibleClickableLabels: List<String>): String? {
        val labels = visibleClickableLabels.map { it.trim() }.filter { it.isNotEmpty() }
        val matches = candidates.flatMap { candidate -> labels.filter { it.equals(candidate, true) } }.distinct()
        return matches.singleOrNull()
    }

    fun operationCandidates(kind: CapCutStepKind): List<String> = when (kind) {
        CapCutStepKind.OPEN_PROJECT -> listOf("New project", "Create project")
        CapCutStepKind.IMPORT_MEDIA -> listOf("Add", "Import", "Albums")
        // A split is never a blind tap: the playhead must first be positioned and verified at atMs.
        CapCutStepKind.SPLIT_CLIP -> listOf("Split")
        CapCutStepKind.SPEED -> listOf("Speed", "Normal", "Change audio pitch")
        CapCutStepKind.TRANSITION -> listOf("Transition")
        CapCutStepKind.CAPTION -> listOf("Text", "Add text", "Enter text")
        CapCutStepKind.EFFECT -> listOf("Effects", "Video effects")
        CapCutStepKind.MASK -> listOf("Mask", "Video mask")
        CapCutStepKind.KEYFRAME -> listOf("Keyframe", "Add keyframe")
        CapCutStepKind.AUDIO_SFX -> listOf("Audio", "Sound effects", "SFX")
        // CapCut normally autosaves drafts; avoid ambiguous Done/Save controls.
        CapCutStepKind.SAVE_DRAFT -> emptyList()
    }

    /** Explore-only navigation targets. These labels may be opened and recorded, never applied. */
    fun exploreLearnTargets(topic: String): List<List<String>> = when (topic.trim().lowercase()) {
        "effects" -> listOf(listOf("Effects", "Video effects"), listOf("Effects", "Body effects"), listOf("Effects", "Style"))
        "mask" -> listOf(listOf("Edit", "Mask"))
        "transition" -> listOf(listOf("Transition"))
        else -> emptyList()
    }

    fun effectLibraryFailureHint(labels: List<String>): String? =
        if (labels.any { it.contains("No internet connection", ignoreCase = true) || it.contains("Failed to load effects", ignoreCase = true) }) "VPN on pannunga." else null

    fun safeToContinue(screen: CapCutVisibleScreen): Boolean =
        isCapCut(screen.packageName) && !screen.protected && screen.labels.none { label ->
            val value = label.trim().lowercase()
            value in setOf("payment", "pay now", "subscribe", "purchase", "bank", "upi", "otp", "password",
                "publish", "post", "upload", "share", "delete") ||
                value.startsWith("share to ") || value.startsWith("publish ") || value.startsWith("post to ") ||
                value.contains("delete project") || value.contains("delete clip")
        }

    /** Export completion is a local-save status, not permission to use any Share button. */
    fun isExportComplete(screen: CapCutVisibleScreen): Boolean =
        isCapCut(screen.packageName) &&
            screen.labels.any { it.trim().equals("Ready to share", ignoreCase = true) } &&
            screen.labels.any { it.contains("project has been saved to the device", ignoreCase = true) }
}

enum class CapCutVerificationStatus { SUCCESS, FAILED, BLOCKED }
enum class CapCutRetryDecision { RETRY_ALTERNATE, SKIP, STOP }

data class CapCutStepVerification(
    val kind: CapCutStepKind,
    val status: CapCutVerificationStatus,
    val beforeFingerprint: String,
    val afterFingerprint: String,
    val appearedLabels: List<String>,
    val disappearedLabels: List<String>,
    val elapsedMs: Long
)

/** Pure retry/skip bookkeeping for the future runner; it never performs UI actions. */
class CapCutRetrySkipLedger(private val maxAttempts: Int = 2) {
    private val attempts = linkedMapOf<String, Int>()
    private val skipped = mutableListOf<String>()
    fun recordFailure(stepId: String): CapCutRetryDecision {
        val count = (attempts[stepId] ?: 0) + 1
        attempts[stepId] = count
        return if (count < maxAttempts.coerceAtLeast(1)) CapCutRetryDecision.RETRY_ALTERNATE
        else { if (stepId !in skipped) skipped += stepId; CapCutRetryDecision.SKIP }
    }
    fun skippedSteps(): List<String> = skipped.toList()
    fun attemptCount(stepId: String): Int = attempts[stepId] ?: 0
}

/** Export remains locked until a user confirmation is explicitly recorded. */
class CapCutExportGate(context: Context) {
    private val prefs = context.getSharedPreferences("jarvis_capcut_export_gate_v1", Context.MODE_PRIVATE)
    fun requestConfirmation(skippedSteps: List<String>): String {
        prefs.edit().putBoolean("awaiting_confirmation", true).putBoolean("authorized", false)
            .putString("skipped", JSONArray(skippedSteps.take(100)).toString()).apply()
        val skipped = skippedSteps.take(100).takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "0"
        return "Edit mudinjadhu. Ivlo steps skip aachu: $skipped. Export pannattuma?"
    }
    fun confirm(affirmative: Boolean): Boolean {
        if (!prefs.getBoolean("awaiting_confirmation", false)) return false
        prefs.edit().putBoolean("awaiting_confirmation", false).putBoolean("authorized", affirmative).apply()
        return affirmative
    }
    fun consumeAuthorization(): Boolean {
        if (!prefs.getBoolean("authorized", false)) return false
        prefs.edit().putBoolean("authorized", false).apply()
        return true
    }
    fun cancel() { prefs.edit().putBoolean("awaiting_confirmation", false).putBoolean("authorized", false).apply() }
}

/** Stores only generic CapCut control labels and outcomes, never project/user text. */
class CapCutLearnLogStore(context: Context) {
    private val prefs = context.getSharedPreferences("jarvis_capcut_learn_log_v1", Context.MODE_PRIVATE)
    private val allowed = setOf("New project", "Create project", "Add", "Import", "Albums", "Split", "Divide", "Speed", "Curve", "Normal", "Transition", "Text", "Add text", "Style", "Animation", "Effects", "Video effects", "Mask", "Video mask", "Keyframe", "Add keyframe", "Audio", "Sound effects", "SFX", "Export", "Cancel", "Back")
    fun record(kind: CapCutStepKind, observedLabels: List<String>, result: String, elapsedMs: Long) {
        val safe = observedLabels.map { it.trim() }.filter { it in allowed }.distinct().take(40)
        val rows = JSONArray(prefs.getString("events", "[]") ?: "[]")
        rows.put(JSONObject().put("kind", kind.name).put("labels", JSONArray(safe))
            .put("result", result.take(24)).put("latency_ms", elapsedMs.coerceAtLeast(0L)))
        while (rows.length() > 300) rows.remove(0)
        prefs.edit().putString("events", rows.toString()).apply()
    }
}

object CapCutScreenVerification {
    fun fingerprint(screen: CapCutVisibleScreen): String =
        (screen.labels.sorted().joinToString("|") + "#" + screen.clickableLabels.sorted().joinToString("|"))
            .hashCode().toUInt().toString(16)

    fun verify(before: CapCutVisibleScreen, after: CapCutVisibleScreen, kind: CapCutStepKind, expectedLabels: List<String>, elapsedMs: Long): CapCutStepVerification {
        val beforeLabels = before.labels.toSet()
        val afterLabels = after.labels.toSet()
        val appeared = (afterLabels - beforeLabels).filter { it.length <= 64 }.take(30)
        val disappeared = (beforeLabels - afterLabels).filter { it.length <= 64 }.take(30)
        val expected = expectedLabels.map { it.trim() }.filter { it.isNotEmpty() }
        val expectedEvidence = expected.any { wanted -> appeared.any { it.equals(wanted, true) } || after.clickableLabels.any { it.equals(wanted, true) && it !in before.clickableLabels } }
        val meaningfulChange = appeared.isNotEmpty() || disappeared.isNotEmpty() || before.clickableLabels.toSet() != after.clickableLabels.toSet()
        val safe = CapCutScreenMapper.safeToContinue(before) && CapCutScreenMapper.safeToContinue(after)
        val status = when { !safe -> CapCutVerificationStatus.BLOCKED; meaningfulChange && expected.isNotEmpty() && expectedEvidence -> CapCutVerificationStatus.SUCCESS; else -> CapCutVerificationStatus.FAILED }
        return CapCutStepVerification(kind, status, fingerprint(before), fingerprint(after), appeared, disappeared, elapsedMs)
    }
}

class CapCutOperatorLatencyStore(context: Context) {
    private val prefs = context.getSharedPreferences("jarvis_capcut_latency_v1", Context.MODE_PRIVATE)
    fun record(operation: String, durationMs: Long, success: Boolean) {
        val array = JSONArray(prefs.getString("records", "[]") ?: "[]")
        array.put(JSONObject().put("device", Build.MANUFACTURER + " " + Build.MODEL.take(80))
            .put("operation", operation.take(64)).put("duration_ms", durationMs.coerceAtLeast(0L))
            .put("success", success).put("at_ms", System.currentTimeMillis()))
        while (array.length() > 200) array.remove(0)
        prefs.edit().putString("records", array.toString()).apply()
    }
}


/** Remembers only the user's selected reference URI so a later Live voice request can reuse it. */
class CapCutReferenceStore(context: Context) {
    private val prefs = context.getSharedPreferences("jarvis_capcut_reference_v1", Context.MODE_PRIVATE)
    fun remember(uri: android.net.Uri) { prefs.edit().putString("last_reference_uri", uri.toString()).apply() }
    fun lastReference(): android.net.Uri? = prefs.getString("last_reference_uri", null)?.let { runCatching { android.net.Uri.parse(it) }.getOrNull() }
}

object CapCutVoiceWorkflow {
    fun isRequest(utterance: String): Boolean {
        val value = utterance.lowercase(java.util.Locale.ROOT)
        val namesCapCut = Regex("\\bcap\\s*cut\\b").containsMatchIn(value)
        val requestsEditing = listOf("edit", "reel", "split", "trim", "speed", "caption", "reference", "correction", "make", "create").any { it in value }
        return namesCapCut && requestsEditing
    }

    fun correctionText(utterance: String): String? =
        Regex("(?i)(?:capcut|cap\\s*cut)\\s+correction\\s*[:,-]?\\s*(.+)$")
            .find(utterance)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.take(240)

    fun prepare(context: Context, utterance: String, attachedUris: List<Uri> = emptyList()): String {
        val inputs = VideoEditMediaResolver.resolve(
            context, attachedUris, referenceRequested = true,
            preferWorkspaceReference = utterance.contains("workspace reference", true),
            latestReferenceRequested = VideoEditChatIntent.requestsLatestReference(utterance)
        )
        val reference = inputs.referenceUri
            ?: throw IllegalArgumentException("Reference video kidaikkala. Chat-la video attach pannunga or Workspace/Reference Videos-la add pannunga.")
        val analyzer = ReferenceVideoAnalyzer(context)
        val profile = analyzer.analyze(reference)
        val store = VideoStyleProfileStore(context)
        store.save(profile)
        val key = store.cacheKey(reference, profile.durationMs)
        val brain = CapCutEditBrainStore(context)
        val correction = correctionText(utterance)
        if (correction != null) {
            brain.approveCorrection(key, correction)
            brain.clearCachedPlan(key)
        }
        val cached: CapCutEditPlan? = if (correction == null) brain.cachedPlan(key)?.let { CapCutEditPlan.fromJson(it) } else null
        val plan: CapCutEditPlan = cached ?: brain.saveReference(key, profile, CapCutEditPlanBuilder.from(key, profile))
        if (cached == null) {
            com.kingston.jarvis.workspace.WorkspaceFolderStore.saveTextFile(
                context, "JARVIS-CapCut-plan-" + key.take(16) + ".json", "application/json", plan.toJson()
            )
        }
        return (if (correction != null) "Kingston correction saved to local Edit Brain. " else "") +
            "CapCut reference plan ready. " + plan.steps.size + " steps prepared; " +
            plan.steps.count { !it.supported } + " effect, mask, caption or SFX details need visual confirmation. " +
            "Analysis and plan reused from local cache when available. Open CapCut manually; I did not use the JARVIS editor or export."
    }
}
