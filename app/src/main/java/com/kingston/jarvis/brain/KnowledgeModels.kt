package com.kingston.jarvis.brain

data class KnowledgeItem(
    val id:Int=0,
    val source:String,
    val title:String,
    val description:String,
    val url:String,
    val license:String
)

data class KnowledgeSource(
    val title:String,
    val source:String,
    val license:String,
    val url:String
)
