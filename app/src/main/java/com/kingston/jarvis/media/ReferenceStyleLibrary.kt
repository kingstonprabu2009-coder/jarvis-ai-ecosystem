package com.kingston.jarvis.media

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** Voice-only, local reference/style/template library. No media or style data is uploaded. */
object ReferenceStyleLibrary {
    data class Intent(val action: String, val name: String? = null)
    data class Result(val message: String, val handled: Boolean = true)

    private const val PREFS = "jarvis_reference_style_library_v1"
    private const val REFERENCES = "references"
    private const val TEMPLATES = "templates"
    private const val PENDING_DELETE = "pending_delete"
    private const val MAX_ENTRIES = 100

    fun parse(text: String): Intent? {
        val s = normalize(text)
        val name = "([\\p{L}\\p{N} _.-]{1,72})"
        Regex("(?:indha|intha) reference save pannu\\s*(?:peru|name)\\s*[:=]?\\s*$name", RegexOption.IGNORE_CASE).find(s)?.let { return Intent("save_reference", it.groupValues[1].trim()) }
        Regex("save this reference(?: video)? as\\s*$name", RegexOption.IGNORE_CASE).find(s)?.let { return Intent("save_reference", it.groupValues[1].trim()) }
        Regex("(?:template save pannu|save template)(?:\\s*(?:peru|name)?\\s*)[:=]?\\s*$name", RegexOption.IGNORE_CASE).find(s)?.let { return Intent("save_template", it.groupValues[1].trim()) }
        if (listOf("library la enna irukku", "library-la enna irukku", "what is in my library", "list reference library", "library list").any { s.contains(it) }) return Intent("list")
        if (listOf("indha style vendaam", "intha style vendaam", "delete this style", "remove this style").any { s.contains(it) }) return Intent("delete_request")
        Regex("(?:delete|remove) style\\s+$name", RegexOption.IGNORE_CASE).find(s)?.let { return Intent("delete_request", it.groupValues[1].trim()) }
        Regex("(?:use|apply)\\s+$name\\s+style", RegexOption.IGNORE_CASE).find(s)?.let { return Intent("use_style", it.groupValues[1].trim()) }
        Regex("$name\\s+style[- ]?la pannu", RegexOption.IGNORE_CASE).find(s)?.let { return Intent("use_style", it.groupValues[1].trim()) }
        Regex("$name\\s+template podu", RegexOption.IGNORE_CASE).find(s)?.let { return Intent("use_template", it.groupValues[1].trim()) }
        if (s in setOf("aama", "ஆம்", "yes", "confirm", "confirm delete")) return Intent("confirm_delete")
        if (s in setOf("illa", "இல்லை", "no", "cancel")) return Intent("cancel_delete")
        return null
    }

