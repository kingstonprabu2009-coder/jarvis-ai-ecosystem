package com.kingston.jarvis.brain

import android.content.Context
import com.kingston.jarvis.control.WatchLearnStore

/** Evidence-bounded idea prompts. It never fabricates performance or posting-time metrics. */
object ReelsBrainPolicy {
    fun hasEnoughEvidence(
        approvedLearnNotes: Int,
        separatelyApprovedKnowledgeItems: Int,
        cachedAnswerAvailable: Boolean,
        localMemoryItems: Int = 0,
    ): Boolean = approvedLearnNotes.coerceAtLeast(0) + separatelyApprovedKnowledgeItems.coerceAtLeast(0) +
        localMemoryItems.coerceAtLeast(0) + (if (cachedAnswerAvailable) 1 else 0) >= 2
}

object ReelsBrain {
    data class Ideas(val message:String, val evidenceCount:Int)
    fun ideas(context:Context, request:String, accountNamespace:String="guest", privateMode:Boolean=false):Ideas {
        val notes=if(privateMode)emptyList() else WatchLearnStore.approved(context)
        val knowledge=if(privateMode)emptyList() else KnowledgeStagingStore(context,accountNamespace).approved().filter(ResearchLearningBridgePolicy::canUseAsEvidence).take(20)
        val localMemory=if(LocalMemoryPolicy.canUseAsGenerationContext(privateMode))LocalMemoryStore.list(context).take(10) else emptyList()
        val cache=CommonAnswerCache.get("what is a reel hook")
        val evidence=notes.size+knowledge.size+localMemory.size+(if(cache!=null)1 else 0)
        if(!ReelsBrainPolicy.hasEnoughEvidence(notes.size,knowledge.size,cache!=null,localMemory.size)) return Ideas("Data pothaadhu. Learn Mode notes, separately approved research, illa local memory add pannunga.",evidence)
        val pattern=notes.take(5).joinToString("; ").ifBlank{"approved short-form editing notes"}
        val source=knowledge.take(3).joinToString("; "){it.title}.ifBlank{"no separately approved public research"}
        val knowledgeBasis=knowledge.take(3).joinToString("; "){it.title+": "+it.content.take(90)}.ifBlank{"no separately approved knowledge notes"}
        val memoryBasis=localMemory.take(3).joinToString("; "){it.text.take(80)}.ifBlank{"no local memory notes"}
        val hooks=listOf("Oru kelvi: ${notes.firstOrNull()?:"Indha trick theriyuma?"}","Idha paakkaama pogaadheenga: ${notes.getOrNull(1)?:"oru simple editing idea"}","Before vs after: ${notes.getOrNull(2)?:"oru quick transformation"}")
        val kind=when { request.contains("caption",true)->"caption";request.contains("title",true)->"title";request.contains("hook",true)->"hook";else->"idea" }
        val suggestions=hooks.mapIndexed{i,h->when(kind){"caption"->"$h — save this editing tip";"title"->"${listOf("Quick Edit Breakdown","One-Minute Reel Lesson","Before & After Edit")[i]}";"hook"->h;else->"$h. Middle: show one clear step. Ending: reveal the result and connect back to the opening."}}
        val cached=runCatching{com.kingston.jarvis.control.DashboardSnapshotCache.load(context,"current_app")?.first}.getOrNull().orEmpty()
        val cachedPostTime=Regex("(?im)^\\s*(?:best time to post|posting time|followers most active)\\s*[:：—-]\\s*(.{2,60})$").find(cached)?.groupValues?.get(1)?.trim()
        val ending=if(kind=="caption")"Hashtag ideas: #VideoEditing #ReelsTips #TamilCreators (topic-based suggestions; reach guarantee illa)." else "Structure: hook → one demonstrated step → result → loop back."
        val timeNote=cachedPostTime?.let{"Dashboard cache-la irundha best post time: $it."} ?: "Dashboard cache-la verified best-post-time data illa; time suggest pannala."
        return Ideas("3 ${kind} ideas: 1) ${suggestions[0]} 2) ${suggestions[1]} 3) ${suggestions[2]}. Learning basis: $pattern. Approved research: $source. Separately approved knowledge: $knowledgeBasis. Local memory: $memoryBasis. $ending $timeNote",evidence)
    }
}
