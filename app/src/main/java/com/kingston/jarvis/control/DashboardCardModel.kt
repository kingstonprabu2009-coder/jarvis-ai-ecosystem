package com.kingston.jarvis.control

import android.content.Context
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

data class DashboardMetricCard(val key:String,val label:String,val value:String,val trend:String?=null,val trendDirection:Int=0)
data class DashboardCard(val id:String,val appName:String,val lastUpdated:String,val status:String,val metrics:List<DashboardMetricCard>,val dateRange:String,val insights:List<String> = emptyList(),val summary:String = "",val tips:List<String> = emptyList(),val commentsSummary:String = "")

/** Converts only the exact text snapshot emitted by Part A into displayable card data. */
object DashboardCardFactory {
    private val metricLabels=listOf(
        "average view duration","total watch time","accounts reached","engaged accounts",
        "profile visits","website taps","link clicks","product views","profile activity",
        "impressions","subscribers","followers","engagement","watch time","commission",
        "revenue","orders","sales","comments","shares","saves","likes","clicks","reach","views"
    )
    private val metricLine=Regex("(?i)^("+metricLabels.joinToString("|"){Regex.escape(it)}+")\\b\\s*[:：—-]?\\s*(.*)$")
    private val numericValue=Regex("^\\s*(-?\\d[\\d,]*(?:\\.\\d+)?)\\s*([KMB])?\\s*(%)?\\s*$",RegexOption.IGNORE_CASE)

    fun fromSnapshot(context:Context,requestedApp:String,snapshot:String):DashboardCard {
        val packageName=Regex("(?m)^App package:\\s*(.+)$").find(snapshot)?.groupValues?.get(1)?.trim().orEmpty()
        val appName=displayAppName(requestedApp,packageName)
        val updated=Regex("(?m)^Read at \\(device local time\\):\\s*(.+)$").find(snapshot)?.groupValues?.get(1)?.trim().orEmpty().ifBlank{"கிடைக்கவில்லை"}
        val range=Regex("(?m)^Date range shown:\\s*(.+)$").find(snapshot)?.groupValues?.get(1)?.trim().orEmpty()
        if(!snapshot.startsWith("READ-ONLY DASHBOARD SNAPSHOT")) return DashboardCard(UUID.randomUUID().toString(),appName,updated,"Dashboard data படிக்க முடியல",emptyList(),range)

        val visible=snapshot.substringAfter("Visible labels and values:\n","").substringBefore("Quick Thanglish meaning:")
        val lines=visible.lines().map{it.trim().removePrefix("•").trim()}.filter{it.isNotBlank()}
        val extracted=linkedMapOf<String,Pair<String,String>>()
        var index=0
        while(index<lines.size){
            val match=metricLine.matchEntire(lines[index])
            if(match!=null){
                val key=match.groupValues[1].lowercase(Locale.ROOT).replace(Regex("\\s+"),"_")
                val label=metricLabels.first{it.equals(match.groupValues[1],true)}
                var value=match.groupValues[2].trim().trimStart(':','：','-','—')
                if(value.isBlank() && index+1<lines.size){
                    val candidate=lines[index+1]
                    if(!metricLine.containsMatchIn(candidate)){value=candidate;index++}
                }
                if(value.isNotBlank() && value.length<=48) extracted[key]=label to value
            }
            index++
        }

        val prefs=context.getSharedPreferences("jarvis_dashboard_trends_v1",Context.MODE_PRIVATE)
        val metrics=extracted.map{(key,pair)->
            val (label,value)=pair
            val numeric=numericValue.matchEntire(value)
            val current=numeric?.let{toNumber(it)}
            val historyKey=appName.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"),"_")+"_"+key
            val previous=prefs.getString(historyKey+"_value",null)?.toDoubleOrNull()
            val previousRange=prefs.getString(historyKey+"_range",null)
            val card=if(current!=null && previous!=null && previousRange==range && range.isNotBlank()){
                val delta=current-previous
                val direction=when{delta>0.000001->1;delta< -0.000001->-1;else->0}
                val suffix=numeric?.groupValues?.get(2).orEmpty()
                val percent=numeric?.groupValues?.get(3).orEmpty()
                val formatted=formatDelta(abs(delta),suffix,percent)
                DashboardMetricCard(key,label,value,if(direction==0)"மாற்றமில்லை" else "முன்னைவிட "+(if(direction>0)"+$formatted" else "−$formatted"),direction)
            }else DashboardMetricCard(key,label,value)
            if(current!=null) prefs.edit().putString(historyKey+"_value",current.toString()).putString(historyKey+"_range",range).apply()
            card
        }
        val insight = DashboardInsightEngine.analyze(appName, metrics)
        return DashboardCard(UUID.randomUUID().toString(),appName,updated,if(metrics.isEmpty())"முக்கிய எண்கள் படிக்க முடியல" else "Accessibility-la visible-a irundha data mattum",metrics,range,insight.details,insight.summary)
    }

    private fun toNumber(match:MatchResult):Double?{
        val base=match.groupValues[1].replace(",","").toDoubleOrNull()?:return null
        val multiplier=when(match.groupValues[2].uppercase(Locale.ROOT)){"K"->1_000.0;"M"->1_000_000.0;"B"->1_000_000_000.0;else->1.0}
        return base*multiplier
    }
    private fun formatDelta(delta:Double,suffix:String,percent:String):String{
        val scaled=when(suffix.uppercase(Locale.ROOT)){"K"->delta/1_000.0;"M"->delta/1_000_000.0;"B"->delta/1_000_000_000.0;else->delta}
        val number=if(scaled>=100 || scaled%1.0==0.0)"%.0f".format(Locale.ROOT,scaled) else "%.1f".format(Locale.ROOT,scaled)
        return number+suffix+percent
    }
    private fun displayAppName(requested:String,packageName:String):String{
        if(requested.isNotBlank())return requested.replaceFirstChar{it.uppercase()}
        val pkg=packageName.lowercase(Locale.ROOT)
        return when{"instagram" in pkg->"Instagram";"youtube.creator" in pkg || "youtube_studio" in pkg->"YouTube Studio";"youtube" in pkg->"YouTube";"meesho" in pkg->"Meesho";"facebook" in pkg->"Facebook";else->packageName.substringAfterLast('.').ifBlank{"Dashboard"}}
    }
}
