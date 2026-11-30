package com.kingston.jarvis.brain

import java.net.InetAddress
import java.net.URI

/** Rejects obvious local/private URL targets before a pasted link is sent to the cloud reader. */
object LinkSafetyPolicy {
    private val linkPattern = Regex("(?:https?|file|content|ftp)://[^\\s<>\\\"']+", RegexOption.IGNORE_CASE)
    private val localSuffixes = listOf(".localhost", ".local", ".internal", ".lan", ".home", ".test", ".invalid", ".onion", ".corp", ".private")

    fun unsafeUrlIn(text: String): String? = linkPattern.findAll(text)
        .map { it.value.trimEnd('.', ',', ';', '!', '?', ')', ']', '}') }
        .firstOrNull { isUnsafe(it) }

    fun isUnsafe(raw: String): Boolean {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return true
        val scheme = uri.scheme?.lowercase() ?: return true
        if (scheme != "http" && scheme != "https") return true
        if (uri.userInfo != null) return true
        val expectedPort = if (scheme == "http") 80 else 443
        if (uri.port != -1 && uri.port != expectedPort) return true
        val host = uri.host?.lowercase()?.trim('[', ']')?.trimEnd('.') ?: return true
        if (host.isBlank() || host == "localhost" || localSuffixes.any(host::endsWith)) return true
        if (host.none { it == '.' || it == ':' }) return true
        if (host.contains(':')) return isPrivateIpv6(host)
        val numericHost = host.all { it.isDigit() || it == '.' }
        if (numericHost) return isPrivateIpv4(host)
        return false
    }

    private fun isPrivateIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return true
        val octets = parts.map { it.toIntOrNull() ?: return true }
        if (octets.any { it !in 0..255 }) return true
        val (a, b, c, _) = octets
        return a == 0 || a == 10 || a == 127 || a >= 224 ||
            (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && (b == 168 || b == 0 || (b == 2 && c == 0))) ||
            (a == 100 && b in 64..127) ||
            (a == 198 && (b in 18..19 || (b == 51 && c == 100))) ||
            (a == 203 && b == 0 && c == 113)
    }

    private fun isPrivateIpv6(host: String): Boolean {
        val bytes = runCatching { InetAddress.getByName(host).address }.getOrNull() ?: return true
        if (bytes.size != 16) return isPrivateIpv4(host)
        val first = bytes[0].toInt() and 0xff
        val second = bytes[1].toInt() and 0xff
        val unspecifiedOrLoopback = bytes.dropLast(1).all { it.toInt() == 0 } && (bytes.last().toInt() == 0 || bytes.last().toInt() == 1)
        if (unspecifiedOrLoopback || (first and 0xfe) == 0xfc || (first == 0xfe && (second and 0xc0) == 0x80) || first == 0xff) return true
        val mapped = bytes.take(10).all { it.toInt() == 0 } && (bytes[10].toInt() and 0xff) == 0xff && (bytes[11].toInt() and 0xff) == 0xff
        if (mapped) return isPrivateIpv4(bytes.drop(12).joinToString(".") { (it.toInt() and 0xff).toString() })
        val prefix = host.lowercase()
        return prefix.startsWith("2001:db8:") || prefix.startsWith("2001:10:")
    }
}
