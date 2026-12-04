package com.example.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.example.R
import com.example.core.database.CustomEndpointEntity
import com.example.core.model.AccentTheme
import com.example.core.model.AgentPermissionPreset
import com.example.core.model.ApiProviderFormat
import com.example.core.model.DeviceAccessMode
import com.example.core.model.ElevatedBackendMode
import com.example.core.model.FeasibilityMatrixItem
import com.example.core.model.FeasibilityStatus
import com.example.core.model.LinuxEnvironmentMode
import com.example.core.model.ThemeMode
import com.example.core.preferences.NexaSettings
import com.example.device.AccessibilityRuntimeState
import com.example.device.DevicePermissionSnapshot
import com.example.execution.api.EndpointTestResult
import com.example.execution.elevated.ElevatedBridgeManager
import com.example.execution.elevated.ElevatedConnectionStatus
import com.example.execution.termux.BridgeHealthResponse
import com.example.execution.termux.TermuxEnvironmentDetector
import com.example.execution.termux.TermuxEnvironmentStatus
import com.example.ui.components.BentoTile
import com.example.ui.components.DeviceAccessModeGrid
import com.example.ui.components.PrecisionHairlineDivider
import com.example.ui.components.PrecisionSectionGroup
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedCapsuleBar
import com.example.ui.components.StatusDotLabel
import com.example.ui.components.TactileGlassCapsuleScrubber
import com.example.ui.components.TactileGlassCircleButton
import com.example.ui.components.TerminalOutputBlock
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

