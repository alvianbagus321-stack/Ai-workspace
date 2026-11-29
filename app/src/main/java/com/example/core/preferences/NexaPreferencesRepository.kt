package com.example.core.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.AccentTheme
import com.example.core.model.AgentPermissionPreset
import com.example.core.model.DeviceAccessMode
import com.example.core.model.ElevatedBackendMode
import com.example.core.model.LinuxEnvironmentMode
import com.example.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.nexaDataStore by preferencesDataStore(name = "nexa_agent_hub_prefs")

data class NexaSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentTheme: AccentTheme = AccentTheme.SIGNAL_EMBER,
    val liquidGlassEnabled: Boolean = true,
    val reducedMotion: Boolean = false,
    val deviceAccessMode: DeviceAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
    val agentPermissionPreset: AgentPermissionPreset = AgentPermissionPreset.ASK_PERMISSION,
    val elevatedBackendMode: ElevatedBackendMode = ElevatedBackendMode.TERMUX_STANDARD,
    val linuxEnvironmentMode: LinuxEnvironmentMode = LinuxEnvironmentMode.TERMUX_NATIVE,
    val adbHost: String = "127.0.0.1",
    val adbPort: Int = 5555,
    val bridgePort: Int = 47821,
    val maxConcurrentAgents: Int = 2,
    val accessibilityPaused: Boolean = true,
    val retainScreenshots: Boolean = false,
    val grantedStorageTreeUri: String? = null,
    val grantedStorageLabel: String? = null,
    val activeProfileId: String = "default",
    val savedProfiles: List<String> = listOf("default", "work", "personal"),
    val onboardingCompleted: Boolean = false,
    val isHydrated: Boolean = false
)

class NexaPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_THEME = stringPreferencesKey("accent_theme")
        val LIQUID_GLASS = booleanPreferencesKey("liquid_glass_enabled")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val DEVICE_ACCESS_MODE = stringPreferencesKey("device_access_mode")
        val AGENT_PERMISSION_PRESET = stringPreferencesKey("agent_permission_preset")
        val ELEVATED_BACKEND_MODE = stringPreferencesKey("elevated_backend_mode")
        val LINUX_ENVIRONMENT_MODE = stringPreferencesKey("linux_environment_mode")
        val ADB_HOST = stringPreferencesKey("adb_host")
        val ADB_PORT = intPreferencesKey("adb_port")
        val BRIDGE_PORT = intPreferencesKey("bridge_port")
        val MAX_CONCURRENT_AGENTS = intPreferencesKey("max_concurrent_agents")
        val ACCESSIBILITY_PAUSED = booleanPreferencesKey("accessibility_paused")
        val RETAIN_SCREENSHOTS = booleanPreferencesKey("retain_screenshots")
        val GRANTED_STORAGE_URI = stringPreferencesKey("granted_storage_tree_uri")
        val GRANTED_STORAGE_LABEL = stringPreferencesKey("granted_storage_label")
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val SAVED_PROFILES = stringPreferencesKey("saved_profiles")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    }

    val settingsFlow: Flow<NexaSettings> = context.nexaDataStore.data.map { prefs ->
        NexaSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.DARK,
            accentTheme = prefs[Keys.ACCENT_THEME]?.let { runCatching { AccentTheme.valueOf(it) }.getOrNull() }
                ?: AccentTheme.SIGNAL_EMBER,
            liquidGlassEnabled = prefs[Keys.LIQUID_GLASS] ?: true,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            deviceAccessMode = prefs[Keys.DEVICE_ACCESS_MODE]?.let {
                runCatching { DeviceAccessMode.valueOf(it) }.getOrNull()
            } ?: DeviceAccessMode.WORKSPACE_ONLY,
            agentPermissionPreset = prefs[Keys.AGENT_PERMISSION_PRESET]?.let {
                runCatching { AgentPermissionPreset.valueOf(it) }.getOrNull()
            } ?: AgentPermissionPreset.ASK_PERMISSION,
            elevatedBackendMode = prefs[Keys.ELEVATED_BACKEND_MODE]?.let {
                runCatching { ElevatedBackendMode.valueOf(it) }.getOrNull()
            } ?: ElevatedBackendMode.TERMUX_STANDARD,
            linuxEnvironmentMode = prefs[Keys.LINUX_ENVIRONMENT_MODE]?.let {
                runCatching { LinuxEnvironmentMode.valueOf(it) }.getOrNull()
            } ?: LinuxEnvironmentMode.TERMUX_NATIVE,
            adbHost = prefs[Keys.ADB_HOST]?.takeIf { it.isNotBlank() } ?: "127.0.0.1",
            adbPort = (prefs[Keys.ADB_PORT] ?: 5555).coerceIn(1024, 65535),
            bridgePort = prefs[Keys.BRIDGE_PORT] ?: 47821,
            maxConcurrentAgents = (prefs[Keys.MAX_CONCURRENT_AGENTS] ?: 2).coerceIn(1, 6),
            accessibilityPaused = prefs[Keys.ACCESSIBILITY_PAUSED] ?: true,
            retainScreenshots = prefs[Keys.RETAIN_SCREENSHOTS] ?: false,
            grantedStorageTreeUri = prefs[Keys.GRANTED_STORAGE_URI],
            grantedStorageLabel = prefs[Keys.GRANTED_STORAGE_LABEL],
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID]?.takeIf { it.isNotBlank() } ?: "default",
            savedProfiles = prefs[Keys.SAVED_PROFILES]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                ?.takeIf { it.isNotEmpty() }
                ?: listOf("default", "work", "personal"),
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            isHydrated = true
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.nexaDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentTheme(accent: AccentTheme) {
        context.nexaDataStore.edit { it[Keys.ACCENT_THEME] = accent.name }
    }

    suspend fun setLiquidGlassEnabled(enabled: Boolean) {
        context.nexaDataStore.edit { it[Keys.LIQUID_GLASS] = enabled }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.nexaDataStore.edit { it[Keys.REDUCED_MOTION] = enabled }
    }

    suspend fun setDeviceAccessMode(mode: DeviceAccessMode) {
        context.nexaDataStore.edit { it[Keys.DEVICE_ACCESS_MODE] = mode.name }
    }

    suspend fun setAgentPermissionPreset(preset: AgentPermissionPreset) {
        context.nexaDataStore.edit {
            it[Keys.AGENT_PERMISSION_PRESET] = preset.name
            it[Keys.DEVICE_ACCESS_MODE] = preset.alignedAccessMode.name
        }
    }

    suspend fun setElevatedBackendMode(mode: ElevatedBackendMode) {
        context.nexaDataStore.edit { it[Keys.ELEVATED_BACKEND_MODE] = mode.name }
    }

    suspend fun setLinuxEnvironmentMode(mode: LinuxEnvironmentMode) {
        context.nexaDataStore.edit { it[Keys.LINUX_ENVIRONMENT_MODE] = mode.name }
    }

    suspend fun setAdbTarget(host: String, port: Int) {
        val cleanHost = host.trim().ifBlank { "127.0.0.1" }
        context.nexaDataStore.edit {
            it[Keys.ADB_HOST] = cleanHost
            it[Keys.ADB_PORT] = port.coerceIn(1024, 65535)
        }
    }

    suspend fun setBridgePort(port: Int) {
        val safePort = port.coerceIn(1024, 65535)
        context.nexaDataStore.edit { it[Keys.BRIDGE_PORT] = safePort }
    }

    suspend fun setMaxConcurrentAgents(limit: Int) {
        context.nexaDataStore.edit { it[Keys.MAX_CONCURRENT_AGENTS] = limit.coerceIn(1, 6) }
    }

    suspend fun setAccessibilityPaused(paused: Boolean) {
        context.nexaDataStore.edit { it[Keys.ACCESSIBILITY_PAUSED] = paused }
    }

    suspend fun setRetainScreenshots(retain: Boolean) {
        context.nexaDataStore.edit { it[Keys.RETAIN_SCREENSHOTS] = retain }
    }

    suspend fun setGrantedStorageTree(uriString: String?, label: String?) {
        context.nexaDataStore.edit {
            if (uriString.isNullOrBlank()) {
                it.remove(Keys.GRANTED_STORAGE_URI)
                it.remove(Keys.GRANTED_STORAGE_LABEL)
            } else {
                it[Keys.GRANTED_STORAGE_URI] = uriString
                it[Keys.GRANTED_STORAGE_LABEL] = label ?: "External Folder"
            }
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.nexaDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setActiveProfile(profileId: String) {
        val clean = sanitizeProfileId(profileId)
        context.nexaDataStore.edit { prefs ->
            val current = prefs[Keys.SAVED_PROFILES]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?.toMutableList()
                ?: mutableListOf("default", "work", "personal")
            if (clean !in current) current.add(clean)
            prefs[Keys.SAVED_PROFILES] = current.distinct().joinToString(",")
            prefs[Keys.ACTIVE_PROFILE_ID] = clean
        }
    }

    suspend fun addProfile(profileId: String): String {
        val clean = sanitizeProfileId(profileId)
        setActiveProfile(clean)
        return clean
    }

    suspend fun removeProfile(profileId: String) {
        val clean = sanitizeProfileId(profileId)
        if (clean == "default") return
        context.nexaDataStore.edit { prefs ->
            val current = prefs[Keys.SAVED_PROFILES]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() && it != clean }
                ?.toMutableList()
                ?: mutableListOf("default")
            if ("default" !in current) current.add(0, "default")
            prefs[Keys.SAVED_PROFILES] = current.distinct().joinToString(",")
            if (prefs[Keys.ACTIVE_PROFILE_ID] == clean) {
                prefs[Keys.ACTIVE_PROFILE_ID] = "default"
            }
        }
    }

    private fun sanitizeProfileId(raw: String): String =
        raw.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "-").trim('-').take(24).ifBlank { "default" }
}
