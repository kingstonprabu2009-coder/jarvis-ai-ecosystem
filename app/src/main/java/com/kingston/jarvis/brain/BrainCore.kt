package com.kingston.jarvis.brain
import android.content.Context
import org.json.JSONObject
data class BrainStep(val id:Int,val action:String,val description:String,val status:String="pending")
data class BrainPlan(val goal:String,val steps:List<BrainStep>)
class BrainCore(context:Context) {
    private val prefs=context.getSharedPreferences("jarvis_memory_v1",Context.MODE_PRIVATE)
    fun plan(goal:String):BrainPlan {
        require(goal.isNotBlank()){"Request cannot be empty"}
        val pieces=goal.split(Regex("(?i)\\bthen\\b|[,;]")).map{it.trim().trimEnd('.')}.filter{it.isNotBlank()}
        val tasks=if(pieces.size>1)pieces else listOf("Understand: $goal","Prepare a safe plan","Verify result")
        return BrainPlan(goal,tasks.mapIndexed{i,t->BrainStep(i+1,if(i==0)"analyze" else if(i==tasks.lastIndex)"verify" else "execute",t)})
    }
    fun remember(key:String,value:String){if(key.isBlank()||value.isBlank())return;val o=JSONObject(prefs.getString("memory","{}")?:"{}");o.put(key,value);prefs.edit().putString("memory",o.toString()).apply()}
    fun recall(key:String):String?=JSONObject(prefs.getString("memory","{}")?:"{}").optString(key).takeIf{it.isNotBlank()}
    fun memorySnapshot():Map<String,String>{val o=JSONObject(prefs.getString("memory","{}")?:"{}");return o.keys().asSequence().associateWith{o.optString(it)}}
    fun answer(text:String):String {val p=plan(text);return "JARVIS offline core: request understood. I prepared ${p.steps.size} steps. No language model is configured, so this is not a generated AI answer."}
}