@Composable
fun SettingsScreen(
    settings: NexaSettings,
    termuxStatus: TermuxEnvironmentStatus,
    bridgeHealth: BridgeHealthResponse,
    elevatedStatus: ElevatedConnectionStatus,
    permissionSnapshot: DevicePermissionSnapshot,
    bridgeTokenPreview: String,
    accessibilityState: AccessibilityRuntimeState,
    feasibilityMatrix: List<FeasibilityMatrixItem>,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAccentTheme: (AccentTheme) -> Unit,
    onSetLiquidGlass: (Boolean) -> Unit,
    onSetReducedMotion: (Boolean) -> Unit,
    onSetDeviceAccessMode: (DeviceAccessMode) -> Unit,
    onSetAgentPermissionPreset: (AgentPermissionPreset) -> Unit,
    onSetElevatedBackendMode: (ElevatedBackendMode) -> Unit,
    onSetLinuxEnvironmentMode: (LinuxEnvironmentMode) -> Unit,
    onSetMaxConcurrency: (Int) -> Unit,
    onToggleAccessibilityPaused: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRefreshBridge: () -> Unit,
    onRotateBridgeToken: () -> Unit,
    onLaunchTermux: () -> Unit,
    onStartSavedBridgeViaRunCommand: () -> Unit,
    onOneClickSetupLoopback: ((String) -> Unit) -> Unit = {},
    onConnectWirelessAdb: (host: String, port: Int) -> Unit,
    onPairWirelessAdb: (host: String, pairPort: Int, pairCode: String) -> Unit,
    onLaunchShizuku: () -> Unit,
    onStorageTreeGranted: (Uri) -> Unit,
    onRefreshPermissions: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenSetupWizard: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onAddProfile: (String) -> Unit,
    onRemoveProfile: (String) -> Unit,
    onGetProfileLoginCommand: (String) -> String,
    onGetBridgeSetupCommands: () -> String,
    onGetBridgeOnePasteInstaller: () -> String,
    onGetBridgeScriptSource: () -> String,
    onGetLinuxDistroSetupGuide: () -> String,
    onGetElevatedSetupGuide: () -> String,
    onGetAntigravityGuide: () -> String,
    onGetOpenCodeGuide: () -> String,
    onRequestStopAll: () -> Unit,
    customEndpoints: List<CustomEndpointEntity> = emptyList(),
    discoveredEndpointModels: Map<String, List<String>> = emptyMap(),
    testingEndpointId: String? = null,
    lastEndpointTestResult: EndpointTestResult? = null,
    onHasEndpointApiKey: (String) -> Boolean = { false },
    onGetEndpointKeyPreview: (String) -> String = { "Not set" },
    onSaveCustomEndpoint: (
        existingId: String?,
        name: String,
        providerFormat: ApiProviderFormat,
        baseUrl: String,
        defaultModel: String,
        apiKeyInput: String,
        customHeadersJson: String,
        isDefault: Boolean,
        enabled: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onDeleteCustomEndpoint: (CustomEndpointEntity) -> Unit = {},
    onSetDefaultCustomEndpoint: (String) -> Unit = {},
    onToggleCustomEndpointEnabled: (CustomEndpointEntity, Boolean) -> Unit = { _, _ -> },
    onTestCustomEndpoint: (String) -> Unit = {},
    onTestDraftCustomEndpoint: (
        existingId: String?,
        name: String,
        providerFormat: ApiProviderFormat,
        baseUrl: String,
        defaultModel: String,
        apiKeyInput: String,
        customHeadersJson: String
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onClearEndpointTestResult: () -> Unit = {},
    contentPadding: PaddingValues
) {
    val nexaColors = LocalNexaColors.current
    val clipboard = LocalClipboardManager.current

    val storageTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            onStorageTreeGranted(uri)
        }
    }

    val runtimePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onRefreshPermissions()
    }

    var showBridgeScriptDialog by remember { mutableStateOf(false) }
    var showAccessibilityDisclosure by remember { mutableStateOf(false) }
    var showRuntimeGuidesDialog by remember { mutableStateOf(false) }
    var showFeasibilityDialog by remember { mutableStateOf(false) }
    var showAdvancedModules by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.md)
    ) {
        // 1. Minimalist Top Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DENY-BY-DEFAULT SECURITY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Access & Controls",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                OutlinedButton(
                    onClick = onOpenSetupWizard,
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("settings_open_setup_wizard_button")
                ) {
                    Text("Setup Wizard", maxLines = 1)
                }
            }
        }

        // 2. Quick Agent Permission Mode (Sandboxed | Ask Permission | Full Access)
        item {
            BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Agent Permission Mode", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = settings.agentPermissionPreset.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(NexaSpacing.xs))
                    StatusDotLabel(
                        label = settings.agentPermissionPreset.shortLabel,
                        color = when (settings.agentPermissionPreset) {
                            AgentPermissionPreset.SANDBOXED -> nexaColors.success
                            AgentPermissionPreset.ASK_PERMISSION -> MaterialTheme.colorScheme.primary
                            AgentPermissionPreset.FULL_ACCESS -> nexaColors.warning
                        }
                    )
                }
                Spacer(Modifier.height(NexaSpacing.sm))
                SegmentedCapsuleBar(
                    labels = AgentPermissionPreset.entries.map { it.shortLabel },
                    selectedIndex = settings.agentPermissionPreset.ordinal,
                    onSelect = { idx -> onSetAgentPermissionPreset(AgentPermissionPreset.entries[idx]) },
                    tagPrefix = "settings_permission_preset"
                )
            }
        }

        // 3. 2x2 Tactile Bento Grid for Device Access Modes (Mode A - D)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                SectionHeader(
                    title = "Device Access Mode",
                    subtitle = "Tap to select · Long-press any card for full details"
                )
                DeviceAccessModeGrid(
                    selectedMode = settings.deviceAccessMode,
                    onSelectMode = onSetDeviceAccessMode,
                    tagPrefix = "access_mode"
                )
            }
        }

        // 4. Streamlined Termux Loopback Bridge Card (Zero duplicate action rows)
        item {
            BentoTile(highlighted = bridgeHealth.connected, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Termux Bridge", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "127.0.0.1:${settings.bridgePort} · Token $bridgeTokenPreview",
                            style = MonoCodeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusDotLabel(
                        label = if (bridgeHealth.connected) "Connected" else "Offline",
                        color = if (bridgeHealth.connected) nexaColors.success else nexaColors.warning
                    )
                }

                Spacer(Modifier.height(NexaSpacing.xs))
                Text(
                    text = if (bridgeHealth.connected) {
                        termuxStatus.diagnosticsSummary
                    } else {
                        stringResource(R.string.bridge_offline_cause)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(NexaSpacing.md))

                // 4-Column Tactile Circular Hardware Action Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HardwareActionSlot(
                        icon = Icons.Outlined.Refresh,
                        label = "Probe",
                        active = bridgeHealth.connected,
                        onClick = onRefreshBridge,
                        tag = "settings_probe_bridge"
                    )
                    HardwareActionSlot(
                        icon = Icons.Outlined.Code,
                        label = "1-Paste Setup",
                        onClick = { showBridgeScriptDialog = true },
                        tag = "inspect_bridge_script_button"
                    )
                    HardwareActionSlot(
                        icon = Icons.Outlined.Key,
                        label = "Rotate Key",
                        onClick = onRotateBridgeToken
                    )
                    HardwareActionSlot(
                        icon = Icons.Outlined.Terminal,
                        label = "CLI Guides",
                        onClick = { showRuntimeGuidesDialog = true }
                    )
                }

                Spacer(Modifier.height(NexaSpacing.sm))
                Button(
                    onClick = {
                        onOneClickSetupLoopback { script ->
                            clipboard.setText(AnnotatedString(script))
                        }
                    },
                    shape = RoundedCornerShape(NexaRadius.md),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("settings_one_click_setup_loopback_button")
                ) {
                    Icon(
                        imageVector = if (bridgeHealth.connected) Icons.Outlined.Check else Icons.Outlined.RocketLaunch,
                        contentDescription = null,
                        modifier = Modifier.size(NexaIconSize.sm)
                    )
                    Spacer(Modifier.width(NexaSpacing.xs))
                    Text(
                        if (bridgeHealth.connected) "Loopback Aktif · Re-Sync 1-Click"
                        else "1-Click Setup & Aktifkan Loopback",
                        maxLines = 1
                    )
                }

                if (termuxStatus.isTermuxInstalled) {
                    Spacer(Modifier.height(NexaSpacing.xs))
                    OutlinedButton(
                        onClick = onLaunchTermux,
                        shape = RoundedCornerShape(NexaRadius.md),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("open_termux_setup_guide_button")
                    ) {
                        Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(NexaIconSize.sm))
                        Spacer(Modifier.width(NexaSpacing.xs))
                        Text("Open Termux", maxLines = 1)
                    }
                }
            }
        }

        // 4b. Custom HTTP AI Endpoints (OpenAI, OpenRouter, DeepSeek, Groq, Anthropic, Gemini REST, Ollama)
        item {
            CustomApiEndpointsCard(
                endpoints = customEndpoints,
                discoveredEndpointModels = discoveredEndpointModels,
                testingEndpointId = testingEndpointId,
                lastTestResult = lastEndpointTestResult,
                getKeyPreview = onGetEndpointKeyPreview,
                hasApiKey = onHasEndpointApiKey,
                onSaveEndpoint = onSaveCustomEndpoint,
                onDeleteEndpoint = onDeleteCustomEndpoint,
                onSetDefaultEndpoint = onSetDefaultCustomEndpoint,
                onToggleEnabled = onToggleCustomEndpointEnabled,
                onTestEndpoint = onTestCustomEndpoint,
                onTestDraftEndpoint = onTestDraftCustomEndpoint,
                onClearTestResult = onClearEndpointTestResult
            )
        }

        // 5. Workspace & Optics (Concurrency Scrubber, Theme Mode, Accent Swatches, Core Toggles)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)) {
                SectionHeader(title = "Workspace & Appearance")

                TactileGlassCapsuleScrubber(
                    value = settings.maxConcurrentAgents,
                    minValue = 1,
                    maxValue = 6,
                    label = stringResource(R.string.max_concurrent_agents_label),
                    trailingIcon = Icons.Outlined.Memory,
                    onValueChange = onSetMaxConcurrency,
                    valueFormatter = { "${it}x" },
                    modifier = Modifier.fillMaxWidth()
                )

                SegmentedCapsuleBar(
                    labels = ThemeMode.entries.map { it.label },
                    selectedIndex = settings.themeMode.ordinal,
                    onSelect = { idx -> onSetThemeMode(ThemeMode.entries[idx]) },
                    tagPrefix = "theme_mode_tab"
                )

                AccentThemeSwatchPicker(
                    selectedTheme = settings.accentTheme,
                    onSelectTheme = onSetAccentTheme
                )

                PrecisionSectionGroup {
                    SettingsToggleRow(
                        title = "Interactive Liquid Glass",
                        subtitle = "Optical refraction, press-hold lens & scrubbable dock on floating chrome",
                        checked = settings.liquidGlassEnabled,
                        onCheckedChange = onSetLiquidGlass,
                        tag = "liquid_glass_switch"
                    )
                    PrecisionHairlineDivider()
                    SettingsToggleRow(
                        title = "Reduced Motion & Solid Fallback",
                        subtitle = "Disables springs and uses a crisp non-glass fallback surface",
                        checked = settings.reducedMotion,
                        onCheckedChange = onSetReducedMotion,
                        tag = "reduced_motion_switch"
                    )
                    PrecisionHairlineDivider()
                    SettingsToggleRow(
                        title = "Pause Accessibility UI Assist",
                        subtitle = if (accessibilityState.serviceConnected) "Service enabled · masks password & OTP fields" else "Disabled in Android Settings by default",
                        checked = accessibilityState.paused,
                        onCheckedChange = onToggleAccessibilityPaused,
                        tag = "accessibility_pause_switch"
                    )
                    PrecisionHairlineDivider()
                    TextButton(
                        onClick = { showAccessibilityDisclosure = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("open_accessibility_disclosure_button")
                    ) {
                        Icon(Icons.Outlined.AccessibilityNew, contentDescription = null, modifier = Modifier.size(NexaIconSize.sm))
                        Spacer(Modifier.width(NexaSpacing.xs))
                        Text("Accessibility Disclosure & Android Settings")
                    }
                }
            }
        }

        // 6. Collapsible Advanced System Modules (Linux Distro, Profiles, Elevated ADB/Shizuku, Permissions)
        item {
            BentoTile(
                onClick = { showAdvancedModules = !showAdvancedModules },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("toggle_advanced_modules_button")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(NexaIconSize.md)
                        )
                        Column {
                            Text(
                                text = "Advanced System & Runtime Modules",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Linux Distro · Multi-Profile Accounts · ADB / Shizuku · Storage",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        imageVector = if (showAdvancedModules) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (showAdvancedModules) "Collapse advanced modules" else "Expand advanced modules",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (showAdvancedModules) {
            item {
                LinuxDistroEnvironmentCard(
                    settings = settings,
                    bridgeHealth = bridgeHealth,
                    onSetLinuxEnvironmentMode = onSetLinuxEnvironmentMode,
                    onGetLinuxDistroSetupGuide = onGetLinuxDistroSetupGuide
                )
            }
            item {
                MultiProfileAccountsCard(
                    settings = settings,
                    isTermuxInstalled = termuxStatus.isTermuxInstalled,
                    onSelectProfile = onSelectProfile,
                    onAddProfile = onAddProfile,
                    onRemoveProfile = onRemoveProfile,
                    onGetProfileLoginCommand = onGetProfileLoginCommand,
                    onLaunchTermux = onLaunchTermux
                )
            }
            item {
                ElevatedAdbShizukuCard(
                    settings = settings,
                    elevatedStatus = elevatedStatus,
                    onSetElevatedBackend = onSetElevatedBackendMode,
                    onConnectAdb = onConnectWirelessAdb,
                    onPairAdb = onPairWirelessAdb,
                    onRequestShizukuPermission = {
                        runtimePermissionLauncher.launch(ElevatedBridgeManager.SHIZUKU_PERMISSION)
                    },
                    onLaunchShizuku = onLaunchShizuku,
                    onGetElevatedSetupGuide = onGetElevatedSetupGuide
                )
            }
            item {
                PermissionsAndStorageCard(
                    snapshot = permissionSnapshot,
                    onRequestStorageFolder = { storageTreeLauncher.launch(null) },
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            runtimePermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            onOpenAppSettings()
                        }
                    },
                    onRequestTermuxPermission = {
                        runtimePermissionLauncher.launch(TermuxEnvironmentDetector.PERMISSION_RUN_COMMAND)
                    },
                    onRequestShizukuPermission = {
                        runtimePermissionLauncher.launch(ElevatedBridgeManager.SHIZUKU_PERMISSION)
                    },
                    onOpenAccessibilityDisclosure = { showAccessibilityDisclosure = true },
                    onOpenBatterySettings = onOpenBatterySettings,
                    onOpenAppSettings = onOpenAppSettings
                )
            }
        }

        // 7. Bottom Utility & Emergency Stop All Bar (Cleared above bottom dock via dockClearance padding)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                OutlinedButton(
                    onClick = { showFeasibilityDialog = true },
                    shape = RoundedCornerShape(NexaRadius.md),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("open_feasibility_matrix_button")
                ) {
                    Text("Compatibility Matrix", maxLines = 1)
                }
                Button(
                    onClick = onRequestStopAll,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = nexaColors.danger,
                        contentColor = nexaColors.onDanger
                    ),
                    shape = RoundedCornerShape(NexaRadius.md),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("settings_stop_all_button")
                ) {
                    Icon(Icons.Outlined.StopCircle, contentDescription = null, modifier = Modifier.size(NexaIconSize.sm))
                    Spacer(Modifier.width(NexaSpacing.xs))
                    Text(stringResource(R.string.action_stop_all), maxLines = 1)
                }
            }
        }
    }

    if (showBridgeScriptDialog) {
        val onePasteInstaller = remember(settings.bridgePort, bridgeTokenPreview) { onGetBridgeOnePasteInstaller() }
        val setupCommands = remember(settings.bridgePort, bridgeTokenPreview) { onGetBridgeSetupCommands() }
        val scriptSource = remember { onGetBridgeScriptSource() }
        var copiedOnePaste by remember { mutableStateOf(false) }
        var copiedRestart by remember { mutableStateOf(false) }
        var showManualInspection by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showBridgeScriptDialog = false },
            title = { Text("Termux Loopback Bridge Guide") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                ) {
                    Text(
                        text = "Connect Nexa Agent Hub to Termux locally on 127.0.0.1:${settings.bridgePort} (no cloud relay, shell=False):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PrecisionSectionGroup {
                        Column(
                            modifier = Modifier.padding(NexaSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(NexaSpacing.xsPlus)
                        ) {
                            Text("1. Install Termux (F-Droid / GitHub build).", style = MaterialTheme.typography.bodySmall)
                            Text("2. Tap 'Copy 1-Paste Full Setup' below, paste into Termux, and press Enter.", style = MaterialTheme.typography.bodySmall)
                            Text("3. Return here and tap 'Probe Now' to verify connection.", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(onePasteInstaller))
                            copiedOnePaste = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("copy_one_paste_bridge_button")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(NexaSpacing.xsPlus))
                        Text(
                            if (copiedOnePaste) {
                                "Copied! (${onePasteInstaller.length} chars · Paste in Termux)"
                            } else {
                                "Copy 1-Paste Setup (${onePasteInstaller.length} chars · Gboard Safe)"
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                    ) {
                        if (termuxStatus.isTermuxInstalled) {
                            OutlinedButton(
                                onClick = onLaunchTermux,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            ) {
                                Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                                Spacer(Modifier.width(NexaSpacing.xxs))
                                Text("Open Termux", maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = onRefreshBridge,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                            Spacer(Modifier.width(NexaSpacing.xxs))
                            Text(if (bridgeHealth.connected) "Connected" else "Probe Now", maxLines = 1)
                        }
                    }

                    if (termuxStatus.isTermuxInstalled && termuxStatus.hasRunCommandPermission && !bridgeHealth.connected) {
                        OutlinedButton(
                            onClick = onStartSavedBridgeViaRunCommand,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        ) {
                            Icon(Icons.Outlined.Terminal, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                            Spacer(Modifier.width(NexaSpacing.xsPlus))
                            Text("Start Saved Bridge via RUN_COMMAND")
                        }
                    }

                    TerminalOutputBlock(
                        title = "Quick Start Command",
                        stdout = "bash ~/.nexa-bridge/start.sh"
                    )
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString("bash ~/.nexa-bridge/start.sh"))
                            copiedRestart = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(NexaSpacing.xsPlus))
                        Text(if (copiedRestart) "Copied Quick Start Command" else "Copy Quick Start Command")
                    }

                    TextButton(
                        onClick = { showManualInspection = !showManualInspection },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    ) {
                        Text(if (showManualInspection) "Hide Full Script" else "Inspect Full Script & Manual Commands")
                    }

                    if (showManualInspection) {
                        TerminalOutputBlock(title = "Manual Setup Commands", stdout = setupCommands)
                        TerminalOutputBlock(title = "~/.nexa-bridge/nexa_termux_bridge.py", stdout = scriptSource)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showBridgeScriptDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) { Text("Done") }
            }
        )
    }

    if (showAccessibilityDisclosure) {
        AlertDialog(
            onDismissRequest = { showAccessibilityDisclosure = false },
            title = { Text("Accessibility Service Disclosure") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xsPlus)) {
                    Text(
                        "Review what 'Nexa Agent Hub Device Assistant' can do before enabling it in Android Settings:",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text("• Inspects accessible UI labels and hierarchy ONLY during an active user-authorized task.", style = MaterialTheme.typography.bodySmall)
                    Text("• Performs semantic taps, scrolling, and Back navigation only when approved.", style = MaterialTheme.typography.bodySmall)
                    Text("• Starts PAUSED by default and masks password, PIN, and OTP fields.", style = MaterialTheme.typography.bodySmall)
                    Text("• Never collects screen content in the background.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAccessibilityDisclosure = false
                        onOpenAccessibilitySettings()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) { Text("Open Android Settings") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAccessibilityDisclosure = false },
                    modifier = Modifier.defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) { Text("Cancel") }
            }
        )
    }

    if (showRuntimeGuidesDialog) {
        val agyGuide = remember { onGetAntigravityGuide() }
        val ocGuide = remember { onGetOpenCodeGuide() }
        AlertDialog(
            onDismissRequest = { showRuntimeGuidesDialog = false },
            title = { Text("CLI Runtime Guides") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                ) {
                    TerminalOutputBlock(title = "Antigravity CLI (ARM64 Termux)", stdout = agyGuide)
                    OutlinedButton(
                        onClick = { clipboard.setText(AnnotatedString(agyGuide)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(NexaSpacing.xsPlus))
                        Text("Copy Antigravity Setup")
                    }
                    TerminalOutputBlock(title = "OpenCode (No Forced Login)", stdout = ocGuide)
                    OutlinedButton(
                        onClick = { clipboard.setText(AnnotatedString(ocGuide)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(NexaSpacing.xsPlus))
                        Text("Copy OpenCode Setup")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showRuntimeGuidesDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) { Text("Close") }
            }
        )
    }

    // Grouped & Expandable Compatibility & Feasibility Matrix Dialog (No wall of text or rainbow badge spam)
    if (showFeasibilityDialog) {
        var expandedCapabilities by remember { mutableStateOf(setOf<String>()) }
        val grouped = remember(feasibilityMatrix) {
            listOf(
                "Action Required / Blocked" to feasibilityMatrix.filter {
                    it.status == FeasibilityStatus.BLOCKED_PERMISSION ||
                        it.status == FeasibilityStatus.PARTIAL ||
                        it.status == FeasibilityStatus.DENIED_BY_USER
                },
                "Verified & Ready" to feasibilityMatrix.filter {
                    it.status == FeasibilityStatus.SUPPORTED_VERIFIED
                },
                "Supported (Untested on Device)" to feasibilityMatrix.filter {
                    it.status == FeasibilityStatus.SUPPORTED_UNTESTED_ON_DEVICE
                },
                "Unsupported" to feasibilityMatrix.filter {
                    it.status == FeasibilityStatus.UNSUPPORTED
                }
            ).filter { it.second.isNotEmpty() }
        }

        val verifiedCount = feasibilityMatrix.count { it.status == FeasibilityStatus.SUPPORTED_VERIFIED }
        val actionCount = feasibilityMatrix.count {
            it.status == FeasibilityStatus.BLOCKED_PERMISSION || it.status == FeasibilityStatus.PARTIAL
        }

        AlertDialog(
            onDismissRequest = { showFeasibilityDialog = false },
            title = { Text(stringResource(R.string.compatibility_matrix_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                ) {
                    Text(
                        text = "$verifiedCount verified · $actionCount need setup · Tap any row to expand details & fallback.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    grouped.forEach { (groupTitle, itemsInGroup) ->
                        Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xxs)) {
                            Text(
                                text = "${groupTitle.uppercase()} (${itemsInGroup.size})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            PrecisionSectionGroup {
                                itemsInGroup.forEachIndexed { idx, item ->
                                    if (idx > 0) PrecisionHairlineDivider()
                                    val isExpanded = expandedCapabilities.contains(item.capability)
                                    val dotColor = when (item.status) {
                                        FeasibilityStatus.SUPPORTED_VERIFIED -> nexaColors.success
                                        FeasibilityStatus.BLOCKED_PERMISSION, FeasibilityStatus.PARTIAL -> nexaColors.warning
                                        FeasibilityStatus.SUPPORTED_UNTESTED_ON_DEVICE -> nexaColors.info
                                        FeasibilityStatus.UNSUPPORTED, FeasibilityStatus.DENIED_BY_USER -> nexaColors.danger
                                    }

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                            .clickable {
                                                expandedCapabilities = if (isExpanded) {
                                                    expandedCapabilities - item.capability
                                                } else {
                                                    expandedCapabilities + item.capability
                                                }
                                            }
                                            .padding(horizontal = NexaSpacing.sm, vertical = NexaSpacing.sm),
                                        verticalArrangement = Arrangement.spacedBy(NexaSpacing.xxs)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = item.capability,
                                                style = MaterialTheme.typography.titleSmall,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(Modifier.width(NexaSpacing.xs))
                                            StatusDotLabel(
                                                label = item.status.label,
                                                color = dotColor
                                            )
                                            Icon(
                                                imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                                contentDescription = if (isExpanded) "Collapse details" else "Expand details",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .padding(start = NexaSpacing.xxs)
                                                    .size(NexaIconSize.sm)
                                            )
                                        }

                                        AnimatedVisibility(visible = isExpanded) {
                                            Column(
                                                modifier = Modifier.padding(top = NexaSpacing.xs),
                                                verticalArrangement = Arrangement.spacedBy(NexaSpacing.xxs)
                                            ) {
                                                Text(
                                                    text = item.details,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = "Fallback: ${item.fallbackStrategy}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showFeasibilityDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) { Text("Close") }
            }
        )
    }
}

@Composable
private fun HardwareActionSlot(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    active: Boolean = false,
    tag: String? = null
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.xsPlus)
    ) {
        TactileGlassCircleButton(
            icon = icon,
            contentDescription = label,
            onClick = onClick,
            active = active,
            size = NexaTouchTarget.heroButtonHeight,
            modifier = if (tag != null) Modifier.testTag(tag) else Modifier
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.sm),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(NexaSpacing.xs))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}
