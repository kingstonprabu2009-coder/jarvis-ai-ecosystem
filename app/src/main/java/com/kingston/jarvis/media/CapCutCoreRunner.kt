package com.kingston.jarvis.media

import android.content.Context
import android.os.SystemClock
import com.kingston.jarvis.control.JarvisAccessibilityService
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

internal object CapCutRunCompletion {
    fun status(skippedStepIndices: List<Int>): String =
        if (skippedStepIndices.isEmpty()) "complete" else "needs_attention"
}

/** Accessibility-label-only CapCut runner. A checkpoint is advanced only after the next UI is verified. */
class CapCutCoreRunner private constructor(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("jarvis_capcut_core_runner_v1", Context.MODE_PRIVATE)

    data class Step(val label: String, val readyLabel: String)

    companion object {
        private val allowedLabels = setOf(
            "Split", "Speed", "Normal", "Change audio pitch", "Text", "Add text", "Enter text"
        )
        private val eventLock = Object()
        @Volatile private var eventGeneration = 0L
        @Volatile private var active: CapCutCoreRunner? = null
        @Volatile private var running = false
        @Volatile private var stopRequested = false
        private val executor: ExecutorService = Executors.newSingleThreadExecutor { task ->
            Thread(task, "jarvis-capcut-runner").apply { isDaemon = true }
        }

        fun onAccessibilityWindowChanged() {
            synchronized(eventLock) {
                eventGeneration++
                eventLock.notifyAll()
            }
        }

        private fun generation(): Long = eventGeneration

        private fun awaitEventAfter(previous: Long, timeoutMs: Long): Boolean {
            val deadline = SystemClock.elapsedRealtime() + timeoutMs
            synchronized(eventLock) {
                while (eventGeneration == previous) {
                    val remaining = deadline - SystemClock.elapsedRealtime()
                    if (remaining <= 0L) return false
                    eventLock.wait(remaining)
                }
                return true
            }
        }

        fun stopActive() {
            stopRequested = true
            active?.prefs?.edit()?.putString("status", "paused")?.apply()
        }

        fun start(context: Context, planId: String, steps: List<Step>): Boolean {
            if (planId.isBlank() || steps.isEmpty() || steps.any {
                    it.label !in allowedLabels || it.readyLabel.isBlank() || it.readyLabel.length > 80
                }) return false
            val runner = CapCutCoreRunner(context)
            runner.persistPlan(planId, steps)
            runner.prefs.edit().putInt("last_done_step", -1).putString("skipped_steps", "[]").putString("status", "running").apply()
            active = runner
            stopRequested = false
            runner.launchFromCheckpoint()
            return true
        }

        /** Called when the Accessibility service reconnects; a running plan resumes after its last checkpoint. */
        fun resume(service: JarvisAccessibilityService) {
            val runner = CapCutCoreRunner(service)
            if (runner.prefs.getString("status", "") != "running") return
            active = runner
            stopRequested = false
            runner.launchFromCheckpoint()
        }
    }

    fun tapByLabel(label: String): Boolean {
        val service = JarvisAccessibilityService.active ?: return false
        return tapByLabel(label, service)
    }

    fun tapByLabel(label: String, service: JarvisAccessibilityService): Boolean {
        if (label !in allowedLabels || stopRequested) return false
        return service.tapCapCutNodeByExactLabel(label)
    }

    private fun persistPlan(planId: String, steps: List<Step>) {
        val array = JSONArray().apply {
            steps.forEach { put(JSONObject().put("label", it.label).put("ready_label", it.readyLabel)) }
        }
        prefs.edit().putString("plan_id", planId).putString("steps", array.toString()).apply()
    }

    private fun loadSteps(): List<Step> = runCatching {
        val array = JSONArray(prefs.getString("steps", "[]") ?: "[]")
        buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                add(Step(item.optString("label"), item.optString("ready_label")))
            }
        }
    }.getOrDefault(emptyList())

    private fun launchFromCheckpoint() {
        synchronized(companionLock) {
            if (running) return
            running = true
        }
        executor.execute {
            try {
                runPlan()
            } finally {
                running = false
            }
        }
    }

    private fun runPlan() {
        val steps = loadSteps()
        if (steps.isEmpty() || steps.any { it.label !in allowedLabels || it.readyLabel.isBlank() }) {
            prefs.edit().putString("status", "invalid").apply()
            return
        }
        val skipped = runCatching {
            val stored = JSONArray(prefs.getString("skipped_steps", "[]") ?: "[]")
            (0 until stored.length()).map { stored.optInt(it) }.toMutableList()
        }.getOrDefault(mutableListOf())
        val lastDone = prefs.getInt("last_done_step", -1)
        for (index in (lastDone + 1) until steps.size) {
            if (stopRequested) return
            val step = steps[index]
            var completed = false
            var attempt = 0
            while (attempt < 2 && !completed && !stopRequested) {
                attempt++
                val before = generation()
                val tapped = tapByLabel(step.label)
                val ready = if (tapped) awaitReady(step.readyLabel, before) else false
                completed = tapped && ready
                if (!completed) recordStep(index, step.label, "${if (attempt == 1) "RETRY" else "SKIP"}: ${if (!tapped) "kandupidikka mudiyala" else "ready timeout"}")
            }
            if (stopRequested) return
            if (!completed && index !in skipped) {
                skipped += index
                prefs.edit().putString("skipped_steps", JSONArray(skipped).toString()).apply()
            }
            // Checkpoint every attempted step, but never report a partial run as fully complete.
            prefs.edit().putInt("last_done_step", index).putString("last_result", if (completed) "done" else "skipped").apply()
            recordStep(index, step.label, if (completed) "DONE" else "SKIPPED")
        }
        if (!stopRequested) prefs.edit().putString("status", CapCutRunCompletion.status(skipped)).apply()
    }

    private fun awaitReady(label: String, generationBeforeTap: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + 3_000L
        var generation = generationBeforeTap
        while (!stopRequested) {
            val service = JarvisAccessibilityService.active
            if (service == null) {
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining <= 0L || !awaitEventAfter(generation, remaining)) return false
                generation = generation()
                continue
            }
            val screen = service.capCutVisibleScreen() ?: return false
            if (!CapCutScreenMapper.safeToContinue(screen)) return false
            if (screen.labels.any { it.equals(label, true) }) return true
            val remaining = deadline - SystemClock.elapsedRealtime()
            if (remaining <= 0L) return false
            if (!awaitEventAfter(generation, remaining)) return false
            generation = generation()
        }
        return false
    }

    private fun recordStep(index: Int, label: String, result: String) {
        val rows = JSONArray(prefs.getString("step_log", "[]") ?: "[]")
        rows.put(JSONObject().put("step", index).put("label", label).put("result", result).put("at_ms", System.currentTimeMillis()))
        while (rows.length() > 200) rows.remove(0)
        prefs.edit().putString("step_log", rows.toString()).apply()
    }

    private object companionLock
}
