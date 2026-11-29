package com.example

import com.example.agent.acp.AcpJsonRpcClient
import com.example.agent.acp.AcpStreamEvent
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Protocol verification tests for AcpJsonRpcClient using an in-process mock ACP stdio server.
 * Note: This verifies ACP JSON-RPC framing & stdout/stderr separation — NOT real ARM64 Termux CLI binaries.
 */
class AcpProtocolTest {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val mapAdapter = moshi.adapter<Map<String, Any>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    @Test
    fun `acp initialize, session creation, streaming updates, permission callback, and stderr separation`() = runBlocking {
        // Pipe 1: Client stdin -> Server reads
        val serverIn = PipedInputStream()
        val clientOut = PipedOutputStream(serverIn)

        // Pipe 2: Server stdout -> Client reads
        val clientIn = PipedInputStream()
        val serverOut = PipedOutputStream(clientIn)

        // Pipe 3: Server stderr -> Client stderr diagnostics
        val clientErrIn = PipedInputStream()
        val serverErrOut = PipedOutputStream(clientErrIn)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val receivedEvents = CopyOnWriteArrayList<AcpStreamEvent>()

        val acpClient = AcpJsonRpcClient(
            stdoutStream = clientIn,
            stdinStream = clientOut,
            stderrStream = clientErrIn,
            scope = scope
        )

        val eventJob = scope.launch {
            acpClient.events.collect { event ->
                receivedEvents.add(event)
                if (event is AcpStreamEvent.PermissionRequested) {
                    acpClient.respondToPermission(event.rpcId, approved = true, optionId = "allow_once")
                }
            }
        }

        // Mock ACP JSON-RPC 2.0 server loop
        val serverJob = scope.launch(Dispatchers.IO) {
            val reader = BufferedReader(InputStreamReader(serverIn, Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(serverOut, Charsets.UTF_8))
            val errWriter = BufferedWriter(OutputStreamWriter(serverErrOut, Charsets.UTF_8))

            fun send(frame: Map<String, Any>) {
                writer.write(mapAdapter.toJson(frame))
                writer.newLine()
                writer.flush()
            }

            errWriter.write("mock-acp-server diagnostic boot on stderr")
            errWriter.newLine()
            errWriter.flush()

            while (true) {
                val line = reader.readLine() ?: break
                val msg = mapAdapter.fromJson(line) ?: continue
                val method = msg["method"] as? String
                val id = (msg["id"] as? Number)?.toLong()

                when (method) {
                    "initialize" -> send(
                        mapOf(
                            "jsonrpc" to "2.0",
                            "id" to (id ?: 1L),
                            "result" to mapOf(
                                "protocolVersion" to 1,
                                "agentInfo" to mapOf("name" to "mock-acp-agent", "version" to "0.1.0"),
                                "capabilities" to mapOf("loadSession" to true, "modelSelector" to false, "image" to true)
                            )
                        )
                    )

                    "session/new" -> send(
                        mapOf(
                            "jsonrpc" to "2.0",
                            "id" to (id ?: 2L),
                            "result" to mapOf("sessionId" to "sess_test_42")
                        )
                    )

                    "session/prompt" -> {
                        // Stream delta notification
                        send(
                            mapOf(
                                "jsonrpc" to "2.0",
                                "method" to "session/update",
                                "params" to mapOf(
                                    "sessionId" to "sess_test_42",
                                    "update" to mapOf(
                                        "type" to "content",
                                        "content" to mapOf("type" to "text", "value" to "Analyzing workspace...")
                                    )
                                )
                            )
                        )
                        // Request permission callback from client
                        send(
                            mapOf(
                                "jsonrpc" to "2.0",
                                "id" to 99L,
                                "method" to "session/request_permission",
                                "params" to mapOf(
                                    "sessionId" to "sess_test_42",
                                    "toolCall" to mapOf(
                                        "toolCallId" to "tc_perm_1",
                                        "title" to "Edit README.md",
                                        "kind" to "edit"
                                    )
                                )
                            )
                        )
                        // Wait for client's permission response line
                        val permRespLine = reader.readLine()
                        val permResp = permRespLine?.let { mapAdapter.fromJson(it) }
                        val permOk = (permResp?.get("id") as? Number)?.toLong() == 99L

                        send(
                            mapOf(
                                "jsonrpc" to "2.0",
                                "id" to (id ?: 3L),
                                "result" to mapOf("stopReason" to if (permOk) "end_turn" else "cancelled")
                            )
                        )
                    }
                }
            }
        }

        acpClient.startReading()

        val initResult = acpClient.initialize()
        assertEquals("mock-acp-agent", initResult.agentName)
        assertTrue(initResult.supportsLoadSession)
        assertTrue(initResult.supportsImagePrompt)

        val session = acpClient.createSession(cwd = "/tmp/workspace")
        assertEquals("sess_test_42", session.sessionId)

        val promptRes = acpClient.sendPrompt(session.sessionId, "Check project files")
        assertEquals("end_turn", promptRes.stopReason)

        assertTrue(receivedEvents.any { it is AcpStreamEvent.ContentDelta && it.text.contains("Analyzing") })
        assertTrue(receivedEvents.any { it is AcpStreamEvent.PermissionRequested && it.rpcId == 99L })
        assertTrue(receivedEvents.any { it is AcpStreamEvent.StderrDiagnostic && it.line.contains("stderr") })

        acpClient.close()
        eventJob.cancel()
        serverJob.cancel()
        scope.cancel()
    }
}
