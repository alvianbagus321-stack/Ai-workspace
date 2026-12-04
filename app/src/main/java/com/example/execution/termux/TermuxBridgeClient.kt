package com.example.execution.termux

import com.example.core.model.LinuxEnvironmentMode
import com.example.core.security.KeystoreSecretManager
import com.example.core.security.WorkspacePathGuard
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.TimeUnit

data class BridgeRuntimeProbe(
    val installed: Boolean,
    val path: String?,
    val version: String?,
    val distro: String? = null,
    val authenticated: Boolean = false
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
    val errorMessage: String? = null,
    val terminalSessionId: String = "",
    val agentId: String = "",
    val agentName: String = ""
)

data class AgentTerminalSessionRecord(
    val terminalSessionId: String,
    val agentId: String,
    val agentName: String,
    val command: String,
    val cwd: String,
    val isRunning: Boolean,
    val exitCode: Int = 0,
    val stdout: String = "",
    val stderr: String = "",
    val durationMs: Long = 0L,
    val startedAt: Long = System.currentTimeMillis()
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
 * Supports concurrent isolated per-agent terminal sessions (`term_<agent>_<uuid>`).
 */
class TermuxBridgeClient(
    private val secretManager: KeystoreSecretManager
) {
    @Volatile
    var defaultProfileId: String? = null

    @Volatile
    var lastHealthSnapshot: BridgeHealthResponse? = null
        private set

    private val _terminalSessions = MutableStateFlow<List<AgentTerminalSessionRecord>>(emptyList())
    val terminalSessions: StateFlow<List<AgentTerminalSessionRecord>> = _terminalSessions.asStateFlow()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val mapAdapter = moshi.adapter<Map<String, Any>>(mapType)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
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
            val baseHealth = client.newCall(request).execute().use { response ->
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
                    val isInstalled = m["installed"] as? Boolean ?: false
                    return BridgeRuntimeProbe(
                        installed = isInstalled,
                        path = m["path"] as? String,
                        version = m["version"] as? String,
                        distro = m["distro"] as? String,
                        authenticated = (m["authenticated"] as? Boolean) ?: isInstalled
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

            // Always run a deep fallback probe via /exec so agyd, Debian proot-distro agy, and opencode are detected
            // even if the user is running an older nexa_termux_bridge.py or has agy-termux installed alongside Debian agy.
            val enriched = if (
                baseHealth.installedDistros.isEmpty() ||
                !baseHealth.agy.installed ||
                baseHealth.agy.distro == null ||
                baseHealth.agy.distro == "termux" ||
                !baseHealth.opencode.installed ||
                baseHealth.opencode.distro == null
            ) {
                enrichHealthViaExec(port, token, baseHealth)
            } else {
                baseHealth
            }
            lastHealthSnapshot = enriched
            enriched
        } catch (e: Exception) {
            BridgeHealthResponse(
                connected = false,
                port = port,
                errorMessage = "Loopback bridge not reachable on 127.0.0.1:$port (${e.javaClass.simpleName})."
            )
        }
    }

    /**
     * Uses the live /exec endpoint (with cwd="" so it uses Termux's current dir) to inspect:
     * 1. Installed proot-distro rootfs (debian, ubuntu, etc.)
     * 2. User wrapper scripts (`agyd`, `opencoded`), inside proot-distro Debian/Ubuntu binaries (`agy`, `opencode`),
     *    and Termux host binaries.
     */
    private fun enrichHealthViaExec(
        port: Int,
        token: String,
        initial: BridgeHealthResponse
    ): BridgeHealthResponse {
        val probeScript = """
            export PATH="${'$'}PATH:${'$'}HOME/.local/bin:${'$'}HOME/.antigravity/bin:${'$'}HOME/.agy/bin:${'$'}HOME/.opencode/bin:${'$'}HOME/.bun/bin:${'$'}HOME/.npm-global/bin:${'$'}HOME/bin:/data/data/com.termux/files/usr/bin"
            ROOTFS_BASE="${'$'}{PREFIX:-/data/data/com.termux/files/usr}/var/lib/proot-distro/installed-rootfs"
            [ -d "${'$'}ROOTFS_BASE" ] || ROOTFS_BASE="/data/data/com.termux/files/usr/var/lib/proot-distro/installed-rootfs"
            DISTROS=""
            if [ -d "${'$'}ROOTFS_BASE" ]; then
              for d in "${'$'}ROOTFS_BASE"/*; do
                if [ -d "${'$'}d" ]; then
                  b=$(basename "${'$'}d")
                  DISTROS="${'$'}{DISTROS:+${'$'}DISTROS,}${'$'}b"
                fi
              done
            fi
            if [ -f /etc/os-release ]; then
              if grep -qi 'id=debian' /etc/os-release 2>/dev/null; then
                case ",${'$'}DISTROS," in *,debian,*) ;; *) DISTROS="${'$'}{DISTROS:+${'$'}DISTROS,}debian" ;; esac
              fi
              if grep -qi 'id=ubuntu' /etc/os-release 2>/dev/null; then
                case ",${'$'}DISTROS," in *,ubuntu,*) ;; *) DISTROS="${'$'}{DISTROS:+${'$'}DISTROS,}ubuntu" ;; esac
              fi
            fi
            echo "NEXA_DISTROS=${'$'}DISTROS"

            find_bin() {
              KEY="${'$'}1"
              BNAME="${'$'}2"
              if [ "${'$'}KEY" = "AGY" ]; then
                # 1) agyd di Termux
                AGYD_P=$(command -v agyd 2>/dev/null || true)
                if [ -z "${'$'}AGYD_P" ]; then
                  for C in "${'$'}HOME/agyd" "${'$'}HOME/bin/agyd" "${'$'}HOME/.local/bin/agyd" "/data/data/com.termux/files/usr/bin/agyd"; do
                    if [ -f "${'$'}C" ]; then AGYD_P="${'$'}C"; break; fi
                  done
                fi
                if [ -n "${'$'}AGYD_P" ]; then
                  echo "AGY_FOUND=debian:${'$'}AGYD_P"
                  return 0
                fi
              fi

              # 2) di dalam distro debian
              R="${'$'}ROOTFS_BASE/debian"
              if [ -d "${'$'}R" ]; then
                for SUB in root/.antigravity/bin root/.agy/bin root/.opencode/bin root/.local/bin root/.bun/bin root/.npm-global/bin root/bin usr/local/bin usr/bin bin; do
                  if [ -f "${'$'}R/${'$'}SUB/${'$'}BNAME" ] || [ -L "${'$'}R/${'$'}SUB/${'$'}BNAME" ]; then
                    if ! grep -q "agy-termux" "${'$'}R/${'$'}SUB/${'$'}BNAME" 2>/dev/null; then
                      echo "${'$'}{KEY}_FOUND=debian:/${'$'}SUB/${'$'}BNAME"
                      return 0
                    fi
                  fi
                done
                if command -v proot-distro >/dev/null 2>&1; then
                  IN_P=$(proot-distro login debian --shared-tmp -- env PATH="/root/.antigravity/bin:/root/.agy/bin:/root/.opencode/bin:/root/.local/bin:/root/.bun/bin:/root/.npm-global/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin" which "${'$'}BNAME" 2>/dev/null | head -n 1 || true)
                  if [ -n "${'$'}IN_P" ]; then
                    case "${'$'}IN_P" in
                      /data/data/com.termux*) ;;
                      *)
                        echo "${'$'}{KEY}_FOUND=debian:${'$'}IN_P"
                        return 0
                        ;;
                    esac
                  fi
                fi
              fi

              # 3) Khusus agy: cek agy langsung di Termux (OpenCode wajib di Debian)
              if [ "${'$'}KEY" = "AGY" ]; then
                P=$(command -v "${'$'}BNAME" 2>/dev/null || true)
                if [ -n "${'$'}P" ]; then
                  echo "AGY_FOUND=termux:${'$'}P"
                  return 0
                fi
              fi
            }

            find_bin AGY agy
            find_bin OC opencode
            P_PROOT=$(command -v proot-distro 2>/dev/null || true)
            [ -n "${'$'}P_PROOT" ] && echo "PROOT_FOUND=termux:${'$'}P_PROOT"
        """.trimIndent()

        return try {
            val payload = mapAdapter.toJson(
                mapOf(
                    "args" to listOf("sh", "-c", probeScript),
                    "cwd" to "",
                    "timeoutSec" to 12
                )
            )
            val req = Request.Builder()
                .url("${baseUrl(port)}/exec")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return initial
                val parsed = runCatching { mapAdapter.fromJson(resp.body?.string().orEmpty()) }.getOrNull().orEmpty()
                val stdout = (parsed["stdout"] as? String).orEmpty()
                if (stdout.isBlank()) return initial

                var distros = initial.installedDistros
                var agyProbe = initial.agy
                var ocProbe = initial.opencode
                var prootProbe = initial.prootDistro

                stdout.lineSequence().forEach { rawLine ->
                    val line = rawLine.trim()
                    when {
                        line.startsWith("NEXA_DISTROS=") -> {
                            val csv = line.removePrefix("NEXA_DISTROS=").trim()
                            if (csv.isNotBlank()) {
                                distros = (distros + csv.split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }).distinct()
                            }
                        }
                        line.startsWith("AGY_FOUND=") -> {
                            val spec = line.removePrefix("AGY_FOUND=").trim()
                            val envName = spec.substringBefore(":")
                            val binPath = spec.substringAfter(":")
                            agyProbe = BridgeRuntimeProbe(
                                installed = true,
                                path = binPath,
                                version = if (envName == "termux") "Termux ($binPath)" else "proot-distro $envName ($binPath)",
                                distro = envName,
                                authenticated = true
                            )
                        }
                        line.startsWith("OC_FOUND=") -> {
                            val spec = line.removePrefix("OC_FOUND=").trim()
                            val envName = spec.substringBefore(":")
                            val binPath = spec.substringAfter(":")
                            ocProbe = BridgeRuntimeProbe(
                                installed = true,
                                path = binPath,
                                version = if (envName == "termux") "Termux ($binPath)" else "proot-distro $envName ($binPath)",
                                distro = envName,
                                authenticated = true
                            )
                        }
                        line.startsWith("PROOT_FOUND=") -> {
                            val spec = line.removePrefix("PROOT_FOUND=").trim()
                            val binPath = spec.substringAfter(":")
                            prootProbe = BridgeRuntimeProbe(
                                installed = true,
                                path = binPath,
                                version = "installed",
                                distro = "termux",
                                authenticated = true
                            )
                        }
                    }
                }
                if (distros.isNotEmpty() && !prootProbe.installed) {
                    prootProbe = BridgeRuntimeProbe(true, "proot-distro", "installed", "termux", true)
                }
                initial.copy(
                    installedDistros = distros,
                    agy = agyProbe,
                    opencode = ocProbe,
                    prootDistro = prootProbe
                )
            }
        } catch (_: Exception) {
            initial
        }
    }

    suspend fun executeCommand(
        port: Int,
        args: List<String>,
        workingDir: String,
        timeoutSec: Int = 60,
        linuxMode: LinuxEnvironmentMode = LinuxEnvironmentMode.TERMUX_NATIVE,
        profileId: String? = null,
        agentId: String = "agent",
        agentName: String = "Agent",
        terminalSessionId: String? = null
    ): BridgeExecResult = withContext(Dispatchers.IO) {
        val cleanAgentSlug = agentId.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(12).ifBlank { "agent" }
        val resolvedSessionId = terminalSessionId?.takeIf { it.isNotBlank() }
            ?: "term_${cleanAgentSlug}_${UUID.randomUUID().toString().take(6)}"
        val displayCmd = args.joinToString(" ").take(180)
        val effectiveArgs = buildRuntimeAwareArgs(args, linuxMode)
        val validation = WorkspacePathGuard.validateCommandArguments(effectiveArgs)
        if (validation.isFailure) {
            return@withContext BridgeExecResult(
                success = false,
                exitCode = -1,
                stdout = "",
                stderr = validation.exceptionOrNull()?.message ?: "Invalid command arguments",
                durationMs = 0L,
                errorMessage = "Blocked by argument validation",
                terminalSessionId = resolvedSessionId,
                agentId = agentId,
                agentName = agentName
            )
        }

        // Prevent [Errno 13] Permission denied when workingDir is inside Android app-private sandbox
        val termuxAccessibleCwd = if (
            workingDir.startsWith("/data/data/com.aistudio.") ||
            workingDir.startsWith("/data/user/")
        ) {
            ""
        } else {
            workingDir
        }

        val start = System.currentTimeMillis()
        val runningRecord = AgentTerminalSessionRecord(
            terminalSessionId = resolvedSessionId,
            agentId = agentId,
            agentName = agentName,
            command = displayCmd,
            cwd = workingDir,
            isRunning = true,
            startedAt = start
        )
        _terminalSessions.update { listOf(runningRecord) + it.filterNot { r -> r.terminalSessionId == resolvedSessionId }.take(40) }

        val token = secretManager.getOrCreateBridgeToken()
        val payloadMap = mutableMapOf<String, Any>(
            "args" to effectiveArgs,
            "cwd" to termuxAccessibleCwd,
            "timeoutSec" to timeoutSec.coerceIn(1, 180),
            "sessionId" to resolvedSessionId,
            "agentId" to agentId,
            "agentName" to agentName
        )
        val payload = mapAdapter.toJson(payloadMap)
        val request = Request.Builder()
            .url("${baseUrl(port)}/exec")
            .header("Authorization", "Bearer $token")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        val callTimeoutSec = timeoutSec.coerceIn(1, 180)
        val execClient = client.newBuilder()
            .readTimeout((callTimeoutSec + 10).toLong(), TimeUnit.SECONDS)
            .callTimeout((callTimeoutSec + 15).toLong(), TimeUnit.SECONDS)
            .build()

        try {
            execClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                val parsed = runCatching { mapAdapter.fromJson(bodyStr) }.getOrNull().orEmpty()
                if (!response.isSuccessful) {
                    val errText = (parsed["error"] as? String) ?: "HTTP ${response.code}"
                    val dur = System.currentTimeMillis() - start
                    updateSessionRecord(resolvedSessionId, isRunning = false, exitCode = -1, stdout = "", stderr = errText, durationMs = dur)
                    return@withContext BridgeExecResult(
                        success = false,
                        exitCode = -1,
                        stdout = "",
                        stderr = errText,
                        durationMs = dur,
                        errorMessage = "Bridge execution error (${response.code})",
                        terminalSessionId = resolvedSessionId,
                        agentId = agentId,
                        agentName = agentName
                    )
                }
                val exitCode = (parsed["exitCode"] as? Number)?.toInt() ?: -1
                val stdout = parsed["stdout"] as? String ?: ""
                val stderr = parsed["stderr"] as? String ?: ""
                val duration = (parsed["durationMs"] as? Number)?.toLong() ?: (System.currentTimeMillis() - start)
                updateSessionRecord(resolvedSessionId, isRunning = false, exitCode = exitCode, stdout = stdout, stderr = stderr, durationMs = duration)
                BridgeExecResult(
                    success = exitCode == 0,
                    exitCode = exitCode,
                    stdout = stdout,
                    stderr = stderr,
                    durationMs = duration,
                    terminalSessionId = resolvedSessionId,
                    agentId = agentId,
                    agentName = agentName
                )
            }
        } catch (e: Exception) {
            val dur = System.currentTimeMillis() - start
            val errText = "Termux loopback bridge offline at 127.0.0.1:$port (${e.message}). Start bridge in Termux to run CLI commands."
            updateSessionRecord(resolvedSessionId, isRunning = false, exitCode = -1, stdout = "", stderr = errText, durationMs = dur)
            BridgeExecResult(
                success = false,
                exitCode = -1,
                stdout = "",
                stderr = errText,
                durationMs = dur,
                errorMessage = "Bridge unreachable",
                terminalSessionId = resolvedSessionId,
                agentId = agentId,
                agentName = agentName
            )
        }
    }

    private fun updateSessionRecord(
        terminalSessionId: String,
        isRunning: Boolean,
        exitCode: Int,
        stdout: String,
        stderr: String,
        durationMs: Long
    ) {
        _terminalSessions.update { current ->
            current.map { rec ->
                if (rec.terminalSessionId == terminalSessionId) {
                    rec.copy(
                        isRunning = isRunning,
                        exitCode = exitCode,
                        stdout = stdout,
                        stderr = stderr,
                        durationMs = durationMs
                    )
                } else {
                    rec
                }
            }
        }
    }

    suspend fun stopTerminalSession(port: Int, terminalSessionId: String): Boolean = withContext(Dispatchers.IO) {
        val token = secretManager.getOrCreateBridgeToken()
        val payload = mapAdapter.toJson(mapOf("sessionId" to terminalSessionId))
        val request = Request.Builder()
            .url("${baseUrl(port)}/sessions/stop")
            .header("Authorization", "Bearer $token")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        try {
            client.newCall(request).execute().use { response ->
                updateSessionRecord(
                    terminalSessionId = terminalSessionId,
                    isRunning = false,
                    exitCode = 130,
                    stdout = "",
                    stderr = "Stopped terminal session $terminalSessionId",
                    durationMs = 0L
                )
                response.isSuccessful
            }
        } catch (_: Exception) {
            updateSessionRecord(
                terminalSessionId = terminalSessionId,
                isRunning = false,
                exitCode = 130,
                stdout = "",
                stderr = "Stopped terminal session $terminalSessionId",
                durationMs = 0L
            )
            false
        }
    }

    /**
     * Resolves binary paths and proot-distro routing so that:
     * 1. If `agy` or `opencode` is installed inside proot-distro `debian` (or `ubuntu`), it automatically
     *    executes inside that distro with full PATH even if the user hasn't toggled Linux mode manually.
     * 2. If `linuxMode` is `PROOT_DEBIAN` or `PROOT_UBUNTU`, it injects the extended PATH inside the distro
     *    so binaries in `/root/.local/bin`, `/root/.opencode/bin`, `/root/.antigravity/bin`, `/usr/local/bin` are always found.
     */
    private fun buildRuntimeAwareArgs(
        args: List<String>,
        linuxMode: LinuxEnvironmentMode
    ): List<String> {
        if (args.isEmpty()) return args
        val first = args.first().trim()
        val firstLower = first.lowercase()
        if (firstLower in HOST_ONLY_COMMANDS) return args

        val snap = lastHealthSnapshot
        val detectedProbe = when (firstLower) {
            "agy", "antigravity", "agyd" -> snap?.agy
            "opencode", "opencoded" -> snap?.opencode
            else -> null
        }

        val rawDetectedPath = detectedProbe?.path
            ?.substringAfterLast(":")
            ?.takeIf { it.startsWith("/") }

        // OpenCode wajib dijalankan di dalam distro debian dengan command opencode
        if (firstLower == "opencode") {
            return buildList {
                add("proot-distro")
                add("login")
                add("debian")
                add("--shared-tmp")
                add("--")
                add("env")
                add("PATH=$PROOT_INNER_PATH")
                add("opencode")
                addAll(args.drop(1))
            }
        }

        // If the detected path is a Termux host script like `agyd` or `/data/data/com.termux/files/usr/bin/agy`,
        // NEVER wrap that `/data/data/com.termux/...` path inside `proot-distro login`!
        if (rawDetectedPath != null && rawDetectedPath.endsWith("/agyd")) {
            return listOf(rawDetectedPath) + args.drop(1)
        }

        // Determine target proot-distro: either from detected binary location or from selected linuxMode
        val detectedDistro = detectedProbe?.distro?.takeIf { it != "termux" && it.isNotBlank() }
        val targetDistro = detectedDistro
            ?: linuxMode.distroId?.takeIf { detectedProbe?.distro != "termux" }
            ?: snap?.installedDistros?.firstOrNull { it == "debian" }?.takeIf {
                detectedProbe?.distro != "termux" &&
                    firstLower in setOf("agy", "antigravity", "remotion", "rea", "claude", "codex")
            }

        if (targetDistro != null) {
            val prootExec = rawDetectedPath?.takeIf { !it.startsWith("/data/data/com.termux") } ?: first
            val updatedArgs = listOf(prootExec) + args.drop(1)
            return buildList {
                add("proot-distro")
                add("login")
                add(targetDistro)
                add("--shared-tmp")
                add("--")
                add("env")
                add("PATH=$PROOT_INNER_PATH")
                addAll(updatedArgs)
            }
        }

        val hostExec = rawDetectedPath ?: first
        return listOf(hostExec) + args.drop(1)
    }

    suspend fun stopAllSessions(port: Int): BridgeStopAllResult = withContext(Dispatchers.IO) {
        val token = secretManager.getOrCreateBridgeToken()
        val request = Request.Builder()
            .url("${baseUrl(port)}/sessions/stop-all")
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody(jsonMediaType))
            .build()

        _terminalSessions.update { current ->
            current.map { rec ->
                if (rec.isRunning) {
                    rec.copy(isRunning = false, exitCode = 130, stderr = "Terminated by Stop All")
                } else {
                    rec
                }
            }
        }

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
        private val HOST_ONLY_COMMANDS = setOf("adb", "rish", "proot-distro", "pkg", "termux-reload-settings", "sh", "bash", "agyd", "opencoded")
        private const val PROOT_INNER_PATH =
            "/root/.antigravity/bin:/root/.agy/bin:/root/.opencode/bin:/root/.local/bin:/root/.bun/bin:/root/.npm-global/bin:/root/bin:/root/.cargo/bin:/root/go/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"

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
