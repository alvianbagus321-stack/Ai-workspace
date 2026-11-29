package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.AccentTheme
import com.example.core.model.ElevatedBackendMode
import com.example.core.model.LinuxEnvironmentMode
import com.example.core.preferences.NexaSettings
import com.example.device.DevicePermissionSnapshot
import com.example.execution.elevated.ElevatedConnectionStatus
import com.example.execution.termux.BridgeHealthResponse
import com.example.ui.components.BentoTile
import com.example.ui.components.PrecisionHairlineDivider
import com.example.ui.components.PrecisionSectionGroup
import com.example.ui.components.SegmentedCapsuleBar
import com.example.ui.components.StatusChip
import com.example.ui.components.StatusDotLabel
import com.example.ui.components.TerminalOutputBlock
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.NexaBorder
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget
import com.example.ui.theme.accentPaletteFor
import com.example.ui.theme.accentSwatchColor

@Composable
fun AccentThemeSwatchPicker(
    selectedTheme: AccentTheme,
    onSelectTheme: (AccentTheme) -> Unit,
    modifier: Modifier = Modifier
) {
    val nexaColors = LocalNexaColors.current
    BentoTile(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Accent Color Theme", style = MaterialTheme.typography.titleSmall)
            Text(
                text = selectedTheme.label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(NexaSpacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AccentTheme.entries.forEach { theme ->
                val isSelected = theme == selectedTheme
                val swatchColor = accentSwatchColor(theme, nexaColors.isDark)
                val checkTint = accentPaletteFor(theme, nexaColors.isDark).onPrimary
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(NexaRadius.sm))
                        .clickable { onSelectTheme(theme) }
                        .padding(vertical = 4.dp)
                        .testTag("accent_theme_${theme.name}")
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .then(
                                if (isSelected) {
                                    Modifier.border(
                                        width = 2.dp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        shape = CircleShape
                                    )
                                } else {
                                    Modifier.border(
                                        width = NexaBorder.hairline,
                                        color = MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                }
                            )
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(swatchColor),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = "${theme.label} selected",
                                tint = checkTint,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Text(
                        text = theme.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun LinuxDistroEnvironmentCard(
    settings: NexaSettings,
    bridgeHealth: BridgeHealthResponse,
    onSetLinuxEnvironmentMode: (LinuxEnvironmentMode) -> Unit,
    onGetLinuxDistroSetupGuide: () -> String,
    modifier: Modifier = Modifier
) {
    val nexaColors = LocalNexaColors.current
    val clipboard = LocalClipboardManager.current
    var showGuideDialog by remember { mutableStateOf(false) }

    val selectedMode = settings.linuxEnvironmentMode
    val selectedDistroId = selectedMode.distroId
    val isReady = when {
        selectedMode == LinuxEnvironmentMode.TERMUX_NATIVE -> bridgeHealth.connected
        selectedDistroId != null -> bridgeHealth.connected && bridgeHealth.installedDistros.any {
            it.equals(selectedDistroId, ignoreCase = true)
        }
        else -> false
    }

    val statusLabel = when {
        !bridgeHealth.connected -> "Bridge Offline"
        isReady -> "Ready"
        else -> "Setup Needed"
    }

    val statusColor = when {
        isReady -> nexaColors.success
        !bridgeHealth.connected -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> nexaColors.warning
    }

    BentoTile(highlighted = isReady && selectedDistroId != null, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Linux Environment (proot-distro)", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Full glibc Debian / Ubuntu without root for Linux AI CLIs & apt",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusDotLabel(
                label = statusLabel,
                color = statusColor
            )
        }

        Spacer(Modifier.height(NexaSpacing.xs))
        Text(
            text = selectedMode.summary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(4.dp))
        val detectedSummary = when {
            !bridgeHealth.connected -> "Connect Termux Bridge to detect proot-distro & installed Linux distros."
            bridgeHealth.installedDistros.isNotEmpty() ->
                "Detected distros: ${bridgeHealth.installedDistros.joinToString(", ")}"
            bridgeHealth.prootDistro.installed ->
                "proot-distro installed · No Debian/Ubuntu rootfs installed yet."
            else ->
                "proot-distro not yet installed in Termux."
        }
        Text(
            text = detectedSummary,
            style = MaterialTheme.typography.labelSmall,
            color = if (bridgeHealth.installedDistros.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(NexaSpacing.sm))

        SegmentedCapsuleBar(
            labels = LinuxEnvironmentMode.entries.map { it.label },
            selectedIndex = selectedMode.ordinal,
            onSelect = { idx -> onSetLinuxEnvironmentMode(LinuxEnvironmentMode.entries[idx]) },
            tagPrefix = "linux_env_mode_tab"
        )

        Spacer(Modifier.height(NexaSpacing.xs))

        TextButton(
            onClick = { showGuideDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                .testTag("open_linux_distro_guide_button")
        ) {
            Icon(Icons.Outlined.Terminal, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
            Spacer(Modifier.width(6.dp))
            Text("Debian / Ubuntu proot-distro Setup Guide")
        }
    }

    if (showGuideDialog) {
        val guide = remember(selectedMode) { onGetLinuxDistroSetupGuide() }
        AlertDialog(
            onDismissRequest = { showGuideDialog = false },
            title = { Text("Linux Distro Setup (proot-distro)") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                ) {
                    Text(
                        text = "Installs a full glibc Debian or Ubuntu userspace inside Termux without root so Linux AI CLIs, Remotion/Chromium, Playwright, and apt packages run cleanly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TerminalOutputBlock(
                        title = "Termux proot-distro (${selectedDistroId ?: "debian"})",
                        stdout = guide
                    )
                    OutlinedButton(
                        onClick = { clipboard.setText(AnnotatedString(guide)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("copy_linux_distro_guide_button")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Setup Commands")
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showGuideDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
fun ElevatedAdbShizukuCard(
    settings: NexaSettings,
    elevatedStatus: ElevatedConnectionStatus,
    onSetElevatedBackend: (ElevatedBackendMode) -> Unit,
    onConnectAdb: (host: String, port: Int) -> Unit,
    onPairAdb: (host: String, pairPort: Int, pairCode: String) -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onLaunchShizuku: () -> Unit,
    onGetElevatedSetupGuide: () -> String,
    modifier: Modifier = Modifier
) {
    val nexaColors = LocalNexaColors.current
    val clipboard = LocalClipboardManager.current
    var showAdbDialog by remember { mutableStateOf(false) }
    var showGuideDialog by remember { mutableStateOf(false) }

    val hasActiveElevated = elevatedStatus.adbConnectedDevices.isNotEmpty() ||
        (elevatedStatus.shizukuInstalled && elevatedStatus.shizukuPermissionGranted)

    BentoTile(highlighted = hasActiveElevated, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("ADB & Shizuku Bridge", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Deep shell & system tools · Tier 3 per-action approval",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusDotLabel(
                label = if (hasActiveElevated) "Ready" else "Standby",
                color = if (hasActiveElevated) nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(NexaSpacing.xs))
        Text(
            text = elevatedStatus.summary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(NexaSpacing.sm))

        SegmentedCapsuleBar(
            labels = ElevatedBackendMode.entries.map { it.label },
            selectedIndex = settings.elevatedBackendMode.ordinal,
            onSelect = { idx -> onSetElevatedBackend(ElevatedBackendMode.entries[idx]) },
            tagPrefix = "elevated_backend_tab"
        )

        Spacer(Modifier.height(NexaSpacing.sm))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
        ) {
            OutlinedButton(
                onClick = { showAdbDialog = true },
                shape = RoundedCornerShape(NexaRadius.pill),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    .testTag("configure_adb_button")
            ) {
                Icon(Icons.Outlined.Usb, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                Spacer(Modifier.width(6.dp))
                Text("Wireless ADB", maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    if (elevatedStatus.shizukuInstalled && !elevatedStatus.shizukuPermissionGranted) {
                        onRequestShizukuPermission()
                    } else {
                        onLaunchShizuku()
                    }
                },
                shape = RoundedCornerShape(NexaRadius.pill),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    .testTag("shizuku_action_button")
            ) {
                Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (elevatedStatus.shizukuInstalled && !elevatedStatus.shizukuPermissionGranted) "Grant Shizuku" else "Shizuku",
                    maxLines = 1
                )
            }
        }

        Spacer(Modifier.height(NexaSpacing.xs))

        TextButton(
            onClick = { showGuideDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                .testTag("open_elevated_guide_button")
        ) {
            Icon(Icons.Outlined.Terminal, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
            Spacer(Modifier.width(6.dp))
            Text("Inspect Termux ADB & Shizuku (rish) Setup Guide")
        }
    }

    if (showAdbDialog) {
        var host by remember { mutableStateOf(settings.adbHost) }
        var connectPort by remember { mutableStateOf(settings.adbPort.toString()) }
        var pairPort by remember { mutableStateOf("") }
        var pairCode by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAdbDialog = false },
            title = { Text("Termux Wireless ADB") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                ) {
                    Text(
                        text = "Pair or connect to Android Wireless Debugging via Termux `android-tools`. Runs on local loopback bridge.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("ADB Host") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = connectPort,
                        onValueChange = { connectPort = it.filter(Char::isDigit) },
                        label = { Text("Connect Port (e.g. 5555 or Wireless Debug Port)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    PrecisionHairlineDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Optional First-Time Pairing (Android 11+)", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                        OutlinedTextField(
                            value = pairPort,
                            onValueChange = { pairPort = it.filter(Char::isDigit) },
                            label = { Text("Pair Port") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = pairCode,
                            onValueChange = { pairCode = it.filter(Char::isDigit).take(6) },
                            label = { Text("6-Digit Code") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pairPort.isNotBlank() && pairCode.length == 6) {
                        OutlinedButton(
                            onClick = {
                                onPairAdb(host, pairPort.toIntOrNull() ?: 0, pairCode)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Run `adb pair` Now")
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val p = connectPort.toIntOrNull() ?: 5555
                    onConnectAdb(host, p)
                    showAdbDialog = false
                }) { Text("Connect ADB") }
            },
            dismissButton = {
                TextButton(onClick = { showAdbDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showGuideDialog) {
        val guide = remember { onGetElevatedSetupGuide() }
        AlertDialog(
            onDismissRequest = { showGuideDialog = false },
            title = { Text("ADB & Shizuku Setup") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                ) {
                    TerminalOutputBlock(title = "Termux ADB + Shizuku rish", stdout = guide)
                    OutlinedButton(
                        onClick = { clipboard.setText(AnnotatedString(guide)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Setup Commands")
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showGuideDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
fun PermissionsAndStorageCard(
    snapshot: DevicePermissionSnapshot,
    onRequestStorageFolder: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenAccessibilityDisclosure: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val nexaColors = LocalNexaColors.current
    PrecisionSectionGroup(modifier = modifier) {
        PermissionActionRow(
            icon = Icons.Outlined.FolderOpen,
            title = "Workspace Storage (Required)",
            subtitle = if (snapshot.storageFolderGranted) {
                "Persisted SAF access: ${snapshot.storageFolderLabel}"
            } else {
                "Tap to grant persistent Read/Write folder access via Android Storage Access Framework"
            },
            granted = snapshot.storageFolderGranted,
            requiredBadge = !snapshot.storageFolderGranted,
            actionLabel = if (snapshot.storageFolderGranted) "Change" else "Grant",
            onClick = onRequestStorageFolder,
            tag = "permission_storage_button"
        )
        PrecisionHairlineDivider()
        PermissionActionRow(
            icon = Icons.Outlined.NotificationsActive,
            title = "Notifications & Approval Alerts",
            subtitle = if (snapshot.notificationsGranted) {
                "Active for foreground screen capture & approval prompts"
            } else {
                "Required on Android 13+ for foreground bridge & approval notifications"
            },
            granted = snapshot.notificationsGranted,
            requiredBadge = snapshot.notificationsRequiredByOs && !snapshot.notificationsGranted,
            actionLabel = if (snapshot.notificationsGranted) "OK" else "Allow",
            onClick = onRequestNotifications,
            tag = "permission_notifications_button"
        )
        PrecisionHairlineDivider()
        PermissionActionRow(
            icon = Icons.Outlined.Terminal,
            title = "Termux RUN_COMMAND",
            subtitle = if (snapshot.termuxRunCommandGranted) {
                "Granted for local Termux CLI execution"
            } else {
                "Grant com.termux.permission.RUN_COMMAND for Termux automation"
            },
            granted = snapshot.termuxRunCommandGranted,
            actionLabel = if (snapshot.termuxRunCommandGranted) "OK" else "Grant",
            onClick = onRequestTermuxPermission,
            tag = "permission_termux_button"
        )
        PrecisionHairlineDivider()
        PermissionActionRow(
            icon = Icons.Outlined.Security,
            title = "Shizuku Privileged API",
            subtitle = if (snapshot.shizukuApiGranted) {
                "Shizuku API_V23 granted for elevated shell access"
            } else {
                "Optional: Authorize Shizuku Manager for non-root elevated control"
            },
            granted = snapshot.shizukuApiGranted,
            actionLabel = if (snapshot.shizukuApiGranted) "OK" else "Request",
            onClick = onRequestShizukuPermission,
            tag = "permission_shizuku_button"
        )
        PrecisionHairlineDivider()
        PermissionActionRow(
            icon = Icons.Outlined.AccessibilityNew,
            title = "Accessibility UI Assist",
            subtitle = if (snapshot.accessibilityConnected) {
                "Connected · password & OTP fields masked"
            } else {
                "Optional: Enable in Android Settings for semantic UI inspection"
            },
            granted = snapshot.accessibilityConnected,
            actionLabel = if (snapshot.accessibilityConnected) "OK" else "Configure",
            onClick = onOpenAccessibilityDisclosure,
            tag = "permission_accessibility_button"
        )
        PrecisionHairlineDivider()
        PermissionActionRow(
            icon = Icons.Outlined.BatterySaver,
            title = "Unrestricted Background Battery",
            subtitle = if (snapshot.batteryUnrestricted) {
                "Unrestricted — keeps multi-agent loops alive"
            } else {
                "Recommended to prevent Android Doze from killing active agent runs"
            },
            granted = snapshot.batteryUnrestricted,
            actionLabel = if (snapshot.batteryUnrestricted) "OK" else "Settings",
            onClick = onOpenBatterySettings,
            tag = "permission_battery_button"
        )
        PrecisionHairlineDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.PhotoLibrary,
                    contentDescription = null,
                    tint = nexaColors.success,
                    modifier = Modifier.size(NexaIconSize.md)
                )
                Column {
                    Text("Android Photo & File Picker", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Zero-permission system picker active (Play Policy compliant)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            TextButton(onClick = onOpenAppSettings) {
                Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                Spacer(Modifier.width(4.dp))
                Text("App Info")
            }
        }
    }
}

@Composable
private fun PermissionActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
    tag: String,
    requiredBadge: Boolean = false
) {
    val nexaColors = LocalNexaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.sm)
            .testTag(tag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (granted) nexaColors.success.copy(alpha = 0.14f)
                        else if (requiredBadge) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (granted) nexaColors.success else if (requiredBadge) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(NexaIconSize.sm)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (requiredBadge) {
                        StatusChip(label = "Required", color = MaterialTheme.colorScheme.primary)
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(NexaSpacing.xs))
        Surface(
            shape = RoundedCornerShape(NexaRadius.pill),
            color = if (granted) nexaColors.success.copy(alpha = 0.12f) else MaterialTheme.colorScheme.primary,
            border = if (granted) BorderStroke(NexaBorder.hairline, nexaColors.success.copy(alpha = 0.35f)) else null
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (granted) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        tint = nexaColors.success,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (granted) nexaColors.success else MaterialTheme.colorScheme.onPrimary
                )
            }
        }
    }
}
