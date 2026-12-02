package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.AgentMessageEntity
import com.example.core.database.CustomEndpointEntity
import com.example.core.database.NexaDatabase
import com.example.core.database.NexaRepository
import com.example.core.model.ApiProviderFormat
import com.example.core.model.DeviceAccessMode
import com.example.core.model.LinuxEnvironmentMode
import com.example.core.model.MessageType
import com.example.core.model.TaskStatus
import com.example.core.security.KeystoreSecretManager
import com.example.device.AndroidIntentController
import com.example.device.DevicePermissionPolicy
import com.example.device.DeviceToolBroker
import com.example.device.SkillRepositoryManager
import com.example.device.WorkspaceFileManager
import com.example.execution.api.ApiChatMessage
import com.example.execution.api.CustomApiEndpointClient
import com.example.execution.elevated.ElevatedBridgeManager
import com.example.execution.termux.TermuxBridgeClient
import com.example.execution.termux.TermuxEnvironmentDetector
import com.example.orchestration.NexaPlanParser
import com.example.orchestration.OrchestrationEngine
import com.example.orchestration.OrchestrationPromptBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomApiAndOrchestrationTest {

    private lateinit var context: Context
    private lateinit var db: NexaDatabase
    private lateinit var tempWorkspaces: File
    private lateinit var repository: NexaRepository
    private lateinit var secretManager: KeystoreSecretManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, NexaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempWorkspaces = File(context.cacheDir, "nexa_api_orch_${System.nanoTime()}").apply { mkdirs() }
        repository = NexaRepository(db, tempWorkspaces)
        secretManager = KeystoreSecretManager(context)
    }

    @After
    fun teardown() {
        db.close()
        tempWorkspaces.deleteRecursively()
    }

    private fun buildMockClient(
        handler: (url: String, headers: Map<String, String>, body: String) -> Pair<Int, String>
    ): CustomApiEndpointClient {
        val okHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val buf = Buffer()
                req.body?.writeTo(buf)
                val bodyStr = buf.readUtf8()
                val hdrMap = req.headers.names().associateWith { name -> req.header(name).orEmpty() }
                val (code, json) = handler(req.url.toString(), hdrMap, bodyStr)
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code in 200..299) "OK" else "Error")
                    .body(json.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        return CustomApiEndpointClient(okHttp)
    }

    @Test
    fun `custom api client supports OpenAI, Anthropic, and Gemini REST formats plus model discovery`() = runBlocking {
        val capturedCalls = mutableListOf<Triple<String, Map<String, String>, String>>()
        val client = buildMockClient { url, headers, body ->
            capturedCalls += Triple(url, headers, body)
            when {
                url.endsWith("/v1/chat/completions") -> 200 to """
                    {"model":"gpt-4o","choices":[{"message":{"content":"OpenAI OK"}}],"usage":{"total_tokens":42}}
                """.trimIndent()

                url.endsWith("/v1/models") -> 200 to """
                    {"data":[{"id":"gpt-4o"},{"id":"gpt-4.1-mini"}]}
                """.trimIndent()

                url.endsWith("/v1/messages") -> 200 to """
                    {"model":"claude-sonnet-4-5","content":[{"type":"text","text":"Claude OK"}],"usage":{"input_tokens":10,"output_tokens":12}}
                """.trimIndent()

                url.contains(":generateContent") -> 200 to """
                    {"modelVersion":"gemini-2.5-flash","candidates":[{"content":{"parts":[{"text":"Gemini OK"}]}}],"usageMetadata":{"totalTokenCount":25}}
                """.trimIndent()

                url.endsWith("/v1beta/models") -> 200 to """
                    {"models":[
                      {"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]},
                      {"name":"models/embedding-001","supportedGenerationMethods":["embedContent"]}
                    ]}
                """.trimIndent()

                else -> 404 to """{"error":{"message":"Not found: $url"}}"""
            }
        }

        val openAiEp = CustomEndpointEntity(
            id = "ep_openai",
            name = "OpenAI",
            providerFormat = ApiProviderFormat.OPENAI_COMPATIBLE.name,
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "gpt-4o",
            customHeadersJson = """{"X-Title":"NexaTest"}"""
        )
        val openAiRes = client.sendChatCompletion(
            endpoint = openAiEp,
            apiKey = "sk-test-openai-secret",
            systemPrompt = "Be concise",
            historyMessages = listOf(ApiChatMessage("assistant", "Previous turn")),
            userPrompt = "Ping"
        )
        assertTrue(openAiRes.isSuccess)
        assertEquals("OpenAI OK", openAiRes.getOrThrow().content)
        assertEquals("42 tok", openAiRes.getOrThrow().usageSummary)
        assertEquals("Bearer sk-test-openai-secret", capturedCalls[0].second["Authorization"])
        assertEquals("NexaTest", capturedCalls[0].second["X-Title"])

        val modelsRes = client.fetchModels(openAiEp, "sk-test-openai-secret")
        assertTrue(modelsRes.ok)
        assertEquals(listOf("gpt-4o", "gpt-4.1-mini"), modelsRes.discoveredModels)

        val anthropicEp = CustomEndpointEntity(
            id = "ep_claude",
            name = "Claude",
            providerFormat = ApiProviderFormat.ANTHROPIC.name,
            baseUrl = "https://api.anthropic.com",
            defaultModel = "claude-sonnet-4-5"
        )
        val claudeRes = client.sendChatCompletion(
            endpoint = anthropicEp,
            apiKey = "sk-ant-key",
            systemPrompt = "Sys prompt",
            historyMessages = listOf(ApiChatMessage("assistant", "Older assistant msg")),
            userPrompt = "Hello Claude"
        )
        assertTrue(claudeRes.isSuccess)
        assertEquals("Claude OK", claudeRes.getOrThrow().content)
        val claudeHeaders = capturedCalls[2].second
        assertEquals("sk-ant-key", claudeHeaders["x-api-key"])
        assertEquals("2023-06-01", claudeHeaders["anthropic-version"])

        val geminiEp = CustomEndpointEntity(
            id = "ep_gemini",
            name = "Gemini REST",
            providerFormat = ApiProviderFormat.GEMINI.name,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            defaultModel = "gemini-2.5-flash"
        )
        val geminiRes = client.sendChatCompletion(
            endpoint = geminiEp,
            apiKey = "AIza-fake-key",
            systemPrompt = "Sys",
            historyMessages = emptyList(),
            userPrompt = "Ping Gemini"
        )
        assertTrue(geminiRes.isSuccess)
        assertEquals("Gemini OK", geminiRes.getOrThrow().content)
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent", capturedCalls[3].first)
        assertEquals("AIza-fake-key", capturedCalls[3].second["x-goog-api-key"])

        val geminiModels = client.fetchModels(geminiEp, "AIza-fake-key")
        assertTrue(geminiModels.ok)
        assertEquals(listOf("gemini-2.5-flash"), geminiModels.discoveredModels)

        // Unsafe remote cleartext HTTP rejected before network call
        val unsafeRes = client.sendChatCompletion(
            endpoint = openAiEp.copy(baseUrl = "http://evil.example.com/v1"),
            apiKey = "sk-abc",
            systemPrompt = "",
            historyMessages = emptyList(),
            userPrompt = "hi"
        )
        assertTrue(unsafeRes.isFailure)
    }

    @Test
    fun `keystore secret manager stores, previews, and deletes endpoint api keys`() {
        val keyName = secretManager.endpointSecretKey("ep_custom_1")
        assertFalse(secretManager.hasSecret(keyName))

        secretManager.saveSecret(keyName, "sk-1234567890abcdef")
        assertTrue(secretManager.hasSecret(keyName))
        assertEquals("sk-1234567890abcdef", secretManager.getSecret(keyName))
        val preview = secretManager.redactPreview(secretManager.getSecret(keyName).orEmpty())
        assertTrue(preview.startsWith("sk-1"))
        assertTrue(preview.endsWith("cdef"))

        secretManager.deleteSecret(keyName)
        assertFalse(secretManager.hasSecret(keyName))
        assertNull(secretManager.getSecret(keyName))
    }

    @Test
    fun `nexa plan parser parses DAG delegations, breaks cycles, and ignores casual replies`() = runBlocking {
        repository.ensureDefaultsSeeded()
        val agents = repository.getAgentsByTeam("team_android_dev")
        val coord = agents.first { it.id == "agent_coord_1" }

        // Casual direct response returns null plan
        assertNull(NexaPlanParser.parseCoordinatorResponse("Halo! Saya siap membantu proyek Android kamu.", agents, coord))

        val rawPlan = """
            Saya akan membagi pekerjaan menjadi dua tahap:
            ```nexa-plan
            {
              "summary": "Implement and audit calculator logic",
              "delegations": [
                {
                  "id": "step_1",
                  "agentId": "agent_dev_1",
                  "title": "Build Calculator",
                  "instruction": "Write Calculator.kt",
                  "toolId": "runtime.invoke_ai_agent",
                  "arguments": {},
                  "dependsOn": [],
                  "priority": "HIGH"
                },
                {
                  "id": "step_2",
                  "agentId": "agent_rev_1",
                  "title": "Audit Calculator",
                  "instruction": "Review Calculator.kt",
                  "toolId": "nonexistent.fake_tool",
                  "arguments": {},
                  "dependsOn": ["step_1", "step_2"],
                  "priority": "NORMAL"
                }
              ],
              "finalSynthesis": true
            }
            ```
        """.trimIndent()

        val parsed = NexaPlanParser.parseCoordinatorResponse(rawPlan, agents, coord)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.delegations.size)
        // Unknown tool falls back cleanly to runtime.invoke_ai_agent
        assertEquals("runtime.invoke_ai_agent", parsed.delegations[1].toolId)

        val ws = repository.createWorkspace("Calc", "Clean Kotlin", "team_android_dev")
        val (tasks, specs) = NexaPlanParser.materializeTasks(
            workspace = ws,
            teamId = "team_android_dev",
            plan = parsed,
            agentsById = agents.associateBy { it.id },
            fallbackCoordinator = coord,
            sharedKnowledge = "Workspace Context"
        )
        assertEquals(2, tasks.size)
        assertEquals("agent_dev_1", tasks[0].assignedAgentId)
        assertEquals("", tasks[0].dependencyIdsCsv)
        // Self-cycle removed; valid dependency on tasks[0].id kept
        assertEquals(tasks[0].id, tasks[1].dependencyIdsCsv)
        assertNotNull(specs[tasks[0].id])
        assertTrue(specs[tasks[1].id]!!.systemPrompt.contains("Aegis Reviewer"))

        // History builder drops trailing duplicate user goal
        val msgs = listOf(
            AgentMessageEntity(
                id = "m1", workspaceId = ws.id, sessionId = "s1",
                senderAgentId = "user", senderLabel = "You", senderRole = "USER",
                messageType = MessageType.USER_GOAL.name, content = "Hi"
            ),
            AgentMessageEntity(
                id = "m2", workspaceId = ws.id, sessionId = "s1",
                senderAgentId = coord.id, senderLabel = coord.name, senderRole = coord.role,
                messageType = MessageType.FINAL_REPORT.name, content = "Halo!"
            ),
            AgentMessageEntity(
                id = "m3", workspaceId = ws.id, sessionId = "s1",
                senderAgentId = "user", senderLabel = "You", senderRole = "USER",
                messageType = MessageType.USER_GOAL.name, content = "Buat kalkulator"
            )
        )
        val historyJson = OrchestrationPromptBuilder.buildHistoryPayloadJson(msgs, "Buat kalkulator")
        assertTrue(historyJson.contains("Halo!"))
        assertFalse(historyJson.contains("Buat kalkulator"))
    }

    @Test
    fun `orchestration engine executes true multi-agent nexa-plan DAG via custom api endpoint`() = runBlocking {
        repository.ensureDefaultsSeeded()
        val ep = CustomEndpointEntity(
            id = "ep_test_orch",
            name = "Mock Cloud API",
            providerFormat = ApiProviderFormat.OPENAI_COMPATIBLE.name,
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "gpt-4o",
            isDefault = true,
            enabled = true
        )
        repository.upsertCustomEndpoint(ep)
        secretManager.saveSecret(secretManager.endpointSecretKey(ep.id), "sk-mock-secret")

        // Bind Coordinator, Developer, and Reviewer to rt_custom_api + mock endpoint
        val agents = repository.getAgentsByTeam("team_android_dev")
        agents.forEach { ag ->
            repository.upsertAgent(
                ag.copy(
                    runtimeId = "rt_custom_api",
                    customEndpointId = ep.id,
                    modelLabel = "gpt-4o"
                )
            )
        }

        val recordedPrompts = mutableListOf<String>()
        val mockApiClient = buildMockClient { _, _, body ->
            recordedPrompts += body
            val replyText = when {
                body.contains("Lead AI Coordinator") -> """
                    Saya tugaskan Forge Developer membuat kode lalu Aegis Reviewer memverifikasinya.
                    ```nexa-plan
                    {
                      "summary": "Develop then review feature",
                      "delegations": [
                        {
                          "id": "step_dev",
                          "agentId": "agent_dev_1",
                          "title": "Implement helper",
                          "instruction": "Buat fungsi tambah(a, b) di Kotlin",
                          "toolId": "runtime.invoke_ai_agent",
                          "arguments": {},
                          "dependsOn": [],
                          "priority": "HIGH"
                        },
                        {
                          "id": "step_rev",
                          "agentId": "agent_rev_1",
                          "title": "Review helper",
                          "instruction": "Periksa implementasi fungsi tambah",
                          "toolId": "runtime.invoke_ai_agent",
                          "arguments": {},
                          "dependsOn": ["step_dev"],
                          "priority": "HIGH"
                        }
                      ],
                      "finalSynthesis": true
                    }
                    ```
                """.trimIndent()

                body.contains("Forge Developer") ->
                    "Implementasi selesai: `fun tambah(a: Int, b: Int) = a + b`."

                body.contains("Aegis Reviewer") ->
                    "Review lolos: fungsi `tambah` bersih dan bebas bug."

                body.contains("Synthesize the verified outputs") ->
                    "Laporan Akhir: Developer telah membuat fungsi `tambah`, dan Reviewer menyetujui hasilnya."

                else -> "Unhandled prompt"
            }
            val escaped = replyText
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
            200 to """{"model":"gpt-4o","choices":[{"message":{"content":"$escaped"}}]}"""
        }

        val bridgeClient = TermuxBridgeClient(secretManager)
        val broker = DeviceToolBroker(
            context = context,
            repository = repository,
            permissionPolicy = DevicePermissionPolicy(),
            workspaceFileManager = WorkspaceFileManager(context),
            intentController = AndroidIntentController(context),
            termuxDetector = TermuxEnvironmentDetector(context),
            termuxBridgeClient = bridgeClient,
            skillRepositoryManager = SkillRepositoryManager(repository, File(tempWorkspaces, "shared_skills")),
            elevatedBridgeManager = ElevatedBridgeManager(context, bridgeClient),
            secretManager = secretManager,
            customApiClient = mockApiClient
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val engine = OrchestrationEngine(repository, broker, scope)
        val ws = repository.createWorkspace("Demo Project", "Use Kotlin", "team_android_dev")

        val job = engine.dispatchUserGoal(
            workspace = ws,
            teamId = "team_android_dev",
            goalText = "Tolong buat fungsi tambah di Kotlin dan review hasilnya",
            activeAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            maxConcurrency = 2,
            bridgePort = 47821,
            linuxMode = LinuxEnvironmentMode.TERMUX_NATIVE,
            sessionId = "sess_orch_1"
        )
        job.join()

        val tasks = repository.observeTasksForWorkspace(ws.id).first()
        assertEquals(2, tasks.size)
        assertTrue(tasks.all { it.status == TaskStatus.COMPLETED.name })

        // Verify Reviewer prompt received Developer's upstream output
        val reviewerCall = recordedPrompts.firstOrNull { it.contains("Aegis Reviewer") }
        assertNotNull(reviewerCall)
        assertTrue(reviewerCall!!.contains("Implementasi selesai"))

        val messages = repository.observeMessagesForSession(ws.id, "sess_orch_1").first()
        assertTrue(messages.any { it.messageType == MessageType.COORDINATOR_PLAN.name })
        assertTrue(messages.any { it.messageType == MessageType.TOOL_RESULT.name && it.senderLabel.contains("API") })
        val finalReport = messages.lastOrNull { it.messageType == MessageType.FINAL_REPORT.name }
        assertNotNull(finalReport)
        assertTrue(finalReport!!.content.contains("Laporan Akhir"))

        scope.cancel()
    }

    @Test
    fun `orchestration engine falls back to custom api squad agent when primary coordinator runtime is offline`() = runBlocking {
        repository.ensureDefaultsSeeded()
        val ep = CustomEndpointEntity(
            id = "ep_fallback",
            name = "Backup Cloud API",
            providerFormat = ApiProviderFormat.OPENAI_COMPATIBLE.name,
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "gpt-4o",
            isDefault = true,
            enabled = true
        )
        repository.upsertCustomEndpoint(ep)
        secretManager.saveSecret(secretManager.endpointSecretKey(ep.id), "sk-backup")

        // Keep Coordinator on rt_antigravity_cli (Termux bridge offline in test),
        // but configure Developer with rt_custom_api
        val dev = repository.getAgentById("agent_dev_1")!!
        repository.upsertAgent(dev.copy(runtimeId = "rt_custom_api", customEndpointId = ep.id, modelLabel = "gpt-4o"))

        val mockApiClient = buildMockClient { _, _, _ ->
            200 to """{"model":"gpt-4o","choices":[{"message":{"content":"Halo! Saya menjawab langsung melalui Custom API cadangan."}}]}"""
        }

        val bridgeClient = TermuxBridgeClient(secretManager)
        val broker = DeviceToolBroker(
            context = context,
            repository = repository,
            permissionPolicy = DevicePermissionPolicy(),
            workspaceFileManager = WorkspaceFileManager(context),
            intentController = AndroidIntentController(context),
            termuxDetector = TermuxEnvironmentDetector(context),
            termuxBridgeClient = bridgeClient,
            skillRepositoryManager = SkillRepositoryManager(repository, File(tempWorkspaces, "shared_skills")),
            elevatedBridgeManager = ElevatedBridgeManager(context, bridgeClient),
            secretManager = secretManager,
            customApiClient = mockApiClient
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val engine = OrchestrationEngine(repository, broker, scope)
        val ws = repository.createWorkspace("Fallback Project", "", "team_android_dev")

        val job = engine.dispatchUserGoal(
            workspace = ws,
            teamId = "team_android_dev",
            goalText = "Halo siapa kamu?",
            activeAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            maxConcurrency = 2,
            bridgePort = 47899,
            sessionId = "sess_fallback"
        )
        job.join()

        val messages = repository.observeMessagesForSession(ws.id, "sess_fallback").first()
        val finalReport = messages.lastOrNull { it.messageType == MessageType.FINAL_REPORT.name }
        assertNotNull(finalReport)
        assertTrue(finalReport!!.content.contains("Custom API cadangan"))

        scope.cancel()
    }
}
