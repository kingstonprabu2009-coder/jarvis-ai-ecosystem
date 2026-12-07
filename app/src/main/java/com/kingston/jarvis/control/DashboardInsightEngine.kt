package com.kingston.jarvis.control

import java.util.Locale

/** Evidence-only insights; no invented benchmarks or unsupported quality labels. */
data class DashboardInsight(val summary:String,val details:List<String>)
object DashboardInsightEngine {
    fun analyze(appName:String, metrics:List<DashboardMetricCard>):DashboardInsight {
        if(metrics.isEmpty()) return DashboardInsight("Data pothaadhu; readable metrics kidaikkala.", listOf("Metrics padikka mudiyala; guess pannala."))
        val byKey=metrics.associateBy { it.key }
        val details=mutableListOf<String>()
        metrics.filter { it.trend != null }.forEach { m ->
            details += (m.label + ": " + m.value + " · " + m.trend)
        }
        val views=number(byKey["views"]?.value)
        val likes=number(byKey["likes"]?.value)
        val comments=number(byKey["comments"]?.value)
        val shares=number(byKey["shares"]?.value)
        if(views!=null && views>0.0 && (likes!=null || comments!=null || shares!=null)) {
            val interactions=(likes?:0.0)+(comments?:0.0)+(shares?:0.0)
            details += "Visible interaction rate: " + String.format(Locale.ROOT,"%.2f%%",interactions/views*100.0) + " (likes + comments + shares / views)"
        } else details += "Engagement rate calculate panna data pothaadhu (views + interactions thevai)."
        if(details.none { it.contains("முன்னைவிட") || it.contains("மாற்றமில்லை") }) details.add(0,"Previous-read comparison data innum illa.")
        return DashboardInsight(details.take(3).joinToString(". ").take(420),details.take(12))
    }
    private fun number(raw:String?):Double? {
        if(raw==null || raw.endsWith("%")) return null
        val m=Regex("(?i)^\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)\\s*([KMB])?\\s*$").matchEntire(raw)?:return null
        val n=m.groupValues[1].replace(",","").toDoubleOrNull()?:return null
        return n*when(m.groupValues[2].uppercase(Locale.ROOT)){"K"->1e3;"M"->1e6;"B"->1e9;else->1.0}
    }
}

/** Persists only verified snapshot text; no comment author data is separately logged. */
object DashboardSnapshotCache {
    private const val PREFS="jarvis_dashboard_snapshot_cache_v1"
    fun save(context:android.content.Context,appName:String,snapshot:String) {
        if(!snapshot.startsWith("READ-ONLY DASHBOARD SNAPSHOT") || snapshot.length>12000) return
        val prefix=snapshot.substringBefore("Visible labels and values:")
        val visible=snapshot.substringAfter("Visible labels and values:","").substringBefore("Quick Thanglish meaning:")
        val labels="average view duration|total watch time|accounts reached|engaged accounts|profile visits|website taps|link clicks|product views|profile activity|impressions|subscribers|followers|engagement|watch time|commission|revenue|orders|sales|comments|shares|saves|likes|clicks|reach|views"
        val safeLines=visible.lines().map{it.trim()}.filter{it.matches(Regex("(?i)^•?\\s*(?:"+labels+")\\b\\s*(?:[:：—-]\\s*)?(?:[0-9][0-9,.]*[KMB]?%?)?\\s*$")) || it.matches(Regex("(?i)^•?\\s*[0-9][0-9,.]*[KMB]?%?\\s*$"))}
        val safeSnapshot=prefix+"Visible labels and values:\n"+safeLines.joinToString("\n")+"\n"
        context.getSharedPreferences(PREFS,android.content.Context.MODE_PRIVATE).edit()
            .putString(key(appName),safeSnapshot).putLong(key(appName)+"_saved_at",System.currentTimeMillis()).apply()
    }
    fun load(context:android.content.Context,appName:String):Pair<String,Long>? {
        val p=context.getSharedPreferences(PREFS,android.content.Context.MODE_PRIVATE)
        val snapshot=p.getString(key(appName),null)?.takeIf{it.startsWith("READ-ONLY DASHBOARD SNAPSHOT")}?:return null
        return snapshot to p.getLong(key(appName)+"_saved_at",0L)
    }
    private fun key(name:String)=name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"),"_").trim('_').ifBlank{"current_app"}
}
