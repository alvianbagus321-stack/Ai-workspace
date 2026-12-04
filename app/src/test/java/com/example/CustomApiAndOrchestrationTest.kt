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

    @Test
    fun `remote mcp client supports OAuth 2_1 PKCE discovery, dynamic registration, code exchange, and JSON-RPC tools`() = runBlocking {
        val mockOkHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                val buf = Buffer()
                req.body?.writeTo(buf)
                val bodyStr = buf.readUtf8()

                val (code, contentType, body) = when {
                    url.contains("/.well-known/oauth-protected-resource") -> Triple(
                        200,
                        "application/json",
                        """{"authorization_servers":["https://auth.canva.example.com"]}"""
                    )
                    url.contains("/.well-known/oauth-authorization-server") -> Triple(
                        200,
                        "application/json",
                        """{
                            "authorization_endpoint":"https://auth.canva.example.com/oauth/authorize",
                            "token_endpoint":"https://auth.canva.example.com/oauth/token",
                            "registration_endpoint":"https://auth.canva.example.com/oauth/register",
                            "revocation_endpoint":"https://auth.canva.example.com/oauth/revoke"
                        }""".trimIndent()
                    )
                    url.endsWith("/oauth/register") -> Triple(
                        201,
                        "application/json",
                        """{"client_id":"dyn_canva_client_123","client_secret":"dyn_secret_456"}"""
                    )
                    url.endsWith("/oauth/token") -> Triple(
                        200,
                        "application/json",
                        """{"access_token":"canva_oauth_token_abc","refresh_token":"canva_refresh_xyz","token_type":"Bearer","expires_in":3600}"""
                    )
                    url.endsWith("/oauth/revoke") -> Triple(200, "application/json", "{}")
                    url == "https://mcp.canva.com/mcp" && bodyStr.contains("\"method\":\"initialize\"") -> Triple(
                        200,
                        "application/json",
                        """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-03-26","serverInfo":{"name":"canva-mcp"}}}"""
                    )
                    url == "https://mcp.canva.com/mcp" && bodyStr.contains("\"method\":\"tools/list\"") -> Triple(
                        200,
                        "text/event-stream",
                        """event: message
data: {"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"create_design","description":"Create a new Canva design","inputSchema":{"type":"object","properties":{"title":{"type":"string"},"design_type":{"type":"string"}}}},{"name":"search_designs","description":"Search Canva designs","inputSchema":{"type":"object"}}]}}
"""
                    )
                    url == "https://mcp.canva.com/mcp" && bodyStr.contains("\"method\":\"tools/call\"") -> Triple(
                        200,
                        "application/json",
                        """{"jsonrpc":"2.0","id":3,"result":{"content":[{"type":"text","text":"Created Canva presentation: Pitch Deck 2026 (https://canva.com/design/D123)"}],"isError":false}}"""
                    )
                    else -> Triple(404, "application/json", """{"error":"not_found"}""")
                }

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("OK")
                    .body(body.toResponseBody(contentType.toMediaType()))
                    .build()
            }
            .build()

        val mcpClient = com.example.execution.mcp.RemoteMcpClient(mockOkHttp)

        // 1. Verify PKCE S256 deterministic challenge
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals("E9Melhoa2OwvFrKbTJguCHaoeK1t8URWbuGJSstw-cM", mcpClient.computeS256CodeChallenge(verifier))

        // 2. Prepare OAuth session with RFC 9728 + RFC 8414 + RFC 7591 Dynamic Client Registration
        val sessionRes = mcpClient.prepareOAuthSession(
            slug = "canva-mcp",
            serverName = "Canva Design MCP",
            endpointUrl = "https://mcp.canva.com/mcp",
            fallbackScopes = listOf("design:content:read", "design:content:write")
        )
        assertTrue(sessionRes.isSuccess)
        val session = sessionRes.getOrThrow()
        assertEquals("dyn_canva_client_123", session.clientId)
        assertTrue(session.authorizationUrl.contains("code_challenge_method=S256"))
        assertTrue(session.authorizationUrl.contains("redirect_uri=nexa%3A%2F%2Foauth%2Fcallback"))

        // 3. Exchange authorization code from callback deep link
        val callbackUri = android.net.Uri.parse("nexa://oauth/callback?code=auth_code_999&state=${session.state}")
        val tokenRes = mcpClient.exchangeAuthorizationCode(session, callbackUri)
        assertTrue(tokenRes.isSuccess)
        assertEquals("canva_oauth_token_abc", tokenRes.getOrThrow().accessToken)

        // 4. Initialize & list tools (parses SSE data: lines)
        val probe = mcpClient.initializeAndListTools(
            endpointUrl = "https://mcp.canva.com/mcp",
            bearerToken = tokenRes.getOrThrow().accessToken
        )
        assertTrue(probe.connected)
        assertEquals(listOf("create_design", "search_designs"), probe.tools.map { it.name })

        // 5. Call remote MCP tool
        val callRes = mcpClient.callTool(
            endpointUrl = "https://mcp.canva.com/mcp",
            toolName = "create_design",
            argumentsJson = """{"title":"Pitch Deck 2026","design_type":"presentation"}""",
            accessToken = tokenRes.getOrThrow().accessToken
        )
        assertTrue(callRes.success)
        assertTrue(callRes.outputText.contains("Pitch Deck 2026"))

        // 6. Revoke & delete MCP secrets in KeystoreSecretManager
        secretManager.saveSecret(secretManager.mcpAccessTokenKey("canva-mcp"), "canva_oauth_token_abc")
        secretManager.saveSecret(secretManager.mcpRefreshTokenKey("canva-mcp"), "canva_refresh_xyz")
        assertTrue(secretManager.hasSecret(secretManager.mcpAccessTokenKey("canva-mcp")))
        secretManager.deleteMcpSecrets("canva-mcp")
        assertFalse(secretManager.hasSecret(secretManager.mcpAccessTokenKey("canva-mcp")))
        assertFalse(secretManager.hasSecret(secretManager.mcpRefreshTokenKey("canva-mcp")))
    }

    @Test
    fun `first launch onboardingCompleted defaults to false so setup wizard opens automatically`() {
        val defaultSettings = com.example.core.preferences.NexaSettings()
        assertFalse(defaultSettings.onboardingCompleted)
    }

    @Test
    fun `nexa plan parser parses inline JSON tool call blocks and bash blocks emitted by custom models`() = runBlocking {
        repository.ensureDefaultsSeeded()
        val agents = repository.getAgentsByTeam("team_android_dev")
        val targetAgent = agents.first { it.id == "agent_dev_1" }

        // Exact inline JSON tool format from user screenshot (mercury-3)
        val rawMercuryOutput = """
            Saya akan langsung cek status Termux bridge dan jalankan perintah verifikasi.
            Saya panggil beberapa tool secara berurutan:

            1. **Cek status Termux bridge & kemampuan runtime**:
            ```json
            {"type":"tool","tool":"device.get_runtime_capabilities","arguments":{}}
            ```

            2. **Cek direktori aktif (pwd)**:
            ```json
            {"type":"tool","tool":"terminal.execute","arguments":{"args":"pwd"}}
            ```

            3. **Cek identitas user (whoami)**:
            ```json
            {"type":"tool","tool":"terminal.execute","arguments":{"args":"whoami"}}
            ```

            4. **List isi folder Download**:
            ```json
            {"type":"tool","tool":"terminal.execute","arguments":{"args":"ls -la ${'$'}HOME/Download"}}
            ```
        """.trimIndent()

        val parsed = NexaPlanParser.parseCoordinatorResponse(rawMercuryOutput, agents, targetAgent)
        assertNotNull(parsed)
        assertEquals(4, parsed!!.delegations.size)
        assertEquals("device.get_runtime_capabilities", parsed.delegations[0].toolId)
        assertEquals("terminal.execute", parsed.delegations[1].toolId)
        assertEquals("pwd", parsed.delegations[1].arguments["args"])
        assertEquals("terminal.execute", parsed.delegations[2].toolId)
        assertEquals("whoami", parsed.delegations[2].arguments["args"])
        assertEquals("ls -la \$HOME/Download", parsed.delegations[3].arguments["args"])
        assertTrue(parsed.delegations.all { it.agentId == targetAgent.id })

        // Bash block fallback when model claims immediate execution
        val rawBashOutput = """
            Sekarang saya coba cek shell dasar supaya kita tahu lokasinya:
            ```bash
            pwd
            whoami
            ls -la ~/Download
            ```
            Mohon approve prompt izin yang muncul supaya perintah ini benar-benar jalan.
        """.trimIndent()
        val parsedBash = NexaPlanParser.parseCoordinatorResponse(rawBashOutput, agents, targetAgent)
        assertNotNull(parsedBash)
        assertEquals(3, parsedBash!!.delegations.size)
        assertEquals("terminal.execute", parsedBash.delegations[0].toolId)
        assertEquals("pwd", parsedBash.delegations[0].arguments["args"])
        assertEquals("whoami", parsedBash.delegations[1].arguments["args"])
        assertEquals("ls -la ~/Download", parsedBash.delegations[2].arguments["args"])
    }

    @Test
    fun `direct non-coordinator agent chip in chat executes tools and synthesizes real results`() = runBlocking {
        repository.ensureDefaultsSeeded()
        val ep = CustomEndpointEntity(
            id = "ep_mercury",
            name = "mercury",
            providerFormat = ApiProviderFormat.OPENAI_COMPATIBLE.name,
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "mercury-3",
            isDefault = true,
            enabled = true
        )
        repository.upsertCustomEndpoint(ep)
        secretManager.saveSecret(secretManager.endpointSecretKey(ep.id), "sk-mercury")

        // User selected non-Coordinator agent (agent_dev_1) configured with mercury-3 API
        val dev = repository.getAgentById("agent_dev_1")!!
        val customAgent = dev.copy(
            name = "test",
            runtimeId = "rt_custom_api",
            customEndpointId = ep.id,
            modelLabel = "mercury-3"
        )
        repository.upsertAgent(customAgent)

        val mockApiClient = buildMockClient { _, _, body ->
            val replyText = when {
                body.contains("Synthesize the verified outputs") ->
                    "Verifikasi selesai: Termux bridge dicek dan direktori workspace siap."
                else -> """
                    Saya cek kemampuan runtime dan list file workspace sekarang:
                    ```json
                    {"type":"tool","tool":"device.get_runtime_capabilities","arguments":{}}
                    ```
                    ```json
                    {"type":"tool","tool":"workspace.list_files","arguments":{"path":""}}
                    ```
                """.trimIndent()
            }
            val escaped = replyText
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
            200 to """{"model":"mercury-3","choices":[{"message":{"content":"$escaped"}}]}"""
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
        val ws = repository.createWorkspace("Test Direct Agent", "", "team_android_dev")

        val job = engine.dispatchUserGoal(
            workspace = ws,
            teamId = "team_android_dev",
            goalText = "Cek status runtime dan file di project ini",
            activeAccessMode = DeviceAccessMode.USER_APPROVED_AUTOMATION,
            maxConcurrency = 2,
            bridgePort = 47899,
            sessionId = "sess_direct_agent",
            targetAgentId = customAgent.id
        )
        job.join()

        val messages = repository.observeMessagesForSession(ws.id, "sess_direct_agent").first()
        assertTrue(messages.any { it.messageType == MessageType.COORDINATOR_PLAN.name })
        assertTrue(messages.any { it.messageType == MessageType.TOOL_RESULT.name })
        val finalReport = messages.lastOrNull { it.messageType == MessageType.FINAL_REPORT.name }
        assertNotNull(finalReport)
        assertTrue(finalReport!!.content.contains("Verifikasi selesai"))

        scope.cancel()
    }

    @Test
    fun `acp protocol script templates persist on agent and substitute placeholders safely`() = runBlocking {
        repository.ensureDefaultsSeeded()
        val customScript = """
            cd "{{WORKDIR}}" 2>/dev/null || true
            echo "Agent={{AGENT_NAME}} Model={{MODEL}} Prompt={{PROMPT}}"
        """.trimIndent()

        repository.updateAgentAcpScript("agent_coord_1", customScript)
        val updated = repository.getAgentById("agent_coord_1")
        assertNotNull(updated)
        assertEquals(customScript, updated!!.customAcpScript)

        val runner = com.example.execution.acp.AcpProtocolScriptTemplates.buildExecutableRunnerScript(customScript)
        assertTrue(runner.contains("export NEXA_PROMPT=\"\$1\""))
        assertTrue(runner.contains("export NEXA_WORKDIR=\"\$2\""))
        assertTrue(runner.contains("export NEXA_MODE=\"\$3\""))
        assertTrue(runner.contains("export NEXA_MODEL=\"\$4\""))
        assertTrue(runner.contains("export NEXA_AGENT_NAME=\"\$5\""))
        assertTrue(runner.contains("\$NEXA_PROMPT"))
        assertTrue(runner.contains("\$NEXA_WORKDIR"))
    }
}


