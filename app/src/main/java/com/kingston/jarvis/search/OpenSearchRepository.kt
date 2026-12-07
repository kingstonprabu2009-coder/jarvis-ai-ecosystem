package com.kingston.jarvis.search

import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** Uses public, unauthenticated APIs only. It never opens Google Search or authenticated pages. */
private class SearchHttpException(val status:Int):IOException("HTTP $status")

class OpenSearchRepository {
    fun search(topic:String):List<SearchItem>{
        val safe=SearchSafetyPolicy.safeTopic(topic)?:return emptyList()
        val rows=mutableListOf<SearchItem>()
        runCatching{rows+=wikipedia(safe)}
        runCatching{rows+=github(safe)}
        runCatching{rows+=huggingFace(safe,"datasets")}
        runCatching{rows+=huggingFace(safe,"models")}
        runCatching{rows+=kaggle(safe)}
        runCatching{rows+=rss(safe)}
        return rows.mapNotNull{SearchSafetyPolicy.sanitize(it,allowTransientRss=true)}.distinctBy{it.id}.take(30)
    }
    fun collectConfigured(context:android.content.Context,topics:List<String>,shouldContinue:()->Boolean):List<SearchItem>{
        // The source manifest is shared with the Python daily collector.
        val manifest=context.assets.open("daily_sources.json").bufferedReader().use{JSONObject(it.readText())}
        val useGithub=manifest.has("github_repository_searches")
        val useDatasets=manifest.has("huggingface_datasets")
        val useModels=manifest.has("huggingface_models")
        val useKaggle=manifest.has("kaggle_queries")
        val topicLabels=linkedMapOf<String,String>()
        listOf("huggingface_datasets","huggingface_models","github_repository_searches","kaggle_queries").forEach{key->val rows=manifest.optJSONArray(key)?:return@forEach;for(i in 0 until rows.length()){val row=rows.getJSONObject(i);topicLabels[row.optString("query")]=row.optString("topic","custom")}}
        val out=mutableListOf<SearchItem>()
        for(topic in topics.take(20)){
            if(!shouldContinue())break
            val category=topicLabels.entries.firstOrNull{it.key.equals(topic,true)}?.value?:"custom"
            if(useGithub)runCatching{out+=github(topic,category)}
            if(!shouldContinue())break
            if(useDatasets)runCatching{out+=huggingFace(topic,category,"datasets")}
            if(!shouldContinue())break
            if(useModels)runCatching{out+=huggingFace(topic,category,"models")}
            if(!shouldContinue())break
            if(useKaggle)runCatching{out+=kaggle(topic,category)}
        }
        return out.distinctBy{it.id}.take(120)
    }
    private fun wikipedia(q:String):List<SearchItem>{
        val encoded=enc(q);val data=getJson("https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=$encoded&gsrlimit=8&prop=extracts%7Cinfo&exintro=1&explaintext=1&inprop=url&format=json")
        val pages=data.optJSONObject("query")?.optJSONObject("pages")?:return emptyList()
        val result=mutableListOf<SearchItem>();val keys=pages.keys();while(keys.hasNext()){
            val p=pages.getJSONObject(keys.next());val title=p.optString("title");val desc=p.optString("extract").take(1000);val url=p.optString("fullurl").ifBlank{"https://en.wikipedia.org/?curid="+p.optString("pageid")}
            if(SearchSafetyPolicy.accept(title,desc,"cc-by-sa-4.0",url))result+=SearchItem(SearchSafetyPolicy.stableId("Wikipedia",p.optString("pageid")),"Wikipedia",title,desc,url,"CC-BY-SA-4.0",q)
        };return result
    }
    private fun github(q:String,topic:String=q):List<SearchItem>{
        val data=getJson("https://api.github.com/search/repositories?q=${enc(q)}+in:name,description,readme&sort=stars&order=desc&per_page=12")
        val arr=data.optJSONArray("items")?:JSONArray();val result=mutableListOf<SearchItem>();for(i in 0 until arr.length()){
            val p=arr.getJSONObject(i);val lic=p.optJSONObject("license")?.optString("spdx_id").orEmpty();val name=p.optString("full_name");val desc=p.optString("description");val url=p.optString("html_url")
            if(SearchSafetyPolicy.accept(name,desc,lic,url))result+=SearchItem(SearchSafetyPolicy.stableId("GitHub",name),"GitHub",name,desc,url,SearchSafetyPolicy.normalizeLicense(lic),topic)
        };return result
    }
    private fun huggingFace(q:String,topic:String=q,kind:String="datasets"):List<SearchItem>{
        val data=getJsonArray("https://huggingface.co/api/$kind?search=${enc(q)}&limit=12&full=true")
        val result=mutableListOf<SearchItem>();for(i in 0 until data.length()){
            val p=data.getJSONObject(i);val id=p.optString("id");val card=p.optJSONObject("cardData")?:JSONObject();val lic=card.optString("license");val desc=card.optString("description").ifBlank{p.optString("pipeline_tag")};val url="https://huggingface.co/$kind/$id"
            if(SearchSafetyPolicy.accept(id,desc,lic,url))result+=SearchItem(SearchSafetyPolicy.stableId("Hugging Face $kind",id),"Hugging Face $kind",id,desc,url,SearchSafetyPolicy.normalizeLicense(lic),topic)
        };return result
    }
    private fun kaggle(q:String,topic:String=q):List<SearchItem>{
        val data=getJsonArray("https://www.kaggle.com/api/v1/datasets/list?search=${enc(q)}&pageSize=10")
        val result=mutableListOf<SearchItem>();for(i in 0 until data.length()){
            val p=data.getJSONObject(i);val ref=p.optString("ref");val title=p.optString("title");val desc=p.optString("subtitle");val lic=p.optString("licenseName").ifBlank{p.optString("license")};val url="https://www.kaggle.com/datasets/$ref"
            if(ref.isNotBlank()&&SearchSafetyPolicy.accept(title,desc,lic,url))result+=SearchItem(SearchSafetyPolicy.stableId("Kaggle",ref),"Kaggle",title,desc,url,SearchSafetyPolicy.normalizeLicense(lic),topic)
        };return result
    }
    /** RSS headlines are transient live-search results only; no copyrighted feed text is staged. */
    private fun rss(q:String):List<SearchItem>{
        val feeds=listOf("https://hnrss.org/newest?q=${enc(q)}","https://www.reddit.com/search.rss?q=${enc(q)}&sort=new")
        val out=mutableListOf<SearchItem>();feeds.forEachIndexed{index,feed->runCatching{
            val bytes=getBytes(feed,900_000);val parser=Xml.newPullParser();parser.setInput(ByteArrayInputStream(bytes),"UTF-8");var event=parser.eventType;var inItem=false;var currentTag="";var title="";var link="";var desc=""
            while(event!=XmlPullParser.END_DOCUMENT){when(event){XmlPullParser.START_TAG->{if(parser.name.equals("item",true)||parser.name.equals("entry",true)){inItem=true;title="";link="";desc=""}else if(inItem&&parser.name.equals("link",true)){link=parser.getAttributeValue(null,"href")?:link};currentTag=parser.name};XmlPullParser.TEXT->{if(inItem){when(currentTag){"title"->title+=parser.text;"link"->link+=parser.text;"description","summary"->desc+=parser.text}}};XmlPullParser.END_TAG->{if(inItem&&(parser.name.equals("item",true)||parser.name.equals("entry",true))){val safeTitle=SearchSafetyPolicy.clean(title,180);val safeDesc=SearchSafetyPolicy.clean(desc,500);if(!safeTitle.isNullOrBlank()&&!safeDesc.isNullOrBlank()&&link.startsWith("https://"))out+=SearchItem(SearchSafetyPolicy.stableId("RSS$index",link),"RSS news",safeTitle,safeDesc,link,"metadata-only",q);inItem=false}}};event=parser.next()}
        }};return out.take(8)
    }
    private fun enc(value:String)=URLEncoder.encode(value,Charsets.UTF_8.name())
    private fun getJson(url:String)=JSONObject(String(getBytes(url,2_000_000),Charsets.UTF_8))
    private fun getJsonArray(url:String)=JSONArray(String(getBytes(url,2_000_000),Charsets.UTF_8))
    private fun getBytes(url:String,max:Int):ByteArray{
        var attempt=0;var last:Exception?=null;var retryDelayMs=500L
        while(attempt<2){var c:HttpURLConnection?=null;try{c=URL(url).openConnection() as HttpURLConnection;c.connectTimeout=8000;c.readTimeout=12000;c.setRequestProperty("User-Agent","JARVIS-Open-Search/1.0 (metadata only)");c.setRequestProperty("Accept","application/json, application/rss+xml, application/xml");val code=c.responseCode;if(code !in 200..299){if(code==429||code==503){val retry=c.getHeaderField("Retry-After")?.toLongOrNull()?.times(1000L);if(retry!=null&&retry>15_000L)retryDelayMs=16_000L else if(retry!=null)retryDelayMs=retry};throw SearchHttpException(code)};val bytes=c.inputStream.use{input->val out=ByteArrayOutputStream();val buffer=ByteArray(8192);while(true){val n=input.read(buffer);if(n<0)break;if(out.size()+n>max)throw IOException("Response too large");out.write(buffer,0,n)};out.toByteArray()};Thread.sleep(250L);return bytes}catch(e:Exception){last=e;val transient=when(e){is SearchHttpException->e.status==429||e.status==503;is IOException->true;else->false};if(!transient||attempt>=1||retryDelayMs>15_000L)throw e;attempt++;Thread.sleep(retryDelayMs)}finally{c?.disconnect()}}
        throw last?:IOException("Search unavailable")
    }
}
