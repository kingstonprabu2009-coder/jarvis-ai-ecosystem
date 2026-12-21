package com.kingston.jarvis.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AES-256-GCM encrypted provider-key vault backed by Android Keystore. Never logs or exports key values. */
class SecureApiKeyStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("jarvis_secure_api_keys_v1", Context.MODE_PRIVATE)
    private val keyStoreType = "AndroidKeyStore"
    private fun providerId(provider:String)=provider.lowercase().replace(Regex("[^a-z0-9_-]"),"").take(32).ifBlank{"custom"}
    private fun prefKey(provider:String)="key_${providerId(provider)}"
    private fun alias(provider:String)="jarvis_api_${providerId(provider)}"

    @Synchronized private fun getOrCreateKey(provider:String):SecretKey {
        val store=KeyStore.getInstance(keyStoreType).apply{load(null)}
        val keyAlias=alias(provider)
        val existing=store.getKey(keyAlias,null) as? SecretKey
        if(existing!=null)return existing
        val generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,keyStoreType)
        generator.init(KeyGenParameterSpec.Builder(keyAlias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build())
        return generator.generateKey()
    }

    @Synchronized fun put(provider:String,secret:String) {
        require(secret.isNotBlank() && secret.length<=4096) { "API key length is invalid" }
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,getOrCreateKey(provider))
        val encrypted=cipher.doFinal(secret.toByteArray(Charsets.UTF_8))
        val record=JSONObject()
            .put("version",1)
            .put("iv",Base64.encodeToString(cipher.iv,Base64.NO_WRAP))
            .put("ciphertext",Base64.encodeToString(encrypted,Base64.NO_WRAP))
        check(prefs.edit().putString(prefKey(provider),record.toString()).commit()) { "Encrypted key could not be persisted." }
    }

    @Synchronized fun get(provider:String):String? {
        return try {
            val raw=prefs.getString(prefKey(provider),null)?:return null
            val record=JSONObject(raw)
            val iv=Base64.decode(record.getString("iv"),Base64.NO_WRAP)
            val encrypted=Base64.decode(record.getString("ciphertext"),Base64.NO_WRAP)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,getOrCreateKey(provider),GCMParameterSpec(128,iv))
            String(cipher.doFinal(encrypted),Charsets.UTF_8)
        } catch(_:Exception){null}
    }

    fun isConfigured(provider:String)=prefs.contains(prefKey(provider))

    @Synchronized fun delete(provider:String) {
        prefs.edit().remove(prefKey(provider)).commit()
        runCatching { KeyStore.getInstance(keyStoreType).apply{load(null)}.deleteEntry(alias(provider)) }
    }
}
