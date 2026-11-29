package com.example.execution.elevated

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.execution.termux.BridgeExecResult
import com.example.execution.termux.BridgeHealthResponse
import com.example.execution.termux.TermuxBridgeClient

data class ElevatedConnectionStatus(
    val shizukuInstalled: Boolean = false,
    val shizukuVersionName: String? = null,
    val shizukuPermissionGranted: Boolean = false,
    val shizukuBinderReachable: Boolean = false,
    val shizukuRishInstalled: Boolean = false,
    val adbInstalledInTermux: Boolean = false,
    val adbVersion: String? = null,
    val adbConnectedDevices: List<String> = emptyList(),
    val summary: String = "Not probed yet"
)

/**
 * Real detector and controller for elevated Android execution bridges:
 * 1. Termux Wireless ADB (`android-tools` / `adb connect` & `adb shell`) over authenticated Termux loopback bridge.
 * 2. Shizuku (`moe.shizuku.privileged.api` + `rish` shell) for privileged shell operations without root.
 *
 * Every elevated shell execution remains gated behind explicit Tier 3 user approval in DeviceToolBroker.
 */
class ElevatedBridgeManager(
    private val context: Context,
    private val termuxBridgeClient: TermuxBridgeClient
) {
    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val SHIZUKU_PERMISSION = "moe.shizuku.manager.permission.API_V23"
        private const val SHIZUKU_PROVIDER_AUTHORITY = "moe.shizuku.privileged.api.shizuku"
    }

    suspend fun inspectStatus(
        bridgePort: Int,
        bridgeHealth: BridgeHealthResponse,
        workingDir: String
    ): ElevatedConnectionStatus {
        val pkgInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            }
        } catch (_: Exception) {
            null
        }

        val shizukuInstalled = pkgInfo != null
        val shizukuVersion = pkgInfo?.versionName
        val shizukuPermGranted = ContextCompat.checkSelfPermission(
            context,
            SHIZUKU_PERMISSION
        ) == PackageManager.PERMISSION_GRANTED

        // Non-blocking check whether Shizuku content provider is reachable
        val binderReachable = if (shizukuInstalled) {
            runCatching {
                val client = context.contentResolver.acquireUnstableContentProviderClient(SHIZUKU_PROVIDER_AUTHORITY)
                val alive = client != null
                client?.close()
                alive
            }.getOrDefault(false)
        } else false

        val adbInstalled = bridgeHealth.connected && bridgeHealth.adb.installed
        val rishInstalled = bridgeHealth.connected && bridgeHealth.rish.installed

        val connectedDevices = if (adbInstalled) {
            val res = termuxBridgeClient.executeCommand(bridgePort, listOf("adb", "devices"), workingDir, timeoutSec = 8)
            if (res.success) parseAdbDevices(res.stdout) else emptyList()
        } else {
            emptyList()
        }

        val summary = buildString {
            append(
                if (shizukuInstalled) {
                    "Shizuku ${shizukuVersion ?: ""} (${if (shizukuPermGranted) "API granted" else "permission needed"}" +
                        "${if (rishInstalled) ", rish ready" else ""})"
                } else {
                    "Shizuku not installed"
                }
            )
            append(" · ")
            append(
                when {
                    !bridgeHealth.connected -> "Termux bridge offline"
                    !adbInstalled -> "ADB not installed (`pkg install android-tools`)"
                    connectedDevices.isEmpty() -> "ADB ready (no active wireless target)"
                    else -> "ADB connected (${connectedDevices.joinToString(", ")})"
                }
            )
        }

        return ElevatedConnectionStatus(
            shizukuInstalled = shizukuInstalled,
            shizukuVersionName = shizukuVersion,
            shizukuPermissionGranted = shizukuPermGranted,
            shizukuBinderReachable = binderReachable,
            shizukuRishInstalled = rishInstalled,
            adbInstalledInTermux = adbInstalled,
            adbVersion = bridgeHealth.adb.version,
            adbConnectedDevices = connectedDevices,
            summary = summary
        )
    }

    suspend fun connectWirelessAdb(
        bridgePort: Int,
        host: String,
        port: Int,
        workingDir: String
    ): BridgeExecResult {
        val safeHost = host.trim().ifBlank { "127.0.0.1" }
        val safePort = port.coerceIn(1024, 65535)
        return termuxBridgeClient.executeCommand(
            port = bridgePort,
            args = listOf("adb", "connect", "$safeHost:$safePort"),
            workingDir = workingDir,
            timeoutSec = 15
        )
    }

    suspend fun pairWirelessAdb(
        bridgePort: Int,
        host: String,
        pairPort: Int,
        pairCode: String,
        workingDir: String
    ): BridgeExecResult {
        val safeHost = host.trim().ifBlank { "127.0.0.1" }
        val safePort = pairPort.coerceIn(1024, 65535)
        val cleanCode = pairCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            return BridgeExecResult(
                success = false,
                exitCode = -1,
                stdout = "",
                stderr = "Android Wireless Debugging pairing code must be 6 digits.",
                durationMs = 0L
            )
        }
        return termuxBridgeClient.executeCommand(
            port = bridgePort,
            args = listOf("adb", "pair", "$safeHost:$safePort", cleanCode),
            workingDir = workingDir,
            timeoutSec = 20
        )
    }

    suspend fun probeAdbDevices(bridgePort: Int, workingDir: String): BridgeExecResult {
        return termuxBridgeClient.executeCommand(
            port = bridgePort,
            args = listOf("adb", "devices"),
            workingDir = workingDir,
            timeoutSec = 10
        )
    }

    suspend fun runAdbShellArgs(
        bridgePort: Int,
        shellArgs: List<String>,
        workingDir: String
    ): BridgeExecResult {
        val fullArgs = listOf("adb", "shell") + shellArgs
        return termuxBridgeClient.executeCommand(bridgePort, fullArgs, workingDir, timeoutSec = 30)
    }

    suspend fun runShizukuRishArgs(
        bridgePort: Int,
        shellArgs: List<String>,
        workingDir: String
    ): BridgeExecResult {
        val fullArgs = listOf("rish", "-c", shellArgs.joinToString(" "))
        return termuxBridgeClient.executeCommand(bridgePort, fullArgs, workingDir, timeoutSec = 30)
    }

    fun launchShizukuApp(): Result<Unit> {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
            ?: return Result.failure(IllegalStateException("Shizuku Manager (moe.shizuku.privileged.api) is not installed."))
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(launchIntent) }
    }

    fun getElevatedSetupGuide(): String = """
        # Option 1: Termux Wireless ADB (Android 11+ Local Loopback ADB)
        pkg update -y && pkg install -y android-tools
        # Enable Developer Options -> Wireless Debugging -> Pair device with pairing code:
        adb pair 127.0.0.1:<PAIR_PORT> <6_DIGIT_CODE>
        adb connect 127.0.0.1:<CONNECT_PORT>
        adb devices

        # Option 2: Shizuku Privileged Shell (rish) inside Termux
        # 1. Start Shizuku Manager via Wireless Debugging.
        # 2. In Shizuku Manager -> "Use Shizuku in terminal apps" -> Export `rish` and `rish_shizuku.dex`.
        # 3. Copy both files into Termux `${'$'}PREFIX/bin/` and chmod +x `${'$'}PREFIX/bin/rish`.
        # 4. Set `RISH_APPLICATION_ID=com.termux` in ~/.bashrc and test with:
        rish -c "id"
    """.trimIndent()

    private fun parseAdbDevices(stdout: String): List<String> {
        return stdout.lines()
            .drop(1)
            .map { it.trim() }
            .filter { it.isNotBlank() && it.contains("\tdevice") }
            .map { it.substringBefore("\t").trim() }
    }
}
