package com.kingston.jarvis.brain

import android.content.Context
import com.kingston.jarvis.control.WatchLearnStore
import com.kingston.jarvis.search.SearchStore

/** Evidence-bounded idea prompts. It never fabricates performance or posting-time metrics. */
object ReelsBrainPolicy {
    fun hasEnoughEvidence(approvedLearnNotes: Int, approvedResearchItems: Int, cachedAnswerAvailable: Boolean): Boolean =
        approvedLearnNotes.coerceAtLeast(0) + approvedResearchItems.coerceAtLeast(0) + if (cachedAnswerAvailable) 1 else 0 >= 2
}

object ReelsBrain {
    data class Ideas(val message:String, val evidenceCount:Int)
    fun ideas(context:Context, request:String):Ideas {
        val notes=WatchLearnStore.approved(context)
        val staged=SearchStore(context).latest().filter{it.approved}.take(20)
        val cache=CommonAnswerCache.get("what is a reel hook")
        val evidence=notes.size+staged.size+(if(cache!=null)1 else 0)
        if(!ReelsBrainPolicy.hasEnoughEvidence(notes.size,staged.size,cache!=null)) return Ideas("Data pothaadhu. Learn Mode step notes approve pannunga; illa approved public-source research add pannunga.",evidence)
        val pattern=notes.take(5).joinToString("; ").ifBlank{"approved short-form editing notes"}
        val source=staged.take(3).joinToString("; "){it.title}.ifBlank{"approved local learning notes"}
        val hooks=listOf("Oru kelvi: ${notes.firstOrNull()?:"Indha trick theriyuma?"}","Idha paakkaama pogaadheenga: ${notes.getOrNull(1)?:"oru simple editing idea"}","Before vs after: ${notes.getOrNull(2)?:"oru quick transformation"}")
        val kind=when { request.contains("caption",true)->"caption";request.contains("title",true)->"title";request.contains("hook",true)->"hook";else->"idea" }
        val suggestions=hooks.mapIndexed{i,h->when(kind){"caption"->"$h — save this editing tip";"title"->"${listOf("Quick Edit Breakdown","One-Minute Reel Lesson","Before & After Edit")[i]}";"hook"->h;else->"$h. Middle: show one clear step. Ending: reveal the result and connect back to the opening."}}
        val cached=runCatching{com.kingston.jarvis.control.DashboardSnapshotCache.load(context,"current_app")?.first}.getOrNull().orEmpty()
        val cachedPostTime=Regex("(?im)^\\s*(?:best time to post|posting time|followers most active)\\s*[:：—-]\\s*(.{2,60})$").find(cached)?.groupValues?.get(1)?.trim()
        val ending=if(kind=="caption")"Hashtag ideas: #VideoEditing #ReelsTips #TamilCreators (topic-based suggestions; reach guarantee illa)." else "Structure: hook → one demonstrated step → result → loop back."
        val timeNote=cachedPostTime?.let{"Dashboard cache-la irundha best post time: $it."} ?: "Dashboard cache-la verified best-post-time data illa; time suggest pannala."
        return Ideas("3 ${kind} ideas: 1) ${suggestions[0]} 2) ${suggestions[1]} 3) ${suggestions[2]}. Learning basis: $pattern. Source notes: $source. $ending $timeNote",evidence)
    }
}
