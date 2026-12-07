package com.kingston.jarvis.search

data class SearchItem(val id:String,val provider:String,val title:String,val description:String,val url:String,val license:String,val topic:String,val collectedAt:Long=System.currentTimeMillis(),val approved:Boolean=false)
data class SearchBatch(val topic:String,val items:List<SearchItem>,val summary:String="")
