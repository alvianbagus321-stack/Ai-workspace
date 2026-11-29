package com.example.device

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.example.execution.elevated.ElevatedBridgeManager
import com.example.execution.termux.TermuxEnvironmentDetector

data class DevicePermissionSnapshot(
    val storageFolderGranted: Boolean = false,
    val storageFolderLabel: String? = null,
    val notificationsGranted: Boolean = true,
    val notificationsRequiredByOs: Boolean = false,
    val termuxRunCommandGranted: Boolean = false,
    val shizukuApiGranted: Boolean = false,
    val accessibilityConnected: Boolean = false,
    val batteryUnrestricted: Boolean = false
)

/**
 * Inspects live Android permission & SAF persisted storage grant state
 * using strictly Play-Policy compliant APIs (SAF OpenDocumentTree, Photo Picker, runtime permissions).
 */
class DevicePermissionsManager(private val context: Context) {

    fun inspect(
        savedStorageTreeUri: String?,
        savedStorageLabel: String?,
        accessibilityConnected: Boolean
    ): DevicePermissionSnapshot {
        val persistedUris = runCatching { context.contentResolver.persistedUriPermissions }.getOrDefault(emptyList())
        val storageGranted = !savedStorageTreeUri.isNullOrBlank() && persistedUris.any { perm ->
            perm.uri.toString() == savedStorageTreeUri && perm.isReadPermission && perm.isWritePermission
        }

        val notifRequired = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val notifGranted = if (notifRequired) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val termuxGranted = ContextCompat.checkSelfPermission(
            context,
            TermuxEnvironmentDetector.PERMISSION_RUN_COMMAND
        ) == PackageManager.PERMISSION_GRANTED

        val shizukuGranted = ContextCompat.checkSelfPermission(
            context,
            ElevatedBridgeManager.SHIZUKU_PERMISSION
        ) == PackageManager.PERMISSION_GRANTED

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryUnrestricted = powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        val accessibilityGranted = accessibilityConnected || isAccessibilityServiceEnabledInSystem()

        return DevicePermissionSnapshot(
            storageFolderGranted = storageGranted,
            storageFolderLabel = if (storageGranted) savedStorageLabel ?: "Persisted Folder" else null,
            notificationsGranted = notifGranted,
            notificationsRequiredByOs = notifRequired,
            termuxRunCommandGranted = termuxGranted,
            shizukuApiGranted = shizukuGranted,
            accessibilityConnected = accessibilityGranted,
            batteryUnrestricted = batteryUnrestricted
        )
    }

    private fun isAccessibilityServiceEnabledInSystem(): Boolean {
        val expectedComponent = ComponentName(context, NexaAccessibilityService::class.java)
        val expectedFull = expectedComponent.flattenToString()
        val expectedShort = expectedComponent.flattenToShortString()

        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabledList = runCatching {
            am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).orEmpty()
        }.getOrDefault(emptyList())
        if (enabledList.any { info ->
                val svc = info.resolveInfo?.serviceInfo ?: return@any false
                svc.packageName == context.packageName && svc.name == NexaAccessibilityService::class.java.name
            }
        ) {
            return true
        }

        val enabledSetting = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull().orEmpty()
        return enabledSetting.split(':').any { entry ->
            entry.equals(expectedFull, ignoreCase = true) ||
                entry.equals(expectedShort, ignoreCase = true)
        }
    }

    fun persistSafFolderPermission(treeUri: Uri): Result<String> = runCatching {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(treeUri, flags)
        val decoded = Uri.decode(treeUri.lastPathSegment ?: treeUri.toString())
        decoded.substringAfterLast(":").ifBlank { decoded }
    }

    fun openBatteryOptimizationSettings(): Result<Unit> = runCatching {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openAppDetailsSettings(): Result<Unit> = runCatching {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
