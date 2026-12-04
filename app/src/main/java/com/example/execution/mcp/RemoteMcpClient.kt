package com.example.execution.mcp

import android.net.Uri
import android.util.Base64
import com.example.core.security.SensitiveContentDetector
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.net.UnknownServiceException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class McpOAuthMetadata(
    val authorizationEndpoint: String,
    val tokenEndpoint: String,
    val registrationEndpoint: String? = null,
    val revocationEndpoint: String? = null,
    val scopesSupported: List<String> = emptyList(),
    val resourceUrl: String
)

data class PendingMcpOAuthSession(
    val slug: String,
    val serverName: String,
    val endpointUrl: String,
    val authorizationUrl: String,
    val tokenEndpoint: String,
    val revocationEndpoint: String? = null,
    val clientId: String,
    val clientSecret: String? = null,
    val codeVerifier: String,
    val state: String,
    val redirectUri: String = RemoteMcpClient.REDIRECT_URI,
    val createdAt: Long = System.currentTimeMillis()
) {
    val serverSlug: String get() = slug
}

data class McpOAuthTokenResponse(
    val accessToken: String,
    val refreshToken: String? = null,
    val tokenType: String = "Bearer",
    val expiresInSec: Long? = null,
    val scope: String? = null
)

data class RemoteMcpToolInfo(
    val name: String,
    val description: String = "",
    val inputSchemaJson: String = "{}"
)

data class RemoteMcpConnectionResult(
    val ok: Boolean,
    val message: String,
    val tools: List<RemoteMcpToolInfo> = emptyList(),
    val requiresOAuth: Boolean = false,
    val resourceMetadataUrl: String? = null,
    val latencyMs: Long = 0L
) {
    val connected: Boolean get() = ok
}

data class RemoteMcpCallResult(
    val ok: Boolean,
    val content: String,
    val isError: Boolean = false,
    val httpStatus: Int = 200,
    val latencyMs: Long = 0L
) {
    val success: Boolean get() = ok
    val outputText: String get() = content
}

/**
 * Native Android Remote MCP Client supporting:
 * - MCP OAuth 2.1 + PKCE (S256)
 * - RFC 9728 Protected Resource Metadata discovery & RFC 8414 Authorization Server discovery
 * - RFC 7591 Dynamic Client Registration (so Canva, Notion, Figma, Linear, Sentry, Supabase, etc. work via 1-tap login)
 * - Streamable HTTP & Server-Sent Events (SSE) JSON-RPC 2.0 (`initialize`, `tools/list`, `tools/call`)
 * - HTTPS endpoints & MCP Tunnels (Cloudflare Tunnel, ngrok, Tailscale Funnel, or loopback `127.0.0.1`)
 */
class RemoteMcpClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .callTimeout(55, TimeUnit.SECONDS)
        .build()
) {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val secureRandom = SecureRandom()

    fun isLocalHost(host: String): Boolean {
        val h = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        return h == "127.0.0.1" || h == "localhost" || h == "::1" || h == "0.0.0.0" || h == "10.0.2.2"
    }

    fun isAllowedMcpUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.lowercase() ?: return false
        if (scheme == "https") return true
        if (scheme == "http" && isLocalHost(host)) return true
        return false
    }

    /**
     * Discovers OAuth 2.1 authorization_endpoint / token_endpoint / registration_endpoint for an MCP server.
     * Follows MCP Authorization Spec:
     * 1) Probe MCP endpoint for `WWW-Authenticate: Bearer resource_metadata="..."` (401)
     * 2) Fetch RFC 9728 Protected Resource Metadata (`/.well-known/oauth-protected-resource`)
     * 3) Fetch RFC 8414 Authorization Server Metadata (`/.well-known/oauth-authorization-server` or `openid-configuration`)
     */
    suspend fun discoverOAuthMetadata(
        mcpEndpointUrl: String,
        fallbackAuthEndpoint: String? = null,
        fallbackTokenEndpoint: String? = null,
        fallbackScopes: List<String> = emptyList()
    ): Result<McpOAuthMetadata> = withContext(Dispatchers.IO) {
        val cleanEndpoint = mcpEndpointUrl.trim()
        if (!isAllowedMcpUrl(cleanEndpoint)) {
            return@withContext Result.failure(
                IllegalArgumentException("URL MCP harus menggunakan https:// atau Local Endpoint http://127.0.0.1:<port>/mcp (atau http://localhost:<port>/mcp).")
            )
        }

        val parsedUri = URI(cleanEndpoint)
        val origin = buildOrigin(parsedUri)
        val normalizedPath = parsedUri.path.orEmpty().trimEnd('/')

        // Step 1: Check 401 WWW-Authenticate header for resource_metadata URL
        var resourceMetadataUrl: String? = null
        runCatching {
            val probeReq = Request.Builder()
                .url(cleanEndpoint)
                .post(
                    mapAdapter.toJson(
                        mapOf(
                            "jsonrpc" to "2.0",
                            "id" to 1,
                            "method" to "initialize",
                            "params" to mapOf(
                                "protocolVersion" to MCP_PROTOCOL_VERSION,
                                "capabilities" to emptyMap<String, Any>(),
                                "clientInfo" to mapOf("name" to "Nexa Agent Hub", "version" to "1.0.0")
                            )
                        )
                    ).toRequestBody(jsonMediaType)
                )
                .header("Accept", "application/json, text/event-stream")
                .build()
            client.newCall(probeReq).execute().use { resp ->
                val wwwAuth = resp.header("WWW-Authenticate").orEmpty()
                resourceMetadataUrl = extractResourceMetadataFromHeader(wwwAuth)
            }
        }

        // Step 2: Fetch Protected Resource Metadata (RFC 9728)
        val prmCandidates = buildList {
            resourceMetadataUrl?.takeIf { isAllowedMcpUrl(it) }?.let { add(it) }
            if (normalizedPath.isNotBlank()) {
                add("$origin/.well-known/oauth-protected-resource$normalizedPath")
            }
            add("$origin/.well-known/oauth-protected-resource")
        }.distinct()

        var authServerUrl: String? = null
        var discoveredScopes = fallbackScopes
        for (prmUrl in prmCandidates) {
            val map = fetchJsonMap(prmUrl) ?: continue
            val servers = (map["authorization_servers"] as? List<*>)
                ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> isAllowedMcpUrl(s) } }
                .orEmpty()
            if (servers.isNotEmpty()) {
                authServerUrl = servers.first().trimEnd('/')
            }
            val sc = (map["scopes_supported"] as? List<*>)
                ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() } }
                .orEmpty()
            if (sc.isNotEmpty()) discoveredScopes = sc
            if (authServerUrl != null) break
        }

        // Step 3: Fetch Authorization Server Metadata (RFC 8414 / OIDC)
        val authBase = authServerUrl ?: origin
        val authOrigin = runCatching { buildOrigin(URI(authBase)) }.getOrDefault(origin)
        val authPath = runCatching { URI(authBase).path.orEmpty().trimEnd('/') }.getOrDefault("")
        val asCandidates = buildList {
            if (authPath.isNotBlank()) {
                add("$authOrigin/.well-known/oauth-authorization-server$authPath")
                add("$authBase/.well-known/oauth-authorization-server")
                add("$authBase/.well-known/openid-configuration")
            }
            add("$authOrigin/.well-known/oauth-authorization-server")
            add("$authOrigin/.well-known/openid-configuration")
        }.distinct()

        for (asUrl in asCandidates) {
            val map = fetchJsonMap(asUrl) ?: continue
            val authEp = map["authorization_endpoint"]?.toString()?.trim().orEmpty()
            val tokenEp = map["token_endpoint"]?.toString()?.trim().orEmpty()
            if (isAllowedMcpUrl(authEp) && isAllowedMcpUrl(tokenEp)) {
                val regEp = map["registration_endpoint"]?.toString()?.trim()?.takeIf { isAllowedMcpUrl(it) }
                val revokeEp = map["revocation_endpoint"]?.toString()?.trim()?.takeIf { isAllowedMcpUrl(it) }
                val asScopes = (map["scopes_supported"] as? List<*>)
                    ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() } }
                    .orEmpty()
                return@withContext Result.success(
                    McpOAuthMetadata(
                        authorizationEndpoint = authEp,
                        tokenEndpoint = tokenEp,
                        registrationEndpoint = regEp,
                        revocationEndpoint = revokeEp,
                        scopesSupported = if (discoveredScopes.isNotEmpty()) discoveredScopes else asScopes,
                        resourceUrl = cleanEndpoint
                    )
                )
            }
        }

        // Fallback to explicit provider metadata if well-known wasn't exposed
        if (!fallbackAuthEndpoint.isNullOrBlank() && !fallbackTokenEndpoint.isNullOrBlank() &&
            isAllowedMcpUrl(fallbackAuthEndpoint) && isAllowedMcpUrl(fallbackTokenEndpoint)
        ) {
            return@withContext Result.success(
                McpOAuthMetadata(
                    authorizationEndpoint = fallbackAuthEndpoint,
                    tokenEndpoint = fallbackTokenEndpoint,
                    scopesSupported = fallbackScopes,
                    resourceUrl = cleanEndpoint
                )
            )
        }

        Result.failure(
            IllegalStateException(
                "Server MCP ini tidak mengekspos metadata OAuth 2.1 (`.well-known/oauth-authorization-server`). " +
                    "Gunakan Bearer Token / Custom Headers di dialog konfigurasi atau pastikan URL endpoint MCP benar."
            )
        )
    }

    /**
     * Performs RFC 7591 Dynamic Client Registration (used by Canva MCP, Notion MCP, Figma MCP, Linear MCP, etc.)
     * when no static Client ID was supplied by the user.
     */
    suspend fun registerDynamicClient(
        registrationEndpoint: String,
        redirectUri: String = REDIRECT_URI
    ): Result<Pair<String, String?>> = withContext(Dispatchers.IO) {
        if (!isAllowedMcpUrl(registrationEndpoint)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid registration_endpoint URL"))
        }
        val payload = mapOf(
            "client_name" to "Nexa Agent Hub (Android)",
            "redirect_uris" to listOf(redirectUri),
            "grant_types" to listOf("authorization_code", "refresh_token"),
            "response_types" to listOf("code"),
            "token_endpoint_auth_method" to "none"
        )
        val req = Request.Builder()
            .url(registrationEndpoint)
            .post(mapAdapter.toJson(payload).toRequestBody(jsonMediaType))
            .header("Accept", "application/json")
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Dynamic Client Registration ditolak (HTTP ${resp.code}): ${SensitiveContentDetector.redactForLog(raw.take(200))}")
                    )
                }
                val map = runCatching { mapAdapter.fromJson(raw) }.getOrNull().orEmpty()
                val clientId = map["client_id"]?.toString()?.trim().orEmpty()
                val clientSecret = map["client_secret"]?.toString()?.trim()?.takeIf { it.isNotBlank() }
                if (clientId.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Server tidak mengembalikan client_id saat registrasi OAuth."))
                }
                Result.success(clientId to clientSecret)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Gagal Dynamic Client Registration: ${SensitiveContentDetector.redactForLog(e.message ?: e.javaClass.simpleName)}"))
        }
    }

    /**
     * Prepares a PKCE S256 + CSRF-state OAuth 2.1 browser authorization URL for a given MCP server.
     */
    suspend fun prepareOAuthSession(
        slug: String,
        serverName: String,
        endpointUrl: String,
        existingClientId: String? = null,
        existingClientSecret: String? = null,
        fallbackAuthEndpoint: String? = null,
        fallbackTokenEndpoint: String? = null,
        fallbackScopes: List<String> = emptyList(),
        redirectUri: String = REDIRECT_URI
    ): Result<PendingMcpOAuthSession> {
        val metaRes = discoverOAuthMetadata(
            mcpEndpointUrl = endpointUrl,
            fallbackAuthEndpoint = fallbackAuthEndpoint,
            fallbackTokenEndpoint = fallbackTokenEndpoint,
            fallbackScopes = fallbackScopes
        )
        if (metaRes.isFailure) return Result.failure(metaRes.exceptionOrNull()!!)
        val meta = metaRes.getOrThrow()

        var clientId = existingClientId?.trim().orEmpty()
        var clientSecret = existingClientSecret?.trim()?.takeIf { it.isNotBlank() }

        if (clientId.isBlank()) {
            val regEp = meta.registrationEndpoint
            if (!regEp.isNullOrBlank()) {
                val regRes = registerDynamicClient(regEp, redirectUri)
                if (regRes.isSuccess) {
                    val (cid, csec) = regRes.getOrThrow()
                    clientId = cid
                    clientSecret = csec
                } else {
                    return Result.failure(
                        IllegalStateException(
                            "OAuth otomatis membutuhkan Client ID atau Dynamic Registration gagal (${regRes.exceptionOrNull()?.message}). " +
                                "Isi OAuth Client ID atau Personal Access Token di pengaturan MCP ini."
                        )
                    )
                }
            } else {
                return Result.failure(
                    IllegalStateException(
                        "Provider '$serverName' membutuhkan OAuth Client ID (tidak mendukung Dynamic Client Registration). " +
                            "Masukkan OAuth Client ID atau Bearer Token / PAT pada tombol Pengaturan MCP."
                    )
                )
            }
        }

        val codeVerifier = generateRandomUrlSafe(32)
        val codeChallenge = computeS256CodeChallenge(codeVerifier)
        val state = generateRandomUrlSafe(24)

        val uriBuilder = Uri.parse(meta.authorizationEndpoint).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", state)
            .appendQueryParameter("resource", meta.resourceUrl)

        val scopeStr = meta.scopesSupported.take(8).joinToString(" ").trim()
        if (scopeStr.isNotBlank()) {
            uriBuilder.appendQueryParameter("scope", scopeStr)
        }

        val finalAuthUrl = uriBuilder.build().toString()
        return Result.success(
            PendingMcpOAuthSession(
                slug = slug,
                serverName = serverName,
                endpointUrl = endpointUrl.trim(),
                authorizationUrl = finalAuthUrl,
                tokenEndpoint = meta.tokenEndpoint,
                revocationEndpoint = meta.revocationEndpoint,
                clientId = clientId,
                clientSecret = clientSecret,
                codeVerifier = codeVerifier,
                state = state,
                redirectUri = redirectUri
            )
        )
    }

    /**
     * Validates OAuth state nonce with constant-time comparison and exchanges the authorization code + PKCE verifier for tokens.
     */
    suspend fun exchangeAuthorizationCode(
        session: PendingMcpOAuthSession,
        callbackUri: Uri
    ): Result<McpOAuthTokenResponse> = withContext(Dispatchers.IO) {
        val errorParam = callbackUri.getQueryParameter("error")
        if (!errorParam.isNullOrBlank()) {
            val desc = callbackUri.getQueryParameter("error_description").orEmpty()
            return@withContext Result.failure(
                IllegalStateException("Login OAuth dibatalkan atau ditolak ($errorParam${if (desc.isNotBlank()) ": $desc" else ""}).")
            )
        }

        val returnedState = callbackUri.getQueryParameter("state").orEmpty()
        val expectedBytes = session.state.toByteArray(Charsets.UTF_8)
        val actualBytes = returnedState.toByteArray(Charsets.UTF_8)
        if (returnedState.isBlank() || !MessageDigest.isEqual(expectedBytes, actualBytes)) {
            return@withContext Result.failure(
                SecurityException("OAuth state mismatch — callback ditolak demi keamanan (CSRF protection).")
            )
        }

        val code = callbackUri.getQueryParameter("code").orEmpty()
        if (code.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Authorization code tidak ditemukan di callback OAuth."))
        }

        if (!isAllowedMcpUrl(session.tokenEndpoint)) {
            return@withContext Result.failure(IllegalArgumentException("Token endpoint tidak valid."))
        }

        val formBuilder = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", session.redirectUri)
            .add("client_id", session.clientId)
            .add("code_verifier", session.codeVerifier)
            .add("resource", session.endpointUrl)

        if (!session.clientSecret.isNullOrBlank()) {
            formBuilder.add("client_secret", session.clientSecret)
        }

        val req = Request.Builder()
            .url(session.tokenEndpoint)
            .post(formBuilder.build())
            .header("Accept", "application/json")
            .build()

        try {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Token exchange gagal (HTTP ${resp.code}): ${SensitiveContentDetector.redactForLog(raw.take(240))}")
                    )
                }
                parseTokenResponse(raw)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Gagal menukar token OAuth: ${SensitiveContentDetector.redactForLog(e.message ?: e.javaClass.simpleName)}"))
        }
    }

    suspend fun refreshAccessToken(
        tokenEndpoint: String,
        clientId: String,
        refreshToken: String,
        clientSecret: String? = null
    ): Result<McpOAuthTokenResponse> = withContext(Dispatchers.IO) {
        if (!isAllowedMcpUrl(tokenEndpoint) || refreshToken.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Refresh token atau token endpoint kosong."))
        }
        val formBuilder = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", clientId)
        if (!clientSecret.isNullOrBlank()) {
            formBuilder.add("client_secret", clientSecret)
        }
        val req = Request.Builder()
            .url(tokenEndpoint)
            .post(formBuilder.build())
            .header("Accept", "application/json")
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Refresh token gagal (HTTP ${resp.code}).")
                    )
                }
                parseTokenResponse(raw)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun revokeTokenBestEffort(
        revocationEndpoint: String?,
        token: String?,
        clientId: String?
    ) = withContext(Dispatchers.IO) {
        if (revocationEndpoint.isNullOrBlank() || token.isNullOrBlank() || !isAllowedMcpUrl(revocationEndpoint)) return@withContext
        runCatching {
            val form = FormBody.Builder()
                .add("token", token)
                .apply {
                    if (!clientId.isNullOrBlank()) add("client_id", clientId)
                }
                .build()
            val req = Request.Builder()
                .url(revocationEndpoint)
                .post(form)
                .build()
            client.newCall(req).execute().close()
        }
    }

    /**
     * Performs MCP Streamable HTTP / SSE JSON-RPC `initialize` -> `notifications/initialized` -> `tools/list`.
     */
    suspend fun initializeAndListTools(
        endpointUrl: String,
        bearerToken: String?,
        customHeaders: Map<String, String> = emptyMap()
    ): RemoteMcpConnectionResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val cleanUrl = endpointUrl.trim()
        if (!isAllowedMcpUrl(cleanUrl)) {
            return@withContext RemoteMcpConnectionResult(
                ok = false,
                message = "URL MCP tidak valid. Gunakan https:// (atau http://127.0.0.1 untuk tunnel lokal)."
            )
        }

        val initPayload = mapOf(
            "jsonrpc" to "2.0",
            "id" to 1,
            "method" to "initialize",
            "params" to mapOf(
                "protocolVersion" to MCP_PROTOCOL_VERSION,
                "capabilities" to emptyMap<String, Any>(),
                "clientInfo" to mapOf("name" to "Nexa Agent Hub", "version" to "1.0.0")
            )
        )

        var sessionId: String? = null
        try {
            val initReq = buildMcpPostRequest(cleanUrl, initPayload, bearerToken, null, customHeaders)
            client.newCall(initReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val latency = System.currentTimeMillis() - started
                if (resp.code == 401 || resp.code == 403) {
                    val wwwAuth = resp.header("WWW-Authenticate").orEmpty()
                    val prm = extractResourceMetadataFromHeader(wwwAuth)
                    return@withContext RemoteMcpConnectionResult(
                        ok = false,
                        message = "Server MCP meminta autentikasi (HTTP ${resp.code}). Ketuk 'Login OAuth' atau isi Bearer Token.",
                        requiresOAuth = true,
                        resourceMetadataUrl = prm,
                        latencyMs = latency
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext RemoteMcpConnectionResult(
                        ok = false,
                        message = "HTTP ${resp.code} saat initialize MCP: ${SensitiveContentDetector.redactForLog(raw.take(220))}",
                        latencyMs = latency
                    )
                }
                sessionId = resp.header("Mcp-Session-Id")?.takeIf { it.isNotBlank() }
            }

            // Send notifications/initialized (best-effort)
            runCatching {
                val notifReq = buildMcpPostRequest(
                    cleanUrl,
                    mapOf("jsonrpc" to "2.0", "method" to "notifications/initialized"),
                    bearerToken,
                    sessionId,
                    customHeaders
                )
                client.newCall(notifReq).execute().close()
            }

            // Request tools/list
            val listReq = buildMcpPostRequest(
                cleanUrl,
                mapOf("jsonrpc" to "2.0", "id" to 2, "method" to "tools/list", "params" to emptyMap<String, Any>()),
                bearerToken,
                sessionId,
                customHeaders
            )
            client.newCall(listReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val latency = System.currentTimeMillis() - started
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext RemoteMcpConnectionResult(
                        ok = false,
                        message = "Token ditolak saat mengambil daftar tool (HTTP ${resp.code}). Login ulang OAuth.",
                        requiresOAuth = true,
                        latencyMs = latency
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext RemoteMcpConnectionResult(
                        ok = false,
                        message = "HTTP ${resp.code} saat tools/list: ${SensitiveContentDetector.redactForLog(raw.take(220))}",
                        latencyMs = latency
                    )
                }
                val jsonPayload = extractJsonFromMcpResponse(raw)
                val parsed = runCatching { mapAdapter.fromJson(jsonPayload) }.getOrNull().orEmpty()
                val resultObj = parsed["result"] as? Map<*, *>
                val rawTools = resultObj?.get("tools") as? List<*> ?: emptyList<Any>()
                val tools = rawTools.mapNotNull { entry ->
                    val m = entry as? Map<*, *> ?: return@mapNotNull null
                    val name = m["name"]?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val desc = m["description"]?.toString()?.trim().orEmpty()
                    val schema = (m["inputSchema"] as? Map<*, *>)?.let {
                        @Suppress("UNCHECKED_CAST")
                        runCatching { mapAdapter.toJson(it as Map<String, Any?>) }.getOrDefault("{}")
                    } ?: "{}"
                    RemoteMcpToolInfo(name = name, description = desc, inputSchemaJson = schema)
                }
                RemoteMcpConnectionResult(
                    ok = true,
                    message = "Terhubung (${latency}ms) · Ditemukan ${tools.size} MCP tool.",
                    tools = tools,
                    latencyMs = latency
                )
            }
        } catch (e: UnknownServiceException) {
            RemoteMcpConnectionResult(
                ok = false,
                message = "Cleartext HTTP diblokir untuk host remote. Gunakan HTTPS atau tunnel loopback http://127.0.0.1.",
                latencyMs = System.currentTimeMillis() - started
            )
        } catch (e: Exception) {
            RemoteMcpConnectionResult(
                ok = false,
                message = "Gagal terhubung ke MCP: ${SensitiveContentDetector.redactForLog(e.message ?: e.javaClass.simpleName)}",
                latencyMs = System.currentTimeMillis() - started
            )
        }
    }

    /**
     * Executes `tools/call` on a Remote HTTPS / OAuth / Tunnel MCP server.
     */
    suspend fun callTool(
        endpointUrl: String,
        bearerToken: String?,
        toolName: String,
        argumentsMap: Map<String, Any?> = emptyMap(),
        customHeaders: Map<String, String> = emptyMap()
    ): RemoteMcpCallResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val cleanUrl = endpointUrl.trim()
        if (!isAllowedMcpUrl(cleanUrl)) {
            return@withContext RemoteMcpCallResult(
                ok = false,
                content = "URL MCP tidak valid ($cleanUrl).",
                isError = true,
                httpStatus = 400
            )
        }

        // Quick initialize to establish Mcp-Session-Id if server requires stateful session
        var sessionId: String? = null
        runCatching {
            val initReq = buildMcpPostRequest(
                cleanUrl,
                mapOf(
                    "jsonrpc" to "2.0",
                    "id" to 1,
                    "method" to "initialize",
                    "params" to mapOf(
                        "protocolVersion" to MCP_PROTOCOL_VERSION,
                        "capabilities" to emptyMap<String, Any>(),
                        "clientInfo" to mapOf("name" to "Nexa Agent Hub", "version" to "1.0.0")
                    )
                ),
                bearerToken,
                null,
                customHeaders
            )
            client.newCall(initReq).execute().use { resp ->
                sessionId = resp.header("Mcp-Session-Id")?.takeIf { it.isNotBlank() }
            }
        }

        val callPayload = mapOf(
            "jsonrpc" to "2.0",
            "id" to 3,
            "method" to "tools/call",
            "params" to mapOf(
                "name" to toolName,
                "arguments" to argumentsMap
            )
        )

        try {
            val callReq = buildMcpPostRequest(cleanUrl, callPayload, bearerToken, sessionId, customHeaders)
            client.newCall(callReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val latency = System.currentTimeMillis() - started
                if (!resp.isSuccessful) {
                    return@withContext RemoteMcpCallResult(
                        ok = false,
                        content = "HTTP ${resp.code} saat menjalankan tool '$toolName': ${SensitiveContentDetector.redactForLog(raw.take(300))}",
                        isError = true,
                        httpStatus = resp.code,
                        latencyMs = latency
                    )
                }
                val jsonPayload = extractJsonFromMcpResponse(raw)
                val parsed = runCatching { mapAdapter.fromJson(jsonPayload) }.getOrNull().orEmpty()
                val rpcErr = parsed["error"] as? Map<*, *>
                if (rpcErr != null) {
                    val errMsg = rpcErr["message"]?.toString() ?: "JSON-RPC error"
                    return@withContext RemoteMcpCallResult(
                        ok = false,
                        content = "MCP Error: $errMsg",
                        isError = true,
                        httpStatus = resp.code,
                        latencyMs = latency
                    )
                }
                val resultObj = parsed["result"] as? Map<*, *>
                val isError = (resultObj?.get("isError") as? Boolean) == true
                val contentList = resultObj?.get("content") as? List<*>
                val text = contentList.orEmpty().mapNotNull { item ->
                    when (item) {
                        is Map<*, *> -> item["text"]?.toString() ?: item["data"]?.toString() ?: item.toString()
                        else -> item?.toString()
                    }
                }.joinToString("\n").ifBlank { jsonPayload.take(3000) }
                RemoteMcpCallResult(
                    ok = !isError,
                    content = text,
                    isError = isError,
                    httpStatus = resp.code,
                    latencyMs = latency
                )
            }
        } catch (e: Exception) {
            RemoteMcpCallResult(
                ok = false,
                content = "Gagal memanggil tool MCP '$toolName': ${SensitiveContentDetector.redactForLog(e.message ?: e.javaClass.simpleName)}",
                isError = true,
                httpStatus = -1,
                latencyMs = System.currentTimeMillis() - started
            )
        }
    }

    /**
     * Convenience overload taking raw JSON string arguments (`argumentsJson`) and `accessToken`.
     */
    suspend fun callTool(
        endpointUrl: String,
        toolName: String,
        argumentsJson: String,
        accessToken: String?,
        customHeaders: Map<String, String> = emptyMap()
    ): RemoteMcpCallResult {
        val parsedArgs = runCatching {
            val trimmed = argumentsJson.trim()
            if (trimmed.isBlank() || trimmed == "{}") emptyMap()
            else mapAdapter.fromJson(trimmed).orEmpty()
        }.getOrDefault(emptyMap())
        return callTool(
            endpointUrl = endpointUrl,
            bearerToken = accessToken,
            toolName = toolName,
            argumentsMap = parsedArgs,
            customHeaders = customHeaders
        )
    }

    internal fun extractJsonFromMcpResponse(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return trimmed
        // Parse SSE (text/event-stream) `data: {...}` frames, taking the last JSON-RPC data line
        val dataLines = trimmed.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("data:") }
            .map { it.removePrefix("data:").trim() }
            .filter { it.startsWith("{") }
            .toList()
        return dataLines.lastOrNull() ?: trimmed
    }

    internal fun computeS256CodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64UrlNoPadding(digest)
    }

    private fun generateRandomUrlSafe(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return base64UrlNoPadding(bytes)
    }

    private fun base64UrlNoPadding(bytes: ByteArray): String {
        return try {
            Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }
    }

    private fun buildMcpPostRequest(
        url: String,
        payload: Map<String, Any?>,
        bearerToken: String?,
        sessionId: String?,
        customHeaders: Map<String, String>
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .post(mapAdapter.toJson(payload).toRequestBody(jsonMediaType))
            .header("Accept", "application/json, text/event-stream")
            .header("MCP-Protocol-Version", MCP_PROTOCOL_VERSION)

        if (!bearerToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer ${bearerToken.trim()}")
        }
        if (!sessionId.isNullOrBlank()) {
            builder.header("Mcp-Session-Id", sessionId)
        }
        customHeaders.forEach { (k, v) ->
            val ck = k.trim()
            val cv = v.trim()
            if (ck.isNotBlank() && !ck.contains('\n') && !ck.contains('\r') && !cv.contains('\n') && !cv.contains('\r')) {
                builder.header(ck, cv)
            }
        }
        return builder.build()
    }

    private fun fetchJsonMap(url: String): Map<String, Any?>? {
        if (!isAllowedMcpUrl(url)) return null
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                mapAdapter.fromJson(body)
            }
        }.getOrNull()
    }

    private fun parseTokenResponse(raw: String): Result<McpOAuthTokenResponse> {
        val map = runCatching { mapAdapter.fromJson(raw) }.getOrNull()
            ?: return Result.failure(IllegalStateException("Respons token OAuth bukan JSON yang valid."))
        val access = map["access_token"]?.toString()?.trim().orEmpty()
        if (access.isBlank()) {
            val err = map["error_description"]?.toString() ?: map["error"]?.toString() ?: "access_token kosong"
            return Result.failure(IllegalStateException("Token OAuth ditolak: $err"))
        }
        val refresh = map["refresh_token"]?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val tokenType = map["token_type"]?.toString()?.trim()?.ifBlank { "Bearer" } ?: "Bearer"
        val expiresIn = (map["expires_in"] as? Number)?.toLong()
        val scope = map["scope"]?.toString()?.trim()?.takeIf { it.isNotBlank() }
        return Result.success(
            McpOAuthTokenResponse(
                accessToken = access,
                refreshToken = refresh,
                tokenType = tokenType,
                expiresInSec = expiresIn,
                scope = scope
            )
        )
    }

    private fun extractResourceMetadataFromHeader(wwwAuth: String): String? {
        if (wwwAuth.isBlank()) return null
        val match = Regex("""resource_metadata\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE).find(wwwAuth)
        return match?.groupValues?.getOrNull(1)?.trim()
    }

    private fun buildOrigin(uri: URI): String {
        val portPart = if (uri.port != -1 && uri.port != 80 && uri.port != 443) ":${uri.port}" else ""
        return "${uri.scheme}://${uri.host}$portPart"
    }

    companion object {
        const val REDIRECT_URI = "nexa://oauth/callback"
        const val MCP_PROTOCOL_VERSION = "2025-03-26"
    }
}
