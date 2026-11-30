package com.kingston.jarvis.brain

data class ChatAttachmentPayload(
    val name:String,
    val mimeType:String,
    val imageDataUris:List<String> = emptyList(),
    val textContent:String? = null
)
