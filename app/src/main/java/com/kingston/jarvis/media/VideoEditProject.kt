package com.kingston.jarvis.media

import android.net.Uri

data class VideoSegment(
    val uri:Uri,
    val startMs:Long=0L,
    val endMs:Long?=null,
    val speed:Float=1f,
    val speedRamp:Boolean=false,
    val productName:String="",
    val priceBadge:String="",
    val suppliedDetails:String=""
)

data class VideoEditProject(
    val segments:List<VideoSegment> = emptyList(),
    val sfxUris:List<Uri> = emptyList(),
    val aspectRatio:String = "9:16",
    val speed:Float = 1f,
    val speedRamp:Boolean = false,
    val saturation:Float = 0f,
    val lightness:Float = 0f,
    val hue:Float = 0f,
    val title:String = "",
    val caption:String = "",
    val meeshoMode:Boolean = true,
    val muteSourceAudio:Boolean = true
)

data class MeeshoProduct(val name:String,val price:String,val suppliedDetails:String="")

object MeeshoReelPromptBuilder {
    private fun safeCategoryText(value:String)=Regex("(?i)\\bTEES?\\b").replace(value,"T-SHIRTS")
    const val REQUIRED_CAPTION = "Comment \"LINK\" to get products in DM! @meeshoapp"

    fun build(products:List<MeeshoProduct>):String {
        require(products.isNotEmpty()&&products.all{it.name.isNotBlank()&&it.price.isNotBlank()}) { "Add a supplied product name and price for every scene." }
        return buildString {
            appendLine("VIDEO CONFIGURATION")
            appendLine("Format: vertical 9:16 · 1080×1920 · 30 fps")
            appendLine("Audience: Tamil Nadu · natural Thunglish wording for on-screen dialogue; text only, not spoken")
            appendLine("Audio: NO music and NO voiceover. Use original sound effects (SFX) only.")
            appendLine("Editing: fast clean cuts, product close-ups, clear individual price badge for every product.")
            appendLine("Accuracy: use only product names, prices and details supplied below. Do not invent fabric, quality, discount, delivery, ratings or benefits.")
            appendLine("Use the category label T-SHIRTS consistently; do not use alternate category wording.")
            products.forEachIndexed { index,product ->
                appendLine()
                appendLine("SCENE ${index+1}")
                appendLine("Product: ${safeCategoryText(product.name)}")
                appendLine("Category: T-SHIRTS")
                appendLine("Price badge: ${product.price}")
                if(product.suppliedDetails.isNotBlank())appendLine("Supplied details only: ${safeCategoryText(product.suppliedDetails)}")
                appendLine("Visual: show the actual supplied product clearly; use a close-up and one full-product view.")
                appendLine("On-screen Thunglish dialogue (silent text, not spoken): \"Indha product details paarunga. Price: ${product.price}.\"")
                appendLine("SFX: subtle original whoosh/click only; no music or voice.")
            }
            appendLine()
            appendLine("CAPTION")
            appendLine(REQUIRED_CAPTION)
            appendLine("Do not add unsupported product claims. The user will manually tap Instagram Share.")
        }
    }
}
