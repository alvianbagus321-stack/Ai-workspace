package com.example.execution.termux

import com.example.core.model.LinuxEnvironmentMode
import com.example.core.security.KeystoreSecretManager
import com.example.core.security.WorkspacePathGuard
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class BridgeRuntimeProbe(
    val installed: Boolean,
    val path: String?,
    val version: String?
)

data class BridgeHealthResponse(
    val connected: Boolean,
    val host: String = "127.0.0.1",
    val port: Int = 47821,
    val arch: String? = null,
    val agy: BridgeRuntimeProbe = BridgeRuntimeProbe(false, null, null),
    val opencode: BridgeRuntimeProbe = BridgeRuntimeProbe(false, null, null),
    val git: BridgeRuntimeProbe = BridgeRuntimeProbe(false, null, null),
    val adb: BridgeRuntimeProbe = BridgeRuntimeProbe(false, null, null),
    val rish: BridgeRuntimeProbe = BridgeRuntimeProbe(false, null, null),
    val prootDistro: BridgeRuntimeProbe = BridgeRuntimeProbe(false, null, null),
    val installedDistros: List<String> = emptyList(),
    val errorMessage: String? = null
)

data class BridgeExecResult(
    val success: Boolean,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val durationMs: Long,
    val errorMessage: String? = null
)

data class BridgeStopAllResult(
    val reachable: Boolean,
    val stoppedSessionIds: List<String>,
    val failedSessionIds: List<String>,
    val note: String
)

/**
 * Authenticated HTTP client strictly bound to loopback 127.0.0.1.
 * Rejects any non-loopback target, validates command arguments, and never logs Bearer tokens.
 */
