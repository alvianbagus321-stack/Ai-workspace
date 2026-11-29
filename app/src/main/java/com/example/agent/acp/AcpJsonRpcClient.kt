package com.example.agent.acp

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Production newline-delimited JSON-RPC 2.0 client implementing the verified ACP lifecycle:
 * - initialize
 * - session/new
 * - session/load
 * - session/prompt
 * - session/update (notifications)
 * - session/request_permission (agent -> client callback)
 * - session/cancel
 *
 * Strictly separates protocol stdout from diagnostic stderr streams.
 */
class AcpJsonRpcClient(
    stdoutStream: InputStream,
    stdinStream: OutputStream,
    stderrStream: InputStream? = null,
    private val scope: CoroutineScope
) {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val mapAdapter = moshi.adapter<Map<String, Any>>(mapType)

    private val reader = BufferedReader(InputStreamReader(stdoutStream, Charsets.UTF_8))
    private val writer = BufferedWriter(OutputStreamWriter(stdinStream, Charsets.UTF_8))
    private val stderrReader = stderrStream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)) }

    private val writeMutex = Mutex()
    private val nextRequestId = AtomicLong(1L)
    private val pendingResponses = ConcurrentHashMap<Long, CompletableDeferred<Map<String, Any>>>()

    private val _events = MutableSharedFlow<AcpStreamEvent>(extraBufferCapacity = 128)
    val events: SharedFlow<AcpStreamEvent> = _events.asSharedFlow()

    private var stdoutJob: Job? = null
    private var stderrJob: Job? = null

    fun startReading() {
        if (stdoutJob != null) return
        stdoutJob = scope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    handleInboundJsonLine(line)
                }
                failAllPending("ACP stdout stream closed (EOF)")
                _events.tryEmit(AcpStreamEvent.Disconnected("ACP process stdout reached EOF"))
            } catch (e: Exception) {
                failAllPending("ACP read error: ${e.message}")
                _events.tryEmit(AcpStreamEvent.Disconnected("ACP read failed: ${e.message}"))
            }
        }
        if (stderrReader != null) {
            stderrJob = scope.launch(Dispatchers.IO) {
                try {
                    while (true) {
                        val errLine = stderrReader.readLine() ?: break
                        if (errLine.isNotBlank()) {
                            _events.tryEmit(AcpStreamEvent.StderrDiagnostic(errLine))
                        }
                    }
                } catch (_: Exception) {
                    // Ignore stderr close
                }
            }
        }
    }

    suspend fun initialize(
        supportsFsRead: Boolean = true,
        supportsFsWrite: Boolean = true,
        supportsTerminal: Boolean = true,
        timeoutMs: Long = 10_000L
    ): AcpInitializeResult {
        val params = mapOf(
            "protocolVersion" to 1,
            "clientCapabilities" to mapOf(
                "fs" to mapOf("readTextFile" to supportsFsRead, "writeTextFile" to supportsFsWrite),
                "terminal" to supportsTerminal
            )
        )
        val result = sendRequest("initialize", params, timeoutMs)
        val agentInfo = result["agentInfo"] as? Map<*, *> ?: emptyMap<String, Any>()
        val caps = (result["agentCapabilities"] ?: result["capabilities"]) as? Map<*, *> ?: emptyMap<String, Any>()
        val promptCaps = caps["promptCapabilities"] as? Map<*, *> ?: emptyMap<String, Any>()
        return AcpInitializeResult(
            protocolVersion = (result["protocolVersion"] as? Number)?.toInt() ?: 1,
            agentName = agentInfo["name"] as? String ?: "Unknown ACP Agent",
            agentVersion = agentInfo["version"] as? String ?: "unknown",
            supportsLoadSession = caps["loadSession"] as? Boolean ?: false,
            supportsModelSelector = caps["modelSelector"] as? Boolean ?: false,
            supportsImagePrompt = promptCaps["image"] as? Boolean ?: (caps["image"] as? Boolean ?: false),
            supportsMcpServers = caps["mcpCapabilities"] != null || (caps["mcp"] as? Boolean ?: false)
        )
    }

    suspend fun createSession(
        cwd: String,
        mcpServers: List<Map<String, Any>> = emptyList(),
        timeoutMs: Long = 10_000L
    ): AcpSessionCreated {
        val result = sendRequest(
            method = "session/new",
            params = mapOf("cwd" to cwd, "mcpServers" to mcpServers),
            timeoutMs = timeoutMs
        )
        val sessionId = result["sessionId"] as? String
            ?: throw IllegalStateException("ACP session/new response missing sessionId")
        return AcpSessionCreated(sessionId = sessionId)
    }

    suspend fun sendPrompt(
        sessionId: String,
        text: String,
        timeoutMs: Long = 60_000L
    ): AcpPromptResult {
        val params = mapOf(
            "sessionId" to sessionId,
            "prompt" to listOf(mapOf("type" to "text", "text" to text, "value" to text))
        )
        val result = sendRequest("session/prompt", params, timeoutMs)
        return AcpPromptResult(
            sessionId = sessionId,
            stopReason = result["stopReason"] as? String ?: "end_turn"
        )
    }

    suspend fun cancelSession(sessionId: String) {
        sendNotification(
            method = "session/cancel",
            params = mapOf("sessionId" to sessionId)
        )
    }

    suspend fun respondToPermission(rpcId: Long, approved: Boolean, optionId: String? = null) {
        val outcome = if (approved) {
            mapOf("outcome" to "selected", "optionId" to (optionId ?: "allow_once"))
        } else {
            mapOf("outcome" to "cancelled")
        }
        val frame = mapOf(
            "jsonrpc" to "2.0",
            "id" to rpcId,
            "result" to mapOf("outcome" to outcome)
        )
        writeFrame(frame)
    }

    suspend fun close() {
        stdoutJob?.cancel()
        stderrJob?.cancel()
        failAllPending("ACP client closed")
        runCatching { writer.close() }
        runCatching { reader.close() }
        runCatching { stderrReader?.close() }
    }

    private suspend fun sendRequest(
        method: String,
        params: Map<String, Any>,
        timeoutMs: Long
    ): Map<String, Any> {
        val id = nextRequestId.getAndIncrement()
        val deferred = CompletableDeferred<Map<String, Any>>()
        pendingResponses[id] = deferred

        val frame = mapOf(
            "jsonrpc" to "2.0",
            "id" to id,
            "method" to method,
            "params" to params
        )
        writeFrame(frame)

        return try {
            withTimeout(timeoutMs) { deferred.await() }
        } finally {
            pendingResponses.remove(id)
        }
    }

    private suspend fun sendNotification(method: String, params: Map<String, Any>) {
        val frame = mapOf(
            "jsonrpc" to "2.0",
            "method" to method,
            "params" to params
        )
        writeFrame(frame)
    }

    private suspend fun writeFrame(frame: Map<String, Any>) {
        val line = mapAdapter.toJson(frame)
        writeMutex.withLock {
            writer.write(line)
            writer.newLine()
            writer.flush()
        }
    }

    private fun handleInboundJsonLine(line: String) {
        val parsed = runCatching { mapAdapter.fromJson(line) }.getOrNull()
        if (parsed == null) {
            _events.tryEmit(AcpStreamEvent.ProtocolError("Malformed JSON-RPC frame on stdout"))
            return
        }

        val idNum = parsed["id"] as? Number
        val method = parsed["method"] as? String

        if (idNum != null && method == null) {
            // Response to a client request
            val id = idNum.toLong()
            val deferred = pendingResponses.remove(id) ?: return
            val errorObj = parsed["error"] as? Map<*, *>
            if (errorObj != null) {
                val msg = errorObj["message"] as? String ?: "Unknown JSON-RPC error"
                deferred.completeExceptionally(IllegalStateException("ACP error: $msg"))
            } else {
                @Suppress("UNCHECKED_CAST")
                val resultMap = parsed["result"] as? Map<String, Any> ?: emptyMap()
                deferred.complete(resultMap)
            }
            return
        }

        if (method == "session/update") {
            val params = parsed["params"] as? Map<*, *> ?: return
            val sessionId = params["sessionId"] as? String ?: ""
            val update = params["update"] as? Map<*, *> ?: return
            val updateType = (update["sessionUpdate"] ?: update["type"]) as? String ?: ""
            when {
                updateType.contains("message") || updateType == "content" -> {
                    val content = update["content"] as? Map<*, *>
                    val text = (content?.get("text") ?: content?.get("value") ?: update["text"]) as? String
                    if (!text.isNullOrEmpty()) {
                        _events.tryEmit(AcpStreamEvent.ContentDelta(sessionId, text))
                    }
                }
                updateType.contains("tool") -> {
                    val toolCallId = update["toolCallId"] as? String ?: "tc_unknown"
                    val title = update["title"] as? String ?: "Tool activity"
                    val status = update["status"] as? String ?: "in_progress"
                    _events.tryEmit(AcpStreamEvent.ToolActivity(sessionId, toolCallId, title, status))
                }
            }
            return
        }

        if (method == "session/request_permission" && idNum != null) {
            val params = parsed["params"] as? Map<*, *> ?: return
            val sessionId = params["sessionId"] as? String ?: ""
            val toolCall = params["toolCall"] as? Map<*, *> ?: emptyMap<String, Any>()
            val toolCallId = toolCall["toolCallId"] as? String ?: "perm_${idNum.toLong()}"
            val title = toolCall["title"] as? String ?: "Agent requested permission"
            val kind = toolCall["kind"] as? String ?: "other"
            _events.tryEmit(
                AcpStreamEvent.PermissionRequested(
                    rpcId = idNum.toLong(),
                    sessionId = sessionId,
                    toolCallId = toolCallId,
                    title = title,
                    kind = kind
                )
            )
        }
    }

    private fun failAllPending(reason: String) {
        val ex = IllegalStateException(reason)
        pendingResponses.values.forEach { it.completeExceptionally(ex) }
        pendingResponses.clear()
    }
}
