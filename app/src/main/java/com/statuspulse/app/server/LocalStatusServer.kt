package com.statuspulse.app.server

import com.statuspulse.app.data.StatusRepository
import com.statuspulse.app.model.TaskState
import com.statuspulse.app.model.TaskStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets

class LocalStatusServer(
    private val port: Int,
    private val onTaskUpdated: (TaskStatus) -> Unit,
    private val onTaskDismissed: (String) -> Unit,
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    fun start(scope: CoroutineScope) {
        stop()
        acceptJob = scope.launch(Dispatchers.IO) {
            try {
                val socket = ServerSocket(port, 32, InetAddress.getByName("127.0.0.1"))
                serverSocket = socket
                StatusRepository.setServerRunning(true, null)

                while (isActive && !socket.isClosed) {
                    val client = socket.accept()
                    launch(Dispatchers.IO) { handleClient(client) }
                }
            } catch (e: Exception) {
                if (isActive) {
                    StatusRepository.setServerRunning(false, e.message ?: "Failed to bind port $port")
                }
            }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        StatusRepository.setServerRunning(false, null)
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            sock.soTimeout = 5000
            val input = BufferedInputStream(sock.getInputStream())
            val rawHeader = readHeaders(input) ?: return
            val lines = rawHeader.split("\r\n")
            val requestLine = lines.firstOrNull()?.split(" ") ?: return
            if (requestLine.size < 2) return

            val method = requestLine[0].uppercase()
            val path = requestLine[1].substringBefore("?")
            val contentLength = lines
                .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                ?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0

            val bodyBytes = if (contentLength > 0) {
                val buf = ByteArray(contentLength.coerceAtMost(256 * 1024))
                var read = 0
                while (read < buf.size) {
                    val n = input.read(buf, read, buf.size - read)
                    if (n <= 0) break
                    read += n
                }
                buf.copyOf(read)
            } else {
                ByteArray(0)
            }
            val body = bodyBytes.toString(StandardCharsets.UTF_8)

            val (code, responseJson) = route(method, path, body)
            val responseBytes = responseJson.toByteArray(StandardCharsets.UTF_8)
            val statusText = when (code) {
                200 -> "OK"
                400 -> "Bad Request"
                404 -> "Not Found"
                else -> "Internal Server Error"
            }
            val headers = buildString {
                append("HTTP/1.1 $code $statusText\r\n")
                append("Content-Type: application/json; charset=utf-8\r\n")
                append("Content-Length: ${responseBytes.size}\r\n")
                append("Connection: close\r\n\r\n")
            }
            sock.getOutputStream().apply {
                write(headers.toByteArray(StandardCharsets.UTF_8))
                write(responseBytes)
                flush()
            }
        }
    }

    private fun route(method: String, path: String, body: String): Pair<Int, String> {
        return when {
            method == "GET" && path == "/health" -> {
                val obj = JSONObject().apply {
                    put("ok", true)
                    put("port", port)
                    put("active", StatusRepository.activeTasks.value.size)
                }
                200 to obj.toString()
            }

            method == "GET" && path == "/tasks" -> {
                val arr = JSONArray()
                StatusRepository.activeTasks.value.forEach { t ->
                    arr.put(
                        JSONObject().apply {
                            put("id", t.id)
                            put("title", t.title)
                            put("status", t.state.name.lowercase())
                            put("step", t.step)
                            if (t.progress != null) put("progress", t.progress)
                        }
                    )
                }
                200 to arr.toString()
            }

            method == "POST" && path == "/event" -> {
                runCatching {
                    val json = JSONObject(body)
                    val title = json.optString("title", "Background Task")
                    val id = json.optString("id").ifBlank {
                        title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "default" }
                    }
                    val state = TaskState.fromString(json.optString("status", "running"))
                    val step = json.optString("step", "")
                    val progress = if (json.has("progress") && !json.isNull("progress")) {
                        json.optInt("progress")
                    } else {
                        null
                    }
                    val updated = StatusRepository.upsertEvent(id, title, state, step, progress)
                    onTaskUpdated(updated)
                    200 to JSONObject().put("ok", true).put("id", updated.id).toString()
                }.getOrElse { e ->
                    400 to JSONObject().put("ok", false).put("error", e.message ?: "Invalid JSON").toString()
                }
            }

            (method == "DELETE" && path.startsWith("/tasks/")) -> {
                val id = path.removePrefix("/tasks/").trim()
                if (id.isEmpty()) {
                    400 to """{"ok":false,"error":"Missing task id"}"""
                } else {
                    StatusRepository.dismissActiveTask(id)
                    onTaskDismissed(id)
                    200 to JSONObject().put("ok", true).put("dismissed", id).toString()
                }
            }

            else -> 404 to """{"ok":false,"error":"Not found"}"""
        }
    }

    private fun readHeaders(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var state = 0
        while (out.size() < 16384) {
            val b = input.read()
            if (b == -1) break
            out.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> return out.toString(StandardCharsets.UTF_8.name())
                else -> 0
            }
        }
        return if (out.size() > 0) out.toString(StandardCharsets.UTF_8.name()) else null
    }
}
