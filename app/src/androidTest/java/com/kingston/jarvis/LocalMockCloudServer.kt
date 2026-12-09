package com.kingston.jarvis

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Test-only loopback backend. All state lives in this instrumentation process; it has no D1/Worker client. */
internal object LocalMockCloudServer {
    private val executor = Executors.newCachedThreadPool()
    private val nextId = AtomicInteger(1)
    private val consumedInvites = ConcurrentHashMap.newKeySet<String>()
    private val users = ConcurrentHashMap<String, String>()
    private val memories = ConcurrentHashMap<String, MutableMap<Int, String>>()
    private val knowledge = ConcurrentHashMap<String, JSONObject>()
    val forcedImage503Requests = AtomicInteger(0)
    val forcedImage503AttachmentRequests = AtomicInteger(0)
    val permanentImage503Requests = AtomicInteger(0)
    val permanentImage503AttachmentRequests = AtomicInteger(0)
    @Volatile private var server: ServerSocket? = null
    @Volatile private var lastRegisterStatus: Int = 0
    @Volatile private var lastLoginStatus: Int = 0
    fun authResponseStatus(kind: String): Int = if (kind == "register") lastRegisterStatus else lastLoginStatus

    @Synchronized fun start(): String {
        server?.let { if (!it.isClosed) return "http://127.0.0.1:${it.localPort}" }
        val socket = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        server = socket
        executor.execute {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (_: Exception) { if (socket.isClosed) break else continue }
                executor.execute { handle(client) }
            }
        }
        return "http://127.0.0.1:${socket.localPort}"
    }

    private fun handle(client: Socket) {
        client.use { s ->
            s.soTimeout = 15000
            val input = BufferedInputStream(s.getInputStream())
            val output = BufferedOutputStream(s.getOutputStream())
            fun line(): String {
                val b = StringBuilder()
                while (true) {
                    val c = input.read(); if (c < 0 || c == 10) break
                    if (c != 13) b.append(c.toChar())
                }
                return b.toString()
            }
            val requestLine = line()
            if (requestLine.isBlank()) return
            val parts = requestLine.split(' ')
            val method = parts.getOrElse(0) { "GET" }
            val path = parts.getOrElse(1) { "/" }.substringBefore('?')
            var length = 0
            var authorization = ""
            while (true) {
                val h = line(); if (h.isEmpty()) break
                if (h.startsWith("Content-Length:", true)) length = h.substringAfter(':').trim().toIntOrNull() ?: 0
                if (h.startsWith("Authorization:", true)) authorization = h.substringAfter(':').trim()
            }
            val bodyBytes = ByteArray(length)
            var offset = 0
            while (offset < length) {
                val n = input.read(bodyBytes, offset, length - offset); if (n < 0) break; offset += n
            }
            val body = JSONObject(String(bodyBytes, 0, offset, StandardCharsets.UTF_8).ifBlank { "{}" })
            val authorized = users.isNotEmpty() && authorization == "Bearer jarvis-local-ci-token"
            fun json(status: Int, value: JSONObject) {
                if (method == "POST" && path == "/v1/auth/register") lastRegisterStatus = status
                if (method == "POST" && path == "/v1/auth/login") lastLoginStatus = status
                android.util.Log.i("JarvisLocalMock", "request=$method path=$path status=$status")
                val bytes = value.toString().toByteArray(StandardCharsets.UTF_8)
                val reason = if (status == 200) "OK" else "Unauthorized"
                output.write("HTTP/1.1 $status $reason\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                output.write(bytes); output.flush()
            }
            if (method == "GET" && path == "/health") return json(200, JSONObject().put("status", "ok").put("model", "Local in-memory CI mock"))
            if (method == "POST" && path == "/v1/auth/register") {
                val email = body.optString("email")
                val password = body.optString("password")
                val invite = body.optString("invite_code")
                if (email.isBlank() || password.length < 16 || !(invite == "local-mock-one-use-invite" || invite.startsWith("local-mock-one-use-invite-")) || !consumedInvites.add(invite)) return json(403, JSONObject().put("error", "Invalid or already-used local test invite"))
                users[email] = password
                memories[email] = ConcurrentHashMap()
                return json(200, JSONObject().put("access_token", "jarvis-local-ci-token").put("role", "user").put("user_id", "local-${nextId.getAndIncrement()}"))
            }
            if (method == "POST" && path == "/v1/auth/login") {
                val email = body.optString("email")
                val password = body.optString("password")
                if (email.isBlank() || users[email] != password) return json(401, JSONObject().put("error", "Invalid local mock email or password"))
                return json(200, JSONObject().put("access_token", "jarvis-local-ci-token").put("role", "user").put("user_id", "local-login"))
            }
            if (path == "/v1/profile" && method == "GET") return json(if (authorized) 200 else 401, JSONObject().put("role", "user").put("name", "JARVIS Local CI"))
            if (path == "/v1/memory" && method == "GET") {
                val rows = JSONArray(); memories.values.firstOrNull()?.forEach { (id, content) -> rows.put(JSONObject().put("id", id).put("content", content)) }
                return json(if (authorized) 200 else 401, JSONObject().put("items", rows))
            }
            if (path == "/v1/memory" && method == "POST") {
                val id = nextId.getAndIncrement(); memories.values.firstOrNull()?.set(id, body.optString("content"))
                return json(if (authorized) 200 else 401, JSONObject().put("id", id).put("saved", true))
            }
            if (path.startsWith("/v1/memory/") && method == "PUT") {
                val id = path.substringAfterLast('/').toIntOrNull() ?: 0
                memories.values.firstOrNull()?.set(id, body.optString("content"))
                return json(if (authorized) 200 else 401, JSONObject().put("updated", true))
            }
            if (path.startsWith("/v1/memory/") && method == "DELETE") {
                val id = path.substringAfterLast('/').toIntOrNull() ?: 0
                memories.values.firstOrNull()?.remove(id)
                return json(if (authorized) 200 else 401, JSONObject().put("deleted", true))
            }
            val androidDoc = JSONObject().put("id", 7001).put("source", "official_docs").put("title", "Android Developers")
                .put("description", "Official Android developer documentation.").put("url", "https://developer.android.com/").put("license", "Android Open Source Project")
            if (path == "/v1/knowledge/search" && method == "POST") return json(if (authorized) 200 else 401, JSONObject().put("items", JSONArray().put(androidDoc)))
            if (path == "/v1/knowledge/save" && method == "POST") {
                knowledge[body.optString("url")] = body.put("id", 7001)
                return json(if (authorized) 200 else 401, JSONObject().put("saved", true).put("id", 7001))
            }
            if (path == "/v1/knowledge" && method == "GET") return json(if (authorized) 200 else 401, JSONObject().put("items", JSONArray(knowledge.values.toList())))
            if (path == "/v1/brain/ask" && method == "POST" && body.optString("prompt") == "CI_FORCE_503_IMAGE_PERMANENT") {
                permanentImage503Requests.incrementAndGet()
                if (body.optJSONArray("attachments")?.length()?.let { it > 0 } == true) permanentImage503AttachmentRequests.incrementAndGet()
                return json(503, JSONObject().put("error", "permanent image service outage"))
            }
            if (path == "/v1/brain/ask" && method == "POST" && body.optString("prompt") == "CI_FORCE_503_IMAGE_RETRY") {
                val attempt = forcedImage503Requests.incrementAndGet()
                if (body.optJSONArray("attachments")?.length()?.let { it > 0 } == true) forcedImage503AttachmentRequests.incrementAndGet()
                if (attempt == 1) return json(503, JSONObject().put("error", "temporarily unavailable"))
                return json(if (authorized) 200 else 401, JSONObject().put("status", "ok")
                    .put("answer", "Image attachment retry succeeded after one forced 503")
                    .put("route", JSONObject().put("model", "Local in-memory CI mock")).put("sources", JSONArray()))
            }
            if (path == "/v1/brain/ask" && method == "POST") {
                val sources = JSONArray()
                knowledge.values.forEach { sources.put(JSONObject().put("title", it.optString("title")).put("source", it.optString("source")).put("license", it.optString("license")).put("url", it.optString("url"))) }
                return json(if (authorized) 200 else 401, JSONObject().put("status", "ok").put("answer", "Received. The local JARVIS CI mock completed this request.").put("route", JSONObject().put("model", "Local in-memory CI mock")).put("sources", sources))
            }
            if (path == "/v1/brain/ask/stream" && method == "POST" && authorized) {
                output.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n".toByteArray())
                output.flush(); Thread.sleep(30)
                output.write("event: delta\ndata: {\"text\":\"வணக்கம். \"}\n\n".toByteArray(StandardCharsets.UTF_8)); output.flush()
                output.write("event: delta\ndata: {\"text\":\"CI stream ready.\"}\n\n".toByteArray(StandardCharsets.UTF_8)); output.flush()
                output.write("event: done\ndata: {\"answer\":\"வணக்கம். CI stream ready.\",\"model\":\"Local in-memory CI mock SSE\",\"worker_model_time_ms\":1}\n\n".toByteArray(StandardCharsets.UTF_8)); output.flush()
                return
            }
            json(if (authorized) 404 else 401, JSONObject().put("error", "Local mock route not found"))
        }
    }
}
