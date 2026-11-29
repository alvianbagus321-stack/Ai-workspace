package com.example.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.example.core.security.WorkspacePathGuard

/**
 * Permission-compliant Android Intent controller for launching installed apps,
 * opening validated HTTP/HTTPS URLs, opening Android Accessibility Settings, and sharing.
 */
class AndroidIntentController(private val context: Context) {

    fun launchApp(packageName: String): Result<String> {
        val trimmed = packageName.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Package name cannot be blank."))
        }
        val intent = context.packageManager.getLaunchIntentForPackage(trimmed)
            ?: return Result.failure(IllegalStateException("App '$trimmed' is not installed or has no launcher activity."))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            "Launched package '$trimmed' via Android launcher intent."
        }
    }

    fun launchCalculator(): Result<String> {
        val candidates = listOf(
            "com.google.android.calculator",
            "com.android.calculator2",
            "com.sec.android.app.popupcalculator"
        )
        for (pkg in candidates) {
            val res = launchApp(pkg)
            if (res.isSuccess) return res
        }
        return Result.failure(IllegalStateException("No compatible Calculator package found on this device."))
    }

    fun openUrl(url: String): Result<String> {
        if (!WorkspacePathGuard.isSafeWebUrl(url)) {
            return Result.failure(SecurityException("Only http:// and https:// URLs are permitted."))
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            "Opened URL via Android Intent: ${url.trim()}"
        }
    }

    fun openAccessibilitySettings(): Result<Unit> {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }
    }

    fun shareText(title: String, body: String): Result<Unit> {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        val chooser = Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(chooser) }
    }
}