class TermuxBridgeClient(
    private val secretManager: KeystoreSecretManager
) {
    @Volatile
    var defaultProfileId: String? = null

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val mapAdapter = moshi.adapter<Map<String, Any>>(mapType)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private fun baseUrl(port: Int): String = "http://127.0.0.1:${port.coerceIn(1024, 65535)}"

    suspend fun probeHealth(port: Int): BridgeHealthResponse = withContext(Dispatchers.IO) {
        val token = secretManager.getOrCreateBridgeToken()
        val request = Request.Builder()
            .url("${baseUrl(port)}/health")
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val reason = if (response.code == 401) {
                        "Bridge rejected Bearer token (401). Sync token in Termux bridge setup."
                    } else {
                        "Bridge returned HTTP ${response.code}."
                    }
                    return@withContext BridgeHealthResponse(connected = false, port = port, errorMessage = reason)
                }
                val bodyStr = response.body?.string().orEmpty()
                val parsed = mapAdapter.fromJson(bodyStr).orEmpty()
                val runtimes = parsed["runtimes"] as? Map<*, *> ?: emptyMap<String, Any>()
                fun parseProbe(key: String): BridgeRuntimeProbe {
                    val m = runtimes[key] as? Map<*, *> ?: return BridgeRuntimeProbe(false, null, null)
                    return BridgeRuntimeProbe(
                        installed = m["installed"] as? Boolean ?: false,
                        path = m["path"] as? String,
                        version = m["version"] as? String
                    )
                }
                val installedDistros = (parsed["installedDistros"] as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                BridgeHealthResponse(
                    connected = true,
                    port = port,
                    arch = parsed["arch"] as? String,
                    agy = parseProbe("agy"),
                    opencode = parseProbe("opencode"),
                    git = parseProbe("git"),
                    adb = parseProbe("adb"),
                    rish = parseProbe("rish"),
                    prootDistro = parseProbe("proot-distro"),
                    installedDistros = installedDistros
                )
            }
        } catch (e: Exception) {
            BridgeHealthResponse(
                connected = false,
                port = port,
                errorMessage = "Loopback bridge not reachable on 127.0.0.1:$port (${e.javaClass.simpleName})."
            )
        }
    }

    suspend fun executeCommand(
        port: Int,
        args: List<String>,
        workingDir: String,
        timeoutSec: Int = 30,
        linuxMode: LinuxEnvironmentMode = LinuxEnvironmentMode.TERMUX_NATIVE,
        profileId: String? = null
    ): BridgeExecResult = withContext(Dispatchers.IO) {
        val effectiveArgs = wrapForLinuxEnvironment(args, linuxMode)
        val validation = WorkspacePathGuard.validateCommandArguments(effectiveArgs)
        if (validation.isFailure) {
            return@withContext BridgeExecResult(
                success = false,
                exitCode = -1,
                stdout = "",
                stderr = validation.exceptionOrNull()?.message ?: "Invalid command arguments",
                durationMs = 0L,
                errorMessage = "Blocked by argument validation"
            )
        }

        val token = secretManager.getOrCreateBridgeToken()
        val payloadMap = mutableMapOf<String, Any>(
            "args" to effectiveArgs,
            "cwd" to workingDir,
            "timeoutSec" to timeoutSec.coerceIn(1, 120)
        )
        val safeProfile = (profileId ?: defaultProfileId)
            ?.trim()
            ?.lowercase()
            ?.replace(Regex("[^a-z0-9_-]"), "")
            ?.takeIf { it.isNotBlank() && it != "default" }
        if (!safeProfile.isNullOrBlank()) {
            payloadMap["env"] = mapOf(
                "XDG_CONFIG_HOME" to "~/.nexa-profiles/$safeProfile/config",
                "XDG_DATA_HOME" to "~/.nexa-profiles/$safeProfile/data",
                "XDG_CACHE_HOME" to "~/.nexa-profiles/$safeProfile/cache",
                "NEXA_PROFILE" to safeProfile
            )
        }
        val payload = mapAdapter.toJson(payloadMap)
        val request = Request.Builder()
            .url("${baseUrl(port)}/exec")
            .header("Authorization", "Bearer $token")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        val start = System.currentTimeMillis()
        try {
            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                val parsed = runCatching { mapAdapter.fromJson(bodyStr) }.getOrNull().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext BridgeExecResult(
                        success = false,
                        exitCode = -1,
                        stdout = "",
                        stderr = (parsed["error"] as? String) ?: "HTTP ${response.code}",
                        durationMs = System.currentTimeMillis() - start,
                        errorMessage = "Bridge execution error (${response.code})"
                    )
                }
                val exitCode = (parsed["exitCode"] as? Number)?.toInt() ?: -1
                val stdout = parsed["stdout"] as? String ?: ""
                val stderr = parsed["stderr"] as? String ?: ""
                val duration = (parsed["durationMs"] as? Number)?.toLong() ?: (System.currentTimeMillis() - start)
                BridgeExecResult(
                    success = exitCode == 0,
                    exitCode = exitCode,
                    stdout = stdout,
                    stderr = stderr,
                    durationMs = duration
                )
            }
        } catch (e: Exception) {
            BridgeExecResult(
                success = false,
                exitCode = -1,
                stdout = "",
                stderr = "Termux loopback bridge offline at 127.0.0.1:$port (${e.message}). Start bridge in Termux to run CLI commands.",
                durationMs = System.currentTimeMillis() - start,
                errorMessage = "Bridge unreachable"
            )
        }
    }

    suspend fun stopAllSessions(port: Int): BridgeStopAllResult = withContext(Dispatchers.IO) {
        val token = secretManager.getOrCreateBridgeToken()
        val request = Request.Builder()
            .url("${baseUrl(port)}/sessions/stop-all")
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody(jsonMediaType))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext BridgeStopAllResult(
                        reachable = true,
                        stoppedSessionIds = emptyList(),
                        failedSessionIds = emptyList(),
                        note = "Bridge returned HTTP ${response.code} while stopping sessions."
                    )
                }
                val parsed = runCatching { mapAdapter.fromJson(response.body?.string().orEmpty()) }.getOrNull().orEmpty()
                val stopped = (parsed["stopped"] as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                val failed = (parsed["failed"] as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                BridgeStopAllResult(
                    reachable = true,
                    stoppedSessionIds = stopped,
                    failedSessionIds = failed,
                    note = "Bridge stopped ${stopped.size} process(es), ${failed.size} failed."
                )
            }
        } catch (_: Exception) {
            BridgeStopAllResult(
                reachable = false,
                stoppedSessionIds = emptyList(),
                failedSessionIds = emptyList(),
                note = "Bridge not running on 127.0.0.1:$port; no active bridge sessions to terminate."
            )
        }
    }

    companion object {
        private val HOST_ONLY_COMMANDS = setOf("adb", "rish", "proot-distro", "pkg", "termux-reload-settings")

        /**
         * Wraps Linux CLI commands into `proot-distro login <distro> --shared-tmp -- <args...>`
         * using pure argument arrays (shell=False) when Debian or Ubuntu Linux environment is selected.
         * Host-only Android/Termux utilities (`adb`, `rish`, `proot-distro`, `pkg`) remain unwrapped.
         */
        fun wrapForLinuxEnvironment(
            args: List<String>,
            linuxMode: LinuxEnvironmentMode
        ): List<String> {
            val distroId = linuxMode.distroId ?: return args
            val first = args.firstOrNull()?.trim()?.lowercase() ?: return args
            if (first in HOST_ONLY_COMMANDS) return args
            return buildList {
                add("proot-distro")
                add("login")
                add(distroId)
                add("--shared-tmp")
                add("--")
                addAll(args)
            }
        }
    }
}

