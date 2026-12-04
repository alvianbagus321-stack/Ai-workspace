package com.example.execution.termux

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

data class TermuxEnvironmentStatus(
    val isTermuxInstalled: Boolean,
    val termuxVersionName: String?,
    val hasRunCommandPermission: Boolean,
    val devicePrimaryAbi: String,
    val isArm64: Boolean,
    val diagnosticsSummary: String
)

/**
 * Inspects real Android package & permission state for Termux external-app integration.
 * Never assumes Termux is installed or accessible without verification.
 */
class TermuxEnvironmentDetector(private val context: Context) {

    companion object {
        const val TERMUX_PACKAGE = "com.termux"
        const val TERMUX_RUN_COMMAND_ACTION = "com.termux.RUN_COMMAND"
        const val TERMUX_RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
        const val PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND"
        const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
        const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
        const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
        const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
        const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"
    }

    fun inspect(): TermuxEnvironmentStatus {
        val packageManager = context.packageManager
        val pkgInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(TERMUX_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
            }
        } catch (_: Exception) {
            null
        }

        val installed = pkgInfo != null
        val versionName = pkgInfo?.versionName
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            PERMISSION_RUN_COMMAND
        ) == PackageManager.PERMISSION_GRANTED

        val abis = Build.SUPPORTED_ABIS ?: emptyArray()
        val primaryAbi = abis.firstOrNull() ?: "unknown"
        val isArm64 = abis.any { it.equals("arm64-v8a", ignoreCase = true) }

        val diagnostics = when {
            !installed -> "Termux (com.termux) is not installed on this device. Install F-Droid or GitHub Termux build to enable local CLI execution."
            !hasPerm -> "Termux $versionName detected, but RUN_COMMAND permission is not yet granted and allow-external-apps=true must be enabled in ~/.termux/termux.properties."
            !isArm64 -> "Termux $versionName detected on $primaryAbi. Antigravity CLI Termux targets ARM64 (arm64-v8a); native compatibility on $primaryAbi is unverified."
            else -> "Termux $versionName detected on ARM64 with RUN_COMMAND permission granted. Start the loopback bridge to connect."
        }

        return TermuxEnvironmentStatus(
            isTermuxInstalled = installed,
            termuxVersionName = versionName,
            hasRunCommandPermission = hasPerm,
            devicePrimaryAbi = primaryAbi,
            isArm64 = isArm64,
            diagnosticsSummary = diagnostics
        )
    }

    /**
     * Builds a real Termux RUN_COMMAND intent using argument arrays (never shell string concatenation).
     */
    fun buildRunCommandIntent(
        executablePath: String,
        arguments: Array<String>,
        workingDirectory: String? = null,
        background: Boolean = true
    ): Intent {
        return Intent(TERMUX_RUN_COMMAND_ACTION).apply {
            setClassName(TERMUX_PACKAGE, TERMUX_RUN_COMMAND_SERVICE)
            putExtra(EXTRA_COMMAND_PATH, executablePath)
            putExtra(EXTRA_ARGUMENTS, arguments)
            if (!workingDirectory.isNullOrBlank()) {
                putExtra(EXTRA_WORKDIR, workingDirectory)
            }
            putExtra(EXTRA_BACKGROUND, background)
            putExtra(EXTRA_SESSION_ACTION, "0")
        }
    }

    fun launchTermuxApp(): Result<Unit> {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE)
            ?: return Result.failure(IllegalStateException("Termux is not installed."))
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(launchIntent) }
    }

    /**
     * Triggers ~/.nexa-bridge/start.sh inside Termux via official RUN_COMMAND intent
     * once the user has granted com.termux.permission.RUN_COMMAND and completed 1-Paste Setup.
     */
    fun startSavedBridgeViaRunCommand(): Result<Unit> = runCatching {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            PERMISSION_RUN_COMMAND
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            throw SecurityException("Grant Termux RUN_COMMAND permission first.")
        }
        val intent = buildRunCommandIntent(
            executablePath = "/data/data/com.termux/files/usr/bin/bash",
            arguments = arrayOf("/data/data/com.termux/files/home/.nexa-bridge/start.sh"),
            workingDirectory = "/data/data/com.termux/files/home",
            background = false
        )
        ContextCompat.startForegroundService(context, intent)
    }

    /**
     * Installs and starts the loopback bridge in 1 click via RUN_COMMAND if permission is granted,
     * falling back to starting ~/.nexa-bridge/start.sh or returning failure so caller can copy & open Termux.
     */
    fun setupAndStartBridgeViaRunCommand(onePasteCommand: String): Result<Unit> = runCatching {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            PERMISSION_RUN_COMMAND
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            throw SecurityException("Grant Termux RUN_COMMAND permission first.")
        }
        val intent = buildRunCommandIntent(
            executablePath = "/data/data/com.termux/files/usr/bin/bash",
            arguments = arrayOf("-c", onePasteCommand),
            workingDirectory = "/data/data/com.termux/files/home",
            background = false
        )
        ContextCompat.startForegroundService(context, intent)
    }
}
