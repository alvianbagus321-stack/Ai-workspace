package com.example.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Visibility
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.AccentTheme
import com.example.core.model.DeviceAccessMode
import com.example.core.model.ElevatedBackendMode
import com.example.core.model.FeasibilityMatrixItem
import com.example.core.model.LinuxEnvironmentMode
import com.example.core.model.ThemeMode
import com.example.core.preferences.NexaSettings
import com.example.device.AccessibilityRuntimeState
import com.example.device.DevicePermissionSnapshot
import com.example.execution.elevated.ElevatedBridgeManager
import com.example.execution.elevated.ElevatedConnectionStatus
import com.example.execution.termux.BridgeHealthResponse
import com.example.execution.termux.TermuxEnvironmentDetector
import com.example.execution.termux.TermuxEnvironmentStatus
import com.example.ui.components.BentoTile
import com.example.ui.components.FeasibilityBadge
import com.example.ui.components.PrecisionHairlineDivider
import com.example.ui.components.PrecisionSectionGroup
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedCapsuleBar
import com.example.ui.components.StatusDotLabel
import com.example.ui.components.TactileGlassCapsuleScrubber
import com.example.ui.components.TactileGlassCircleButton
import com.example.ui.components.TerminalOutputBlock
import com.example.ui.theme.LocalNexaColors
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
    onSetElevatedBackendMode: (ElevatedBackendMode) -> Unit,
    onSetLinuxEnvironmentMode: (LinuxEnvironmentMode) -> Unit,
    onSetMaxConcurrency: (Int) -> Unit,
    onToggleAccessibilityPaused: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRefreshBridge: () -> Unit,
    onRotateBridgeToken: () -> Unit,
    onLaunchTermux: () -> Unit,
    onConnectWirelessAdb: (host: String, port: Int) -> Unit,
    onPairWirelessAdb: (host: String, pairPort: Int, pairCode: String) -> Unit,
    onLaunchShizuku: () -> Unit,
    onStorageTreeGranted: (Uri) -> Unit,
    onRefreshPermissions: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onGetBridgeSetupCommands: () -> String,
    onGetBridgeScriptSource: () -> String,
    onGetLinuxDistroSetupGuide: () -> String,
    onGetElevatedSetupGuide: () -> String,
    onGetAntigravityGuide: () -> String,
    onGetOpenCodeGuide: () -> String,
    onRequestStopAll: () -> Unit,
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.lg)
    ) {
        item {
            Column {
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
        }

        // 1. 2x2 Tactile Bento Grid for Device Access Modes (Mode A - D)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                SectionHeader(
                    title = "Device Access Mode",
                    subtitle = "Tier 3 destructive actions always require per-action approval"
                )
                val modes = DeviceAccessMode.entries.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)) {
                    modes.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                        ) {
                            pair.forEach { mode ->
                                val selected = settings.deviceAccessMode == mode
                                val icon = when (mode) {
                                    DeviceAccessMode.WORKSPACE_ONLY -> Icons.Outlined.FolderOpen
                                    DeviceAccessMode.DEVICE_OBSERVER -> Icons.Outlined.Visibility
                                    DeviceAccessMode.ASSISTED_DEVICE_CONTROL -> Icons.Outlined.Shield
                                    DeviceAccessMode.USER_APPROVED_AUTOMATION -> Icons.Outlined.TouchApp
                                }
                                BentoTile(
                                    highlighted = selected,
                                    accentBorder = if (selected) MaterialTheme.colorScheme.primary else null,
                                    onClick = { onSetDeviceAccessMode(mode) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("access_mode_${mode.name}")
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (selected) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = null,
                                                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(NexaIconSize.sm)
                                            )
                                        }
                                        Text(
                                            text = mode.code,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.height(NexaSpacing.sm))
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = mode.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Termux Loopback Bridge Hardware Module (Circular Tactile Action Deck)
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
                            text = "127.0.0.1:${settings.bridgePort} · Keystore Bearer",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusDotLabel(
                        label = if (bridgeHealth.connected) "Connected" else "Offline",
                        color = if (bridgeHealth.connected) nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(NexaSpacing.xs))
                Text(
                    text = termuxStatus.diagnosticsSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Token: $bridgeTokenPreview",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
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
                        label = "Script",
                        onClick = { showBridgeScriptDialog = true },
                        tag = "inspect_bridge_script_button"
                    )
                    HardwareActionSlot(
                        icon = Icons.Outlined.Key,
                        label = "Rotate",
                        onClick = onRotateBridgeToken
                    )
                    HardwareActionSlot(
                        icon = Icons.Outlined.Terminal,
                        label = "Guides",
                        onClick = { showRuntimeGuidesDialog = true }
                    )
                }

                if (termuxStatus.isTermuxInstalled) {
                    Spacer(Modifier.height(NexaSpacing.sm))
                    OutlinedButton(
                        onClick = onLaunchTermux,
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    ) {
                        Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Termux")
                    }
                }
            }
        }

        // 2A. Linux Environment Module (proot-distro Debian / Ubuntu without root)
        item {
            LinuxDistroEnvironmentCard(
                settings = settings,
                bridgeHealth = bridgeHealth,
                onSetLinuxEnvironmentMode = onSetLinuxEnvironmentMode,
                onGetLinuxDistroSetupGuide = onGetLinuxDistroSetupGuide
            )
        }

        // 2B. Elevated Bridge Module: Termux Wireless ADB & Shizuku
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

        // 2C. Required Storage (SAF) & Android Permissions Center
        item {
            Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                SectionHeader(
                    title = "Storage & Permissions",
                    subtitle = "Grant persistent workspace folder & runtime access"
                )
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

        // 3. Concurrency Scrubber + Appearance Controls (Theme Mode + Selectable Accent Swatches)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)) {
                SectionHeader(title = "Workspace & Optics")

                TactileGlassCapsuleScrubber(
                    value = settings.maxConcurrentAgents,
                    minValue = 1,
                    maxValue = 6,
                    label = "Max Concurrent Agents",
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
                        Spacer(Modifier.width(6.dp))
                        Text("Accessibility Disclosure & Android Settings")
                    }
                }
            }
        }

        // 4. Bottom Utility & Emergency Stop All Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                OutlinedButton(
                    onClick = { showFeasibilityDialog = true },
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("open_feasibility_matrix_button")
                ) {
                    Text("Feasibility")
                }
                Button(
                    onClick = onRequestStopAll,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = nexaColors.danger,
                        contentColor = nexaColors.onDanger
                    ),
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("settings_stop_all_button")
                ) {
                    Icon(Icons.Outlined.StopCircle, contentDescription = null, modifier = Modifier.size(NexaIconSize.sm))
                    Spacer(Modifier.width(6.dp))
                    Text("Stop All")
                }
            }
        }
    }

    if (showBridgeScriptDialog) {
        val setupCommands = remember(settings.bridgePort, bridgeTokenPreview) { onGetBridgeSetupCommands() }
        val scriptSource = remember { onGetBridgeScriptSource() }
        AlertDialog(
            onDismissRequest = { showBridgeScriptDialog = false },
            title = { Text("Termux Loopback Bridge Setup") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                ) {
                    Text(
                        "Binds strictly to 127.0.0.1 with constant-time Bearer token auth and shell=False.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    TerminalOutputBlock(title = "Setup Commands", stdout = setupCommands)
                    OutlinedButton(
                        onClick = { clipboard.setText(AnnotatedString(setupCommands)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Setup Commands")
                    }
                    TerminalOutputBlock(title = "~/.nexa-bridge/nexa_termux_bridge.py", stdout = scriptSource)
                    OutlinedButton(
                        onClick = { clipboard.setText(AnnotatedString(scriptSource)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Python Script")
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showBridgeScriptDialog = false }) { Text("Done") }
            }
        )
    }

    if (showAccessibilityDisclosure) {
        AlertDialog(
            onDismissRequest = { showAccessibilityDisclosure = false },
            title = { Text("Accessibility Service Disclosure") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                Button(onClick = {
                    showAccessibilityDisclosure = false
                    onOpenAccessibilitySettings()
                }) { Text("Open Android Settings") }
            },
            dismissButton = {
                TextButton(onClick = { showAccessibilityDisclosure = false }) { Text("Cancel") }
            }
        )
    }

    if (showRuntimeGuidesDialog) {
        AlertDialog(
            onDismissRequest = { showRuntimeGuidesDialog = false },
            title = { Text("CLI Runtime Guides") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                ) {
                    TerminalOutputBlock(title = "Antigravity CLI (ARM64 Termux)", stdout = onGetAntigravityGuide())
                    TerminalOutputBlock(title = "OpenCode (No Forced Login)", stdout = onGetOpenCodeGuide())
                }
            },
            confirmButton = {
                Button(onClick = { showRuntimeGuidesDialog = false }) { Text("Close") }
            }
        )
    }

    if (showFeasibilityDialog) {
        AlertDialog(
            onDismissRequest = { showFeasibilityDialog = false },
            title = { Text("Compatibility & Feasibility Matrix") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                ) {
                    PrecisionSectionGroup {
                        feasibilityMatrix.forEachIndexed { idx, item ->
                            if (idx > 0) PrecisionHairlineDivider()
                            Column(
                                modifier = Modifier.padding(NexaSpacing.sm),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(item.capability, style = MaterialTheme.typography.titleSmall)
                                FeasibilityBadge(status = item.status)
                                Text(item.details, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = "Fallback: ${item.fallbackStrategy}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showFeasibilityDialog = false }) { Text("Close") }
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
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TactileGlassCircleButton(
            icon = icon,
            contentDescription = label,
            onClick = onClick,
            active = active,
            size = 52.dp,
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