    fun hasPendingDelete(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(PENDING_DELETE)

    fun promoteApprovedNotes(context: Context, notes: List<String>): String {
        if (notes.isEmpty()) return "Approved notes illa; promote pannala."
        val prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val templates=readMap(prefs.getString(TEMPLATES,"{}"))
        val profile=JSONObject().put("shots",JSONArray()).put("transitions",JSONArray())
            .put("speed_changes",JSONArray()).put("captions",JSONArray())
            .put("learned_notes",JSONArray().also { a -> notes.take(50).forEach(a::put) })
        templates[key("Learned Notes")]=JSONObject().put("name","Learned Notes").put("profile",profile.toString()).toString()
        prefs.edit().putString(TEMPLATES,JSONObject(templates as Map<*,*>).toString()).apply()
        return "${notes.size} approved notes Learned Notes style entry-la save aachu."
    }

    fun execute(context: Context, intent: Intent, privateMode: Boolean, selectedUris: List<Uri> = emptyList()): Result {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (privateMode && intent.action !in setOf("list", "use_style", "use_template", "cancel_delete"))
            return Result("Private Mode-la library save/delete panna maatten.")
        val refs = readMap(prefs.getString(REFERENCES, "{}"))
        val templates = readMap(prefs.getString(TEMPLATES, "{}"))
        when (intent.action) {
            "save_reference" -> {
                val source = selectedUris.lastOrNull() ?: CapCutReferenceStore(context).lastReference()
                    ?: com.kingston.jarvis.workspace.WorkspaceFolderStore.listReferenceVideos(context).firstOrNull()?.uri
                    ?: return Result("Reference video select pannunga; appuram save panna mudiyum.")
                val display = runCatching { com.kingston.jarvis.media.ChatAttachmentProcessor.displayName(context, source) }.getOrDefault("reference.mp4")
                val saved = com.kingston.jarvis.workspace.WorkspaceFolderStore.saveReferenceVideo(context, source, intent.name ?: "Reference")
                    ?: return Result("Workspace Reference Videos folder writable-ah illa; save pannala.")
                CapCutReferenceStore(context).remember(saved)
                refs[key(intent.name!!)] = JSONObject().put("name", intent.name).put("uri", saved.toString()).put("source_name", display).put("profile_key", "").toString()
                prefs.edit().putString(REFERENCES, JSONObject(refs as Map<*, *>).toString()).apply()
                return Result("${intent.name} reference, Workspace Reference Videos-la save pannitten.")
            }
            "use_style", "use_template" -> {
                val sourceMap = if (intent.action == "use_template") templates else refs
                val found = fuzzy(sourceMap.keys, intent.name.orEmpty())
                if (found == null) return Result("Andha style/template library-la illa.")
                if (found.startsWith("AMBIGUOUS:")) return Result("Edhu ${intent.name}? ${found.removePrefix("AMBIGUOUS:").replace(",", ", ")} nu sollunga.")
                val entry = runCatching { JSONObject(sourceMap[found]) }.getOrNull() ?: return Result("Saved style record read panna mudiyala.")
                val profile = when {
                    intent.action == "use_template" -> entry.optString("profile")
                    else -> {
                        val uri = entry.optString("uri").takeIf { it.isNotBlank() }?.let(Uri::parse)
                            ?: return Result("Saved reference URI kidaikkala.")
                        val analyzer = ReferenceVideoAnalyzer(context)
                        val duration = analyzer.durationMs(uri)
                        if (duration <= 0L) return Result("Reference video open panna mudiyala.")
                        val store = VideoStyleProfileStore(context)
                        val cacheKey = store.cacheKey(uri, duration)
                        store.loadCached(cacheKey)?.toJson() ?: analyzer.analyze(uri).toJson().also { json ->
                            entry.put("profile_key", cacheKey).put("profile", json)
                            refs[found] = entry.toString()
                            prefs.edit().putString(REFERENCES, JSONObject(refs as Map<*, *>).toString()).apply()
                            com.kingston.jarvis.workspace.WorkspaceFolderStore.saveTextFile(context, "JARVIS-style-${found.take(40)}.json", "application/json", json)
                        }
                    }
                }
                val parsed = JSONObject(profile)
                val shots = parsed.optJSONArray("shots")?.length() ?: 0
                val cuts = parsed.optJSONArray("transitions")?.length() ?: 0
                val speeds = parsed.optJSONArray("speed_changes")?.length() ?: 0
                val captions = parsed.optJSONArray("captions")?.length() ?: 0
                val learned = parsed.optJSONArray("learned_notes")?.length() ?: 0
                prefs.edit().putString("last_profile", profile).putString("last_style_name", found).apply()
                return Result("${entry.optString("name", found)} style plan ready. $shots shots, $cuts transitions, $speeds speed-change candidates, $captions caption windows, $learned approved learning notes. CapCut-ku apply pannala; plan mattum local-ah ready.")
            }
            "save_template" -> {
                val profile = prefs.getString("last_profile", null) ?: return Result("Mudhal-la oru saved reference style-a analyse pannunga.")
                templates[key(intent.name!!)] = JSONObject().put("name", intent.name).put("profile", profile).put("comparison_score", JSONObject.NULL).toString()
                prefs.edit().putString(TEMPLATES, JSONObject(templates as Map<*, *>).toString()).apply()
                return Result("${intent.name} template local-ah save pannitten.")
            }
            "list" -> {
                val names = (refs.values.mapNotNull { runCatching { JSONObject(it).optString("name") }.getOrNull() } + templates.values.mapNotNull { runCatching { JSONObject(it).optString("name") }.getOrNull() })
                return Result(if (names.isEmpty()) "Reference/style library empty-ah irukku." else "Library-la ${names.size} item: ${names.joinToString(", ")}. ")
            }
            "delete_request" -> {
                val query = intent.name ?: prefs.getString("last_style_name", null)
                    ?: return Result("Endha style delete pannanum-nu peyar sollunga.")
                val found = fuzzy(refs.keys + templates.keys, query) ?: return Result("Andha style library-la kidaikkala.")
                if (found.startsWith("AMBIGUOUS:")) return Result("Edha delete pannanum? ${found.removePrefix("AMBIGUOUS:").replace(",", ", ")} nu sollunga.")
                prefs.edit().putString(PENDING_DELETE, found).apply()
                val label = runCatching { JSONObject(refs[found] ?: templates[found] ?: "{}").optString("name", found) }.getOrDefault(found)
                return Result("$label delete pannanuma? Idhu dhaana? Aama sollunga; illa-na cancel.")
            }
            "confirm_delete" -> {
                val pending = prefs.getString(PENDING_DELETE, null) ?: return Result("Delete confirmation pending illa.")
                refs.remove(pending); templates.remove(pending)
                prefs.edit().putString(REFERENCES, JSONObject(refs as Map<*, *>).toString()).putString(TEMPLATES, JSONObject(templates as Map<*, *>).toString()).remove(PENDING_DELETE).apply()
                return Result("Style library entry delete pannitten. Original video Workspace-la irukkum.")
            }
            "cancel_delete" -> { prefs.edit().remove(PENDING_DELETE).apply(); return Result("Delete cancel pannitten.") }
        }
        return Result("Indha library command puriyala.")
    }

    private fun readMap(raw: String?): MutableMap<String, String> = runCatching {
        val json = JSONObject(raw ?: "{}")
        buildMap { val keys = json.keys(); while (keys.hasNext()) { val k = keys.next(); put(k, json.opt(k).toString()) } }.toMutableMap()
    }.getOrDefault(mutableMapOf())
    private fun key(name: String) = normalize(name).replace(Regex("[^\\p{L}\\p{N}]"), "")
    private fun normalize(value: String) = value.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}._ -]"), " ").replace(Regex("\\s+"), " ").trim()
    private fun fuzzy(keys: Collection<String>, query: String): String? {
        val q = key(query); if (q.isBlank()) return null
        val ranked = keys.map { it to if (it == q) 1f else if (it.contains(q) || q.contains(it)) 0.86f else {
            val a = it.toSet(); val b = q.toSet(); a.intersect(b).size.toFloat() / a.union(b).size.coerceAtLeast(1)
        } }.sortedByDescending { it.second }
        if (ranked.isEmpty() || ranked.first().second < 0.55f) return null
        if (ranked.size > 1 && ranked[0].second - ranked[1].second < 0.12f)
            return "AMBIGUOUS:" + ranked.take(3).map { it.first }.joinToString(",")
        return ranked.first().first
    }
}
